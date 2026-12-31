package com.jopdesign.microcode.design;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarkerDelta;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.DebugEvent;
import org.eclipse.debug.core.DebugException;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.IBreakpointListener;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.model.DebugElement;
import org.eclipse.debug.core.model.IBreakpoint;
import org.eclipse.debug.core.model.IDebugTarget;
import org.eclipse.debug.core.model.IMemoryBlock;
import org.eclipse.debug.core.model.IProcess;
import org.eclipse.debug.core.model.IRegisterGroup;
import org.eclipse.debug.core.model.IStackFrame;
import org.eclipse.debug.core.model.IThread;
import org.eclipse.debug.core.model.IValue;
import org.eclipse.debug.core.model.IVariable;

import com.jopdesign.core.project.JopNature;
import com.jopdesign.microcode.debug.MicrocodeDebugTarget;
import com.jopdesign.microcode.debug.MicrocodeLineBreakpoint;

/**
 * The microcode of a project's design, simulated, as Eclipse's debugger has it: a target
 * with one thread, the core, with one frame, the microinstruction it is at. Step over and
 * step into are one microinstruction, step return goes to the next bytecode.
 *
 * BESIDE A JAVA DEBUGGER (`jop debug --microcode`) it is of the same launch, and the two take
 * turns: `enter` goes from a halted Java thread into its next bytecode, `leave` back to the
 * bytecode after this one. Java's thread runs meanwhile, for Eclipse, and nothing is asked
 * of it: while the design's clock stands still it could not answer.
 */
public final class DesignTarget extends DebugElement implements IDebugTarget, IBreakpointListener {

	private final ILaunch launch;
	private final IProcess process;
	private final IProject project;
	private final DesignSession session;
	private final Core core = new Core();
	private final boolean beside;
	/** The Java thread it was entered from. */
	private volatile IThread from;
	private volatile boolean ended, suspended;
	private int why = DebugEvent.UNSPECIFIED;
	/** The last stop: stop why label file line address A B SP VP AR jpc operand cycle. */
	private volatile String[] now;
	/** What each variable was the time before, to show what has changed. */
	private Map<String, String> before = new HashMap<>(), latest = new HashMap<>();

	public DesignTarget(ILaunch launch, IProcess process, IProject project, DesignSession session, boolean beside) throws IOException {
		super(null);
		this.beside = beside;
		this.launch = launch;
		this.process = process;
		this.project = project;
		this.session = session;
		launch.addDebugTarget(this);
		fireCreationEvent();
		DebugPlugin.getDefault().getBreakpointManager().addBreakpointListener(this);
		session.listen(this::stopped);
		if (beside) breakpoints(() -> { });
	}

	/** Those there are already; not on the session's thread, which has to hear the answers. */
	private void breakpoints(Runnable then) {
		new Thread(() -> {
			for (IBreakpoint b : DebugPlugin.getDefault().getBreakpointManager().getBreakpoints(getModelIdentifier())) breakpointAdded(b);
			then.run();
		}, "JOP microcode breakpoints").start();
	}

	// ---- to and from Java ----

	public boolean isBeside() {
		return beside && !ended;
	}

	/** From this thread of Java's, which is halted, into the microcode of its next bytecode. */
	public void enter(IThread java) throws DebugException {
		String name = java.getName().replaceFirst(".*\\[(.*)\\].*", "$1");
		ask("in " + (name.startsWith("core ") ? name.substring(5) : "0"));
		from = java;
		why = DebugEvent.STEP_INTO;
		java.resume();
	}

	/** Back to Java, at the bytecode after this one. */
	public void leave() throws DebugException {
		runs("out", DebugEvent.STEP_RETURN);
	}

	private void toJava(boolean asks) {
		now = null;
		suspended = false;
		core.fireChangeEvent(DebugEvent.STATE);
		if (!asks) return;
		// It is halted, and has to be asked before Eclipse knows of it.
		new Thread(() -> {
			try {
				for (IDebugTarget t : launch.getDebugTargets()) {
					if (t == this) continue;
					for (IThread j : t.getThreads()) if (from == null || from == j) {
						if (!j.isSuspended()) j.suspend();
						return;
					}
				}
			} catch (DebugException e) {
				DebugPlugin.log(e);
			}
		}, "JOP back to Java").start();
	}

