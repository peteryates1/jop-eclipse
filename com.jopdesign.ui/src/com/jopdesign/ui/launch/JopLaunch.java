package com.jopdesign.ui.launch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.debug.core.model.IProcess;
import org.eclipse.debug.core.model.LaunchConfigurationDelegate;
import org.eclipse.debug.core.sourcelookup.ISourceContainer;
import org.eclipse.debug.core.sourcelookup.ISourceLookupDirector;
import org.eclipse.debug.core.sourcelookup.ISourceLookupParticipant;
import org.eclipse.jdt.launching.IJavaLaunchConfigurationConstants;
import org.eclipse.jdt.launching.IVMConnector;
import org.eclipse.jdt.launching.JavaRuntime;
import org.eclipse.jdt.launching.SocketUtil;

import com.jopdesign.core.project.JopBuilder;
import com.jopdesign.core.project.JopCommand;
import com.jopdesign.core.project.JopNature;
import com.jopdesign.microcode.design.DesignTarget;

/**
 * Runs or debugs a JOP project's program by its `jop`. Debugging takes two: jop debug, which
 * waits for a debugger, and Eclipse's own for Java, which is connected to it.
 */
public class JopLaunch extends LaunchConfigurationDelegate {

	public static final String TYPE = "com.jopdesign.ui.launch.jop";
	public static final String PROJECT = IJavaLaunchConfigurationConstants.ATTR_PROJECT_NAME;
	/** The program, from the project; empty for the one jop.toml names. */
	public static final String MAIN = "com.jopdesign.main";
	/** One of WHERE. */
	public static final String ON = "com.jopdesign.on";
	/** The name of a serial port to make, for a terminal; empty for Eclipse's console. */
	public static final String TERMINAL = "com.jopdesign.terminal";

	public static final String SIMULATOR = "simulator", DESIGN = "design", BOARD = "board";
	public static final List<String> WHERE = List.of(SIMULATOR, DESIGN, BOARD);

	static IProject project(ILaunchConfiguration c) throws CoreException {
		String name = c.getAttribute(PROJECT, "");
		IProject p = name.isBlank() ? null : ResourcesPlugin.getWorkspace().getRoot().getProject(name);
		if (p == null || !JopNature.has(p)) throw JopCommand.failure(name.isBlank() ? "Which project?" : "There is no open JOP project " + name, null);
		return p;
	}

	/** So that the design is made first, if there is something new. */
	@Override
	protected IProject[] getBuildOrder(ILaunchConfiguration c, String mode) throws CoreException {
		return new IProject[] { project(c) };
	}

	@Override
	protected IProject[] getProjectsForProblemSearch(ILaunchConfiguration c, String mode) throws CoreException {
		return new IProject[] { project(c) };
	}

	/** Mistakes in the Java are asked about, as Eclipse does; without a design there is nothing to run on. */
	@Override
	public boolean finalLaunchCheck(ILaunchConfiguration c, String mode, IProgressMonitor monitor) throws CoreException {
		for (IMarker m : project(c).findMarkers(JopBuilder.PROBLEM, true, IResource.DEPTH_INFINITE)) throw JopCommand.failure(m.getAttribute(IMarker.MESSAGE, ""), null);
		if (c.getAttribute(ON, SIMULATOR).equals(BOARD) && !Fpga.ready(project(c), c, mode, monitor)) return false;
		return super.finalLaunchCheck(c, mode, monitor);
	}

	@Override
	public void launch(ILaunchConfiguration c, String mode, ILaunch launch, IProgressMonitor monitor) throws CoreException {
		IProject project = project(c);
		String on = c.getAttribute(ON, SIMULATOR), main = c.getAttribute(MAIN, ""), terminal = c.getAttribute(TERMINAL, "");
		boolean debug = mode.equals(ILaunchManager.DEBUG_MODE);
		List<String> args = new ArrayList<>();
		args.add(debug ? "debug" : on.equals(BOARD) ? "run" : on.equals(DESIGN) ? "model" : "sim");
		if (!main.isBlank()) args.add(main);
		if (debug && on.equals(BOARD)) args.add("--board");
		if (debug && on.equals(DESIGN)) args.add("--model");
		if (on.equals(DESIGN) && !terminal.isBlank()) args.addAll(List.of("--console", terminal));
		boolean microcode = debug && on.equals(DESIGN) && JopCommand.knows(project, "--microcode");
		if (microcode) JopNature.link(project);
		int port = debug ? SocketUtil.findFreePort() : 0, micro = microcode ? SocketUtil.findFreePort() : 0;
		if (microcode) args.addAll(List.of("--microcode", "" + micro));
		if (debug) args.addAll(List.of("--listen", "" + port));
		IProcess process = start(project, args, c, launch);
		if (debug) attach(launch, process, port, monitor);
		if (microcode && !process.isTerminated()) {
			// So that a frame of the microcode's finds its source, beside Java's.
			if (launch.getSourceLocator() instanceof ISourceLookupDirector d) d.addParticipants(new ISourceLookupParticipant[] { new MicrocodeSources() });
			JopMicrocodeLaunch.look(launch, process, project, micro, true, monitor);
		}
	}

	private static final class MicrocodeSources implements ISourceLookupParticipant {
		@Override public void init(ISourceLookupDirector d) { }
		@Override public void dispose() { }
		@Override public void sourceContainersChanged(ISourceLookupDirector d) { }

		@Override
		public String getSourceName(Object of) {
			return of instanceof DesignTarget.Frame f ? f.getSource().getName() : null;
		}

		@Override
		public Object[] findSourceElements(Object of) {
			return of instanceof DesignTarget.Frame f ? new Object[] { f.getSource() } : new Object[0];
		}
	}

	static IProcess start(IProject project, List<String> args, ILaunchConfiguration c, ILaunch launch) throws CoreException {
		List<String> line = JopCommand.line(project, args);
		Process p = DebugPlugin.exec(line.toArray(String[]::new), project.getLocation().toFile(), c == null ? null : DebugPlugin.getDefault().getLaunchManager().getEnvironment(c));
		return known(launch, p, "jop " + String.join(" ", args), Map.of(IProcess.ATTR_CMDLINE, String.join(" ", line)));
	}

	/** Makes the process known to Eclipse, which shows what it says in a console: all of it, also if it has ended by now. */
	public static IProcess known(ILaunch launch, Process p, String label, Map<String, String> attributes) {
		Unended u = new Unended(p);
		try {
			return DebugPlugin.newProcess(launch, u, label, attributes);
		} finally {
			u.known();
		}
	}

	/** Eclipse's Java debugger, as soon as jop debug listens; what that says meanwhile, or why it ended, is in the console. */
	private static void attach(ILaunch launch, IProcess process, int port, IProgressMonitor monitor) throws CoreException {
		monitor.subTask("Waiting for the program");
		IVMConnector java = JavaRuntime.getVMConnector(IJavaLaunchConfigurationConstants.ID_SOCKET_ATTACH_VM_CONNECTOR);
		while (!process.isTerminated()) {
			try {
				java.connect(new HashMap<>(Map.of("hostname", "localhost", "port", "" + port, "timeout", "20000")), monitor, launch);
				return;
			} catch (CoreException notYet) {
				if (monitor.isCanceled()) {
					process.terminate();
					return;
				}
			}
			try {
				Thread.sleep(100);
			} catch (InterruptedException e) {
				return;
			}
		}
	}
}
