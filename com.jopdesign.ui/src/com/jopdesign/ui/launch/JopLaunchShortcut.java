package com.jopdesign.ui.launch;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.ui.DebugUITools;
import org.eclipse.debug.ui.ILaunchShortcut;
import org.eclipse.jface.dialogs.ErrorDialog;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.IEditorPart;

import com.jopdesign.core.project.JopNature;

/** Run As and Debug As > JOP Program ...: in the simulator, in hardware simulation, on the board. */
public abstract class JopLaunchShortcut implements ILaunchShortcut {

	public static class Simulator extends JopLaunchShortcut { public Simulator() { super(JopLaunch.SIMULATOR); } }

	public static class Design extends JopLaunchShortcut { public Design() { super(JopLaunch.DESIGN); } }

	/** Its microcode, from reset. */
	public static class Microcode extends JopLaunchShortcut { public Microcode() { super("microcode"); } }

	public static class Board extends JopLaunchShortcut { public Board() { super(JopLaunch.BOARD); } }

	public static class TestsInSimulator extends JopLaunchShortcut { public TestsInSimulator() { super(JopLaunch.SIMULATOR, true); } }

	public static class TestsInDesign extends JopLaunchShortcut { public TestsInDesign() { super(JopLaunch.DESIGN, true); } }

	public static class TestsOnBoard extends JopLaunchShortcut { public TestsOnBoard() { super(JopLaunch.BOARD, true); } }

	private final String on;
	private final boolean tests;

	private JopLaunchShortcut(String on) {
		this(on, false);
	}

	private JopLaunchShortcut(String on, boolean tests) {
		this.on = on;
		this.tests = tests;
	}

	@Override
	public void launch(ISelection selection, String mode) {
		if (selection instanceof IStructuredSelection s && !s.isEmpty()) launch(resource(s.getFirstElement()), mode);
	}

	/** Its file, also of a class's main or of a class in a class: Eclipse gives no file for those. */
	private static IResource resource(Object o) {
		IResource r = Adapters.adapt(o, IResource.class);
		IJavaElement e = r == null ? Adapters.adapt(o, IJavaElement.class) : null;
		return e == null ? r : e.getResource();
	}

	@Override
	public void launch(IEditorPart editor, String mode) {
		launch(Adapters.adapt(editor.getEditorInput(), IFile.class), mode);
	}

	private void launch(IResource what, String mode) {
		if (what == null || !JopNature.has(what.getProject())) return;
		try {
			DebugUITools.launch(configuration(tests ? JopTestLaunch.TYPE : on.equals("microcode") ? JopMicrocodeLaunch.TYPE : JopLaunch.TYPE, what.getProject(), what instanceof IFile f && "java".equals(f.getFileExtension()) ? f.getProjectRelativePath().toString() : "", on), mode);
		} catch (CoreException e) {
			ErrorDialog.openError(null, "JOP Program", null, e.getStatus());
		}
	}

	/** The one there is, or a new one. */
	public static ILaunchConfiguration configuration(IProject project, String main, String on) throws CoreException {
		return configuration(on.equals("microcode") ? JopMicrocodeLaunch.TYPE : JopLaunch.TYPE, project, main, on);
	}

	public static ILaunchConfiguration configuration(String of, IProject project, String main, String on) throws CoreException {
		var manager = DebugPlugin.getDefault().getLaunchManager();
		var type = manager.getLaunchConfigurationType(of);
		for (ILaunchConfiguration c : manager.getLaunchConfigurations(type)) {
			if (c.getAttribute(JopLaunch.PROJECT, "").equals(project.getName()) && c.getAttribute(JopLaunch.MAIN, "").equals(main) && c.getAttribute(JopLaunch.ON, "").equals(on)) return c;
		}
		String name = project.getName() + (main.isEmpty() ? "" : " " + main.replaceFirst(".*/", "").replace(".java", ""));
		ILaunchConfigurationWorkingCopy c = type.newInstance(null, manager.generateLaunchConfigurationName(name + (of.equals(JopTestLaunch.TYPE) ? " tests" : "") + " (" + (on.equals(JopLaunch.DESIGN) ? "hardware simulation" : on) + ")"));
		c.setAttribute(JopLaunch.PROJECT, project.getName());
		c.setAttribute(JopLaunch.MAIN, main);
		c.setAttribute(JopLaunch.ON, on);
		c.setMappedResources(new IResource[] { project });
		return c.doSave();
	}
}