	/** On the session's thread, which must not wait for its own answers. */
	private void stopped(String[] f) {
		if (f[0].equals("end")) {
			ended = true;
			suspended = false;
			DebugPlugin.getDefault().getBreakpointManager().removeBreakpointListener(this);
			core.fireTerminateEvent();
			fireTerminateEvent();
			return;
		}
		if (f[0].equals("java")) {
			toJava(f[1].equals("asks"));
			return;
		}
		boolean first = now == null && !beside;
		now = f;
		before = latest;
		latest = new HashMap<>();
		if (first) {
			breakpoints(() -> {
				suspended = true;
				core.fireCreationEvent();
				core.fireSuspendEvent(DebugEvent.CLIENT_REQUEST);
			});
			return;
		}
		suspended = true;
		core.fireSuspendEvent(f[1].equals("break") ? DebugEvent.BREAKPOINT : f[1].equals("step") ? DebugEvent.STEP_END : DebugEvent.CLIENT_REQUEST);
	}

	private void runs(String command, int detail) throws DebugException {
		if (!suspended) return;
		suspended = false;
		why = detail;
		core.fireResumeEvent(detail);
		tell(command);
	}

	private void tell(String command) throws DebugException {
		try {
			session.tell(command);
		} catch (IOException e) {
			requestFailed(e.getMessage(), e);
		}
	}

	private List<String[]> ask(String command) throws DebugException {
		try {
			List<String[]> all = session.ask(command);
			String[] last = all.remove(all.size() - 1);
			if (last[0].equals("no")) requestFailed(last[1], null);
			return all;
		} catch (IOException e) {
			requestFailed(e.getMessage(), e);
			return List.of();
		}
	}

	// ---- the core, and where it is ----

	private final class Core extends DebugElement implements IThread {

		private final Frame frame = new Frame();

		Core() {
			super(null);
		}

		@Override
		public String getName() {
			String[] f = now;
			return isSuspended() && f != null ? "Core 0, cycle " + f[13] : beside && f == null ? "Core 0, in Java" : "Core 0";
		}

		@Override
		public IStackFrame[] getStackFrames() {
			return isSuspended() ? new IStackFrame[] { frame } : new IStackFrame[0];
		}

		@Override
		public IStackFrame getTopStackFrame() {
			return isSuspended() ? frame : null;
		}

		@Override
		public boolean hasStackFrames() {
			return isSuspended();
		}

		@Override
		public int getPriority() {
			return 0;
		}

		@Override
		public IBreakpoint[] getBreakpoints() {
			List<IBreakpoint> here = new ArrayList<>();
			if (isSuspended()) for (IBreakpoint b : DebugPlugin.getDefault().getBreakpointManager().getBreakpoints(getModelIdentifier())) {
				if ((now[3] + ":" + now[4]).equals(at(b))) here.add(b);
			}
			return here.toArray(IBreakpoint[]::new);
		}

		@Override
		public boolean isStepping() {
			return !suspended && (why == DebugEvent.STEP_OVER || why == DebugEvent.STEP_INTO || why == DebugEvent.STEP_RETURN);
		}

		@Override public boolean canStepInto() { return suspended; }
		@Override public boolean canStepOver() { return suspended; }
		@Override public boolean canStepReturn() { return suspended; }
		@Override public void stepInto() throws DebugException { runs("s", DebugEvent.STEP_INTO); }
		@Override public void stepOver() throws DebugException { runs("s", DebugEvent.STEP_OVER); }
		@Override public void stepReturn() throws DebugException { runs("n", DebugEvent.STEP_RETURN); }
		@Override public boolean canResume() { return suspended; }
		@Override public boolean canSuspend() { return !suspended && !ended; }
		@Override public boolean isSuspended() { return suspended; }
		@Override public void resume() throws DebugException { runs("c", DebugEvent.CLIENT_REQUEST); }
		@Override public void suspend() throws DebugException { if (!suspended) tell("halt"); }
		@Override public boolean canTerminate() { return !ended; }
		@Override public boolean isTerminated() { return ended; }
		@Override public void terminate() throws DebugException { DesignTarget.this.terminate(); }
		@Override public IDebugTarget getDebugTarget() { return DesignTarget.this; }
		@Override public String getModelIdentifier() { return DesignTarget.this.getModelIdentifier(); }
		@Override public ILaunch getLaunch() { return launch; }
	}

