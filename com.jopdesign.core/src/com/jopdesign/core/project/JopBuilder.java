package com.jopdesign.core.project;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.jobs.ISchedulingRule;

/** `jop make`: the design's library and simulators, when there is something new. What it says against jop.toml is a problem there. */
public class JopBuilder extends IncrementalProjectBuilder {

	public static final String ID = "com.jopdesign.core.jopBuilder";
	public static final String PROBLEM = "com.jopdesign.core.jopProblem";

	@Override
	protected IProject[] build(int kind, Map<String, String> args, IProgressMonitor monitor) throws CoreException {
		IProject project = getProject();
		IFile toml = JopNature.toml(project);
		project.deleteMarkers(PROBLEM, true, IResource.DEPTH_INFINITE);
		if (!toml.exists()) {
			problem(project, "The project has no jop.toml, which says which design it is for");
			return null;
		}
		monitor.subTask("The design of " + project.getName());
		try {
			JopCommand.run(project.getLocation().toFile(), monitor, "make");
		} catch (CoreException e) {
			problem(toml, e.getStatus().getMessage());
			return null;
		}
		JopLibrary.set(project);
		return null;
	}

	/** A design takes most of a minute, and nothing in the project may be held as long: it only reads jop.toml. */
	@Override
	public ISchedulingRule getRule(int kind, Map<String, String> args) {
		return null;
	}

	private static final Pattern AT_LINE = Pattern.compile("^(?:.*/)?(\\w[\\w-]*\\.toml):(?:(\\d+):)? (.*?)(?: \\(line (\\d+), column \\d+\\))?$");

	/** At the line and in the file it names, jop.toml or the project's own design, or here. */
	private static void problem(IResource here, String what) throws CoreException {
		Matcher m = AT_LINE.matcher(what);
		IResource at = m.matches() && here.getProject().getFile(m.group(1)).exists() ? here.getProject().getFile(m.group(1)) : here;
		boolean named = m.matches();
		String line = !named ? null : m.group(2) != null ? m.group(2) : m.group(4);
		IMarker marker = at.createMarker(PROBLEM);
		marker.setAttribute(IMarker.SEVERITY, IMarker.SEVERITY_ERROR);
		marker.setAttribute(IMarker.LINE_NUMBER, line == null ? 1 : Integer.parseInt(line));
		marker.setAttribute(IMarker.MESSAGE, named ? m.group(3) : what);
	}
}
