package com.jopdesign.ui.launch;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.HandlerEvent;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.DebugException;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.model.IDebugElement;
import org.eclipse.debug.core.model.IDebugTarget;
import org.eclipse.debug.core.model.IStackFrame;
import org.eclipse.debug.core.model.IThread;
import org.eclipse.debug.ui.DebugUITools;
import org.eclipse.debug.ui.contexts.IDebugContextListener;
import org.eclipse.jface.dialogs.ErrorDialog;
import org.eclipse.ui.handlers.HandlerUtil;

import com.jopdesign.microcode.design.DesignTarget;

/** Step into Microcode and Back to Java: whose turn it is, of a program debugged on the simulated design. */
public abstract class MicrocodeTurn extends AbstractHandler {

	public static class Into extends MicrocodeTurn {
		@Override
		boolean can(IThread t, DesignTarget microcode) {
			return t.getDebugTarget() != microcode && t.isSuspended();
		}

		@Override
		void go(IThread t, DesignTarget microcode) throws DebugException {
			microcode.enter(t);
		}
	}

	public static class Back extends MicrocodeTurn {
		@Override
		boolean can(IThread t, DesignTarget microcode) {
			return t.getDebugTarget() == microcode && t.isSuspended();
		}

		@Override
		void go(IThread t, DesignTarget microcode) throws DebugException {
			microcode.leave();
		}
	}

	private final IDebugContextListener chosen = e -> fireHandlerChanged(new HandlerEvent(this, true, false));

	MicrocodeTurn() {
		DebugUITools.getDebugContextManager().addDebugContextListener(chosen);
	}

	@Override
	public void dispose() {
		DebugUITools.getDebugContextManager().removeDebugContextListener(chosen);
		super.dispose();
	}

	abstract boolean can(IThread t, DesignTarget microcode);

	abstract void go(IThread t, DesignTarget microcode) throws DebugException;

	/** The thread that is chosen in the Debug view, or whose frame is. */
	private static IThread thread() {
		Object o = DebugUITools.getDebugContext();
		return o instanceof IStackFrame f ? f.getThread() : o instanceof IThread t ? t : null;
	}

	/** The microcode beside it, or that it is. */
	private static DesignTarget microcode(IDebugElement e) {
		ILaunch l = e == null ? null : e.getLaunch();
		if (l != null) for (IDebugTarget t : l.getDebugTargets()) if (t instanceof DesignTarget d && d.isBeside()) return d;
		return null;
	}

	@Override
	public boolean isEnabled() {
		IThread t = thread();
		DesignTarget d = microcode(t);
		return d != null && can(t, d);
	}

	@Override
	public Object execute(ExecutionEvent event) {
		IThread t = thread();
		DesignTarget d = microcode(t);
		if (d == null || !can(t, d)) return null;
		try {
			go(t, d);
		} catch (CoreException e) {
			ErrorDialog.openError(HandlerUtil.getActiveShell(event), "JOP Microcode", null, e.getStatus());
		}
		return null;
	}
}