	public final class Frame extends DebugElement implements IStackFrame {

		Frame() {
			super(null);
		}

		/** The source it is in, in the project's folder of it. */
		public IFile getSource() {
			return JopNature.microcode(project).getFile(now[3]);
		}

		@Override
		public String getName() {
			return now[2] + "  " + now[3] + ":" + now[4];
		}

		@Override
		public int getLineNumber() {
			return Integer.parseInt(now[4]);
		}

		@Override
		public IVariable[] getVariables() {
			String[] names = { "A", "B", "SP", "VP", "AR", "jpc", "operand", "address" }, f = now;
			int[] at = { 6, 7, 8, 9, 10, 11, 12, 5 };
			List<IVariable> all = new ArrayList<>();
			for (int i = 0; i < names.length; ++i) all.add(new Word(names[i], names[i], f[at[i]]));
			all.add(new Group("stack", "x 24", "word"));
			all.add(new Group("variables", "v", "var"));
			return all.toArray(IVariable[]::new);
		}

		@Override public int getCharStart() { return -1; }
		@Override public int getCharEnd() { return -1; }
		@Override public boolean hasVariables() { return true; }
		@Override public IRegisterGroup[] getRegisterGroups() { return new IRegisterGroup[0]; }
		@Override public boolean hasRegisterGroups() { return false; }
		@Override public IThread getThread() { return core; }
		@Override public boolean canStepInto() { return suspended; }
		@Override public boolean canStepOver() { return suspended; }
		@Override public boolean canStepReturn() { return suspended; }
		@Override public boolean isStepping() { return core.isStepping(); }
		@Override public void stepInto() throws DebugException { core.stepInto(); }
		@Override public void stepOver() throws DebugException { core.stepOver(); }
		@Override public void stepReturn() throws DebugException { core.stepReturn(); }
		@Override public boolean canResume() { return suspended; }
		@Override public boolean canSuspend() { return core.canSuspend(); }
		@Override public boolean isSuspended() { return suspended; }
		@Override public void resume() throws DebugException { core.resume(); }
		@Override public void suspend() throws DebugException { core.suspend(); }
		@Override public boolean canTerminate() { return !ended; }
		@Override public boolean isTerminated() { return ended; }
		@Override public void terminate() throws DebugException { DesignTarget.this.terminate(); }
		@Override public IDebugTarget getDebugTarget() { return DesignTarget.this; }
		@Override public String getModelIdentifier() { return DesignTarget.this.getModelIdentifier(); }
		@Override public ILaunch getLaunch() { return launch; }
	}

	// ---- what is in it ----

	private abstract class Shown extends DebugElement implements IVariable, IValue {

		final String name;

		Shown(String name) {
			super(null);
			this.name = name;
		}

		@Override public String getName() { return name; }
		@Override public IValue getValue() { return this; }
		@Override public String getReferenceTypeName() { return "int"; }
		@Override public boolean isAllocated() { return true; }
		@Override public boolean supportsValueModification() { return false; }
		@Override public boolean verifyValue(String s) { return false; }
		@Override public boolean verifyValue(IValue v) { return false; }
		@Override public void setValue(String s) throws DebugException { notSupported("Only looked at", null); }
		@Override public void setValue(IValue v) throws DebugException { notSupported("Only looked at", null); }
		@Override public IDebugTarget getDebugTarget() { return DesignTarget.this; }
		@Override public String getModelIdentifier() { return DesignTarget.this.getModelIdentifier(); }
		@Override public ILaunch getLaunch() { return launch; }
	}

	private final class Word extends Shown {

		private final String value;
		private final boolean changed;

		/** `key` is what it goes by from one stop to the next. */
		Word(String name, String key, String value) {
			super(name);
			this.value = value;
			latest.put(key, value);
			changed = before.containsKey(key) && !before.get(key).equals(value);
		}

		@Override public String getValueString() { return value + "  0x" + Integer.toHexString((int) Long.parseLong(value)); }
		@Override public boolean hasValueChanged() { return changed; }
		@Override public IVariable[] getVariables() { return new IVariable[0]; }
		@Override public boolean hasVariables() { return false; }

