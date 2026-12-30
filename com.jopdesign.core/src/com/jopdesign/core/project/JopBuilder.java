package com.jopdesign.core.project;

import java.util.Map;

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
		monitor.subTask("The design of " + new JopToml(toml.readString()).get("preset"));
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

	private static void problem(IResource at, String what) throws CoreException {
		var line = java.util.regex.Pattern.compile("^.*jop\\.toml:(\\d+): (.*)$").matcher(what);
		boolean named = line.matches();
		IMarker m = at.createMarker(PROBLEM);
		m.setAttribute(IMarker.SEVERITY, IMarker.SEVERITY_ERROR);
		m.setAttribute(IMarker.LINE_NUMBER, named ? Integer.parseInt(line.group(1)) : 1);
		m.setAttribute(IMarker.MESSAGE, named ? line.group(2) : what);
	}
}
