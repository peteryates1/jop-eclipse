package com.jopdesign.ui.launch;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.core.expressions.PropertyTester;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.model.IProcess;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.junit.JUnitCore;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;

import com.jopdesign.core.project.JopCommand;
import com.jopdesign.core.project.JopNature;

/** The project's JUnit 5 tests on JOP, by `jop test`, and what became of them in Eclipse's own JUnit view. */
public class JopTestLaunch extends JopLaunch {

	public static final String TYPE = "com.jopdesign.ui.launch.jopTests";
	private static final String VIEW = "org.eclipse.jdt.junit.ResultView";

	@Override
	public void launch(ILaunchConfiguration c, String mode, ILaunch launch, IProgressMonitor monitor) throws CoreException {
		IProject project = project(c);
		String on = c.getAttribute(ON, SIMULATOR), tests = c.getAttribute(MAIN, "");
		if (!JopCommand.knows(project, "jop test")) throw JopCommand.failure("This project's jop-spinalhdl is from before there were unit tests: git pull there brings them", null);
		source(project);
		Path report;
		try {
			report = Files.createTempFile("jop-tests", ".xml");
			Files.delete(report);
		} catch (IOException e) {
			throw JopCommand.failure("cannot make a file for the report", e);
		}
		List<String> args = new ArrayList<>(List.of("test"));
		if (!tests.isBlank()) args.add(tests);
		if (on.equals(DESIGN)) args.add("--model");
		if (on.equals(BOARD)) args.add("--board");
		args.addAll(List.of("--xml", report.toString(), "--project", project.getName()));
		IProcess process = start(project, args, c, launch);
		try {
			while (!process.isTerminated()) {
				if (monitor.isCanceled()) process.terminate();
				Thread.sleep(100);
			}
			// Without one the console says why.
			if (!Files.exists(report)) return;
			PlatformUI.getWorkbench().getDisplay().syncExec(() -> {
				try {
					PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage().showView(VIEW, null, IWorkbenchPage.VIEW_ACTIVATE);
				} catch (PartInitException e) {
					// The results are in the console too.
				}
			});
			JUnitCore.importTestRunSession(report.toFile());
			Files.delete(report);
		} catch (InterruptedException e) {
			process.terminate();
		} catch (IOException e) {
			// It is in the temporary folder.
		}
	}

	/** The folder of the project's tests is one of its source folders: then the editor knows what is in it. */
	private static void source(IProject project) throws CoreException {
		IFolder tests = JopNature.tests(project);
		if (!tests.exists()) return;
		IJavaProject java = JavaCore.create(project);
		IClasspathEntry[] all = java.getRawClasspath();
		if (Arrays.stream(all).anyMatch(e -> e.getEntryKind() == IClasspathEntry.CPE_SOURCE && e.getPath().equals(tests.getFullPath()))) return;
		IClasspathEntry[] more = Arrays.copyOf(all, all.length + 1);
		more[all.length] = JavaCore.newSourceEntry(tests.getFullPath());
		java.setRawClasspath(more, null);
	}

	/** Run As > JOP Unit Tests: for one with tests in it, the project, their folder, or one of them. */
	public static class Tester extends PropertyTester {
		@Override
		public boolean test(Object receiver, String property, Object[] args, Object expected) {
			IResource r = Adapters.adapt(receiver, IResource.class);
			IJavaElement e = r == null ? Adapters.adapt(receiver, IJavaElement.class) : null;
			if (e != null) r = e.getResource();
			if (r == null || r.getProject() == null || !JopNature.has(r.getProject())) return false;
			IFolder tests = JopNature.tests(r.getProject());
			return tests.exists() && (r instanceof IProject || tests.getFullPath().isPrefixOf(r.getFullPath())) && (!(r instanceof IFile) || "java".equals(r.getFileExtension()));
		}
	}
}