		/** Eclipse keeps a line open, and marks it, by this. */
		@Override
		public boolean equals(Object o) {
			return o instanceof Word w && w.name.equals(name) && w.value.equals(value) && w.getDebugTarget() == getDebugTarget();
		}

		@Override
		public int hashCode() {
			return name.hashCode();
		}
	}

	private final class Group extends Shown {

		private final String command, kind;

		Group(String name, String command, String kind) {
			super(name);
			this.command = command;
			this.kind = kind;
		}

		@Override
		public IVariable[] getVariables() throws DebugException {
			int vp = Integer.parseInt(now[9]);
			return ask(command).stream().filter(f -> f[0].equals(kind)).map(f -> {
				int local = kind.equals("word") && f[1].matches("\\d+") ? Integer.parseInt(f[1]) - vp : -1;
				return new Word(local >= 0 && local < 32 ? f[1] + " (VP+" + local + ")" : f[1], kind + f[1], f[2]);
			}).toArray(IVariable[]::new);
		}

		@Override public String getValueString() { return ""; }
		@Override public String getReferenceTypeName() { return ""; }
		@Override public boolean hasValueChanged() { return false; }
		@Override public boolean hasVariables() { return true; }

		@Override
		public boolean equals(Object o) {
			return o instanceof Group g && g.name.equals(name) && g.getDebugTarget() == getDebugTarget();
		}

		@Override
		public int hashCode() {
			return name.hashCode();
		}
	}

	// ---- breakpoints ----

	/** file:line, if it is in this project's microcode; null for another. */
	private String at(IBreakpoint b) {
		try {
			return b instanceof MicrocodeLineBreakpoint l && l.getMarker().getResource().getParent().equals(JopNature.microcode(project))
				? l.getMarker().getResource().getName() + ":" + l.getLineNumber() : null;
		} catch (CoreException e) {
			return null;
		}
	}

	private void set(IBreakpoint b, boolean on) {
		String at = at(b);
		if (at == null || ended) return;
		try {
			ask((on ? "b " : "d ") + at);
		} catch (DebugException e) {
			// There is no microinstruction below it, or it was not there: it is not stopped at.
		}
	}

	@Override
	public boolean supportsBreakpoint(IBreakpoint b) {
		return at(b) != null;
	}

	@Override
	public void breakpointAdded(IBreakpoint b) {
		try {
			if (b.isEnabled()) set(b, true);
		} catch (CoreException e) {
			// It is gone already.
		}
	}

	@Override
	public void breakpointRemoved(IBreakpoint b, IMarkerDelta delta) {
		set(b, false);
	}

	@Override
	public void breakpointChanged(IBreakpoint b, IMarkerDelta delta) {
		try {
			if (delta == null || delta.getAttribute(IBreakpoint.ENABLED, true) != b.isEnabled()) set(b, b.isEnabled());
		} catch (CoreException e) {
			// It is gone already.
		}
	}

	// ---- the target ----

	@Override public String getName() { return "JOP's microcode, of " + project.getName(); }
	@Override public IProcess getProcess() { return process; }
	@Override public IThread[] getThreads() { return ended || now == null && !beside ? new IThread[0] : new IThread[] { core }; }
	@Override public boolean hasThreads() { return !ended && (now != null || beside); }
	@Override public IDebugTarget getDebugTarget() { return this; }
	@Override public ILaunch getLaunch() { return launch; }
	@Override public String getModelIdentifier() { return MicrocodeDebugTarget.MODEL_ID; }
	@Override public boolean canResume() { return suspended; }
	@Override public boolean canSuspend() { return core.canSuspend(); }
	@Override public boolean isSuspended() { return suspended; }
	@Override public void resume() throws DebugException { core.resume(); }
	@Override public void suspend() throws DebugException { core.suspend(); }
	@Override public boolean canTerminate() { return !ended; }
	@Override public boolean isTerminated() { return ended; }
	@Override public boolean canDisconnect() { return false; }
	@Override public void disconnect() { }
	@Override public boolean isDisconnected() { return false; }
	@Override public boolean supportsStorageRetrieval() { return false; }

	@Override
	public IMemoryBlock getMemoryBlock(long at, long length) throws DebugException {
		notSupported("The memory is not shown", null);
		return null;
	}

	@Override
	public void terminate() throws DebugException {
		session.close();
		process.terminate();
	}
}
