package com.jopdesign.ui.launch;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.debug.core.Launch;
import org.eclipse.debug.core.model.IProcess;
import org.eclipse.debug.ui.DebugUITools;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jface.dialogs.ErrorDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;

import com.jopdesign.core.project.JopCommand;
import com.jopdesign.core.project.JopNature;

/**
 * The project's design in the FPGA: built by its maker's tools, which takes ten to thirty minutes, and
 * loaded, by `jop bitstream` and `jop load`. Before a run on the board it is asked for what is missing.
 */
public final class Fpga {

	private static final String TITLE = "JOP FPGA Design";

	private Fpga() { }

	/** What `jop fpga` says: built is yes, missed (its timing) or no; board, whether it has that, yes, no or unknown. */
	private static Map<String, String> state(IProject project, IProgressMonitor monitor) throws CoreException {
		Map<String, String> state = new HashMap<>();
		for (String line : JopCommand.run(project, monitor, "fpga").split("\n")) {
			String[] f = line.split("\t", 3);
			if (f.length > 1) state.put(f[0], f[1]);
		}
		return state;
	}

	/** Before a run on the board: true if it is to go on. jop loads the design itself if the board has another one. */
	static boolean ready(IProject project, ILaunchConfiguration c, String mode, IProgressMonitor monitor) throws CoreException {
		if (!JopCommand.knows(project, "jop fpga")) return true;
		monitor.subTask("Asking the board which design it has");
		String built = state(project, monitor).getOrDefault("built", "");
		if (built.equals("no")) {
			int answer = ask("The design of " + project.getName() + " has not been built for the FPGA yet. The tools of the FPGA's maker do that, in ten to thirty minutes; "
				+ "you can go on working meanwhile.", "Build, Load and Run", "Run on What the Board Has", "Cancel");
			if (answer == 0) build(project, () -> DebugUITools.launch(c, mode));
			return answer == 1;
		}
		if (built.equals("missed")) {
			return ask("The design of " + project.getName() + " was built, and misses its timing: it may compute wrongly, or not start. It is not loaded. A lower clock or fewer cores "
				+ "in Properties > JOP > Settings can help.", "Run on What the Board Has", "Cancel") == 0;
		}
		return true;
	}

	private static int ask(String text, String... buttons) {
		int[] answer = { -1 };
		PlatformUI.getWorkbench().getDisplay().syncExec(() -> answer[0] = new MessageDialog(PlatformUI.getWorkbench().getModalDialogShellProvider().getShell(), TITLE, null, text, MessageDialog.QUESTION, 0, buttons).open());
		return answer[0];
	}

	/** In the console, and in the Progress view, where it can be stopped. */
	private static void runs(IProject project, String what, String shown, Runnable after) throws CoreException {
		ILaunch launch = new Launch(null, ILaunchManager.RUN_MODE, null);
		launch.setAttribute(DebugPlugin.ATTR_CAPTURE_OUTPUT, "true");
		IProcess process = JopLaunch.start(project, List.of(what), null, launch);
		DebugPlugin.getDefault().getLaunchManager().addLaunch(launch);
		Job job = new Job(shown + " " + project.getName()) {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				monitor.beginTask(getName(), IProgressMonitor.UNKNOWN);
				try {
					while (!process.isTerminated()) {
						if (monitor.isCanceled()) {
							process.terminate();
							return Status.CANCEL_STATUS;
						}
						Thread.sleep(300);
					}
					if (process.getExitValue() != 0) return new Status(IStatus.ERROR, JopLaunch.class, shown + " " + project.getName() + " did not succeed. The console says why.");
					if (after != null) PlatformUI.getWorkbench().getDisplay().asyncExec(after);
					return Status.OK_STATUS;
				} catch (CoreException e) {
					return e.getStatus();
				} catch (InterruptedException e) {
					return Status.CANCEL_STATUS;
				}
			}
		};
		job.setUser(false);
		job.schedule();
	}

	private static void build(IProject project, Runnable after) throws CoreException {
		runs(project, "bitstream", "Building the FPGA design of", after);
	}

	/** The project's menu, JOP FPGA Design. */
	public abstract static class Command extends AbstractHandler {

		public static class Build extends Command {
			@Override void go(IProject p) throws CoreException { build(p, null); }
		}

		public static class Load extends Command {
			@Override void go(IProject p) throws CoreException { runs(p, "load", "Loading the FPGA design of", null); }
		}

		abstract void go(IProject project) throws CoreException;

		@Override
		public Object execute(ExecutionEvent event) {
			Object o = HandlerUtil.getCurrentStructuredSelection(event).getFirstElement();
			IResource r = Adapters.adapt(o, IResource.class);
			IJavaElement e = r == null ? Adapters.adapt(o, IJavaElement.class) : null;
			IProject project = r != null ? r.getProject() : e != null ? e.getJavaProject().getProject() : null;
			if (project == null || !JopNature.has(project)) return null;
			try {
				go(project);
			} catch (CoreException x) {
				ErrorDialog.openError(HandlerUtil.getActiveShell(event), TITLE, null, x.getStatus());
			}
			return null;
		}
	}
}
