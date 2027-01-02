package com.jopdesign.ui.project;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.QualifiedName;
import org.eclipse.egit.core.RepositoryUtil;

import com.jopdesign.core.project.JopCopy;

/** A project's copy of jop-spinalhdl in the Git plugin's view, Git Repositories, if that plugin is there: to pull it, or look at its history. */
public final class GitView {

	private static final QualifiedName GIVEN = new QualifiedName("com.jopdesign.ui", "inGitView");

	private GitView() {}

	/** Once for each copy: whoever takes it out of the view does not want it there. */
	public static void show(IProject project) {
		Path copy = JopCopy.of(project);
		if (copy == null || !Files.isDirectory(copy.resolve(".git")) || Platform.getBundle("org.eclipse.egit.core") == null) return;
		try {
			if (copy.toString().equals(project.getPersistentProperty(GIVEN))) return;
			RepositoryUtil.INSTANCE.addConfiguredRepository(copy.resolve(".git").toFile());
			project.setPersistentProperty(GIVEN, copy.toString());
		} catch (CoreException | IllegalArgumentException | LinkageError e) {
			// It is not in the view, and everything else works without.
		}
	}
}
