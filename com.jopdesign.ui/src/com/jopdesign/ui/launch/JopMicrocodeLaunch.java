package com.jopdesign.ui.launch;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.model.IPersistableSourceLocator;
import org.eclipse.debug.core.model.IProcess;
import org.eclipse.debug.core.model.IStackFrame;
import org.eclipse.jdt.launching.SocketUtil;

import com.jopdesign.core.project.JopCommand;
import com.jopdesign.core.project.JopNature;
import com.jopdesign.microcode.design.DesignSession;
import com.jopdesign.microcode.design.DesignTarget;

/** JOP's own microcode, on the project's design simulated, from the first microinstruction after reset: `jop microcode`. */
public class JopMicrocodeLaunch extends JopLaunch {

	public static final String TYPE = "com.jopdesign.ui.launch.jopMicrocode";
	/** The boot loader's, which waits for jop run on the serial port; and not one that finds the program in the memory. */
	public static final String LOADER = "com.jopdesign.loader";

	@Override
	public void launch(ILaunchConfiguration c, String mode, ILaunch launch, IProgressMonitor monitor) throws CoreException {
		IProject project = project(c);
		String main = c.getAttribute(MAIN, ""), terminal = c.getAttribute(TERMINAL, "");
		boolean loader = c.getAttribute(LOADER, false);
		if (loader && terminal.isBlank()) throw JopCommand.failure("Which serial port is to be made for the boot loader? jop run sends the program there", null);
		JopNature.link(project);
		List<String> args = new ArrayList<>(List.of("microcode"));
		if (loader) args.add("--board");
		else if (!main.isBlank()) args.add(main);
		if (!terminal.isBlank()) args.addAll(List.of("--console", terminal));
		int port = SocketUtil.findFreePort();
		args.addAll(List.of("--listen", "" + port));
		launch.setSourceLocator(new Sources());
		IProcess process = start(project, args, c, launch);
		look(launch, process, project, port, false, monitor);
	}

	/** Shows the microcode of whoever listens there, once it does. */
	static void look(ILaunch launch, IProcess process, IProject project, int port, boolean beside, IProgressMonitor monitor) throws CoreException {
		monitor.subTask("Waiting for the design");
		// What it says meanwhile, or why it ended, is in the console.
		while (!process.isTerminated()) {
			try {
				new DesignTarget(launch, process, project, new DesignSession(port), beside);
				return;
			} catch (IOException notYet) {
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

	private static final class Sources implements IPersistableSourceLocator {
		@Override
		public Object getSourceElement(IStackFrame frame) {
			return frame instanceof DesignTarget.Frame f ? f.getSource() : null;
		}

		@Override public String getMemento() { return ""; }
		@Override public void initializeFromMemento(String s) { }
		@Override public void initializeDefaults(ILaunchConfiguration c) { }
	}
}
