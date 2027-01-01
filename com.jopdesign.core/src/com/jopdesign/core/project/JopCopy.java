package com.jopdesign.core.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ProjectScope;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.preferences.InstanceScope;

import com.jopdesign.core.JopCorePlugin;

/** A project's own copy of jop-spinalhdl: whether it is behind the repository it was cloned from, and bringing it up to date. By git itself. */
public final class JopCopy {

	/** The preference that says whether it is asked for once a day. */
	public static final String LOOK = "lookForUpdates";

	private JopCopy() {}

	public static boolean looks() {
		return InstanceScope.INSTANCE.getNode(JopCorePlugin.PLUGIN_ID).getBoolean(LOOK, true);
	}

	/** The project's own, or null: the one in the preferences is for its owner to look after. */
	public static Path of(IProject project) {
		if (!JopNature.has(project) || project.getLocation() == null) return null;
		String own = new ProjectScope(project).getNode(JopCorePlugin.PLUGIN_ID).get(JopCommand.REPOSITORY, "");
		Path at = own.isBlank() ? null : project.getLocation().toPath().resolve(own);
		return at != null && Files.exists(at.resolve(".git")) ? at : null;
	}

	/** Whether a day has gone by since somebody last asked. */
	public static boolean due(Path copy) {
		Path asked = copy.resolve(".git/FETCH_HEAD");
		try {
			return Files.getLastModifiedTime(Files.exists(asked) ? asked : copy.resolve(".git/HEAD")).toInstant().isBefore(Instant.now().minus(Duration.ofDays(1)));
		} catch (IOException e) {
			return false;
		}
	}

	/** Asks where it was cloned from what there is now. Nothing in the copy's files changes. */
	public static void fetch(Path copy, IProgressMonitor monitor) throws CoreException {
		git(copy, monitor, "fetch", "--quiet");
	}

	/** By how many commits it is behind, as of the last time somebody asked; -1 if it follows nobody. */
	public static int behind(Path copy) {
		return count(copy, "HEAD..@{upstream}");
	}

	private static int count(Path copy, String range) {
		try {
			return Integer.parseInt(git(copy, null, "rev-list", "--count", range));
		} catch (CoreException | NumberFormatException e) {
			return -1;
		}
	}

	/** To what there is now; or an exception that says why not, and it is as it was. */
	public static void update(Path copy, IProgressMonitor monitor) throws CoreException {
		fetch(copy, monitor);
		int own = count(copy, "@{upstream}..HEAD");
		if (own > 0) throw JopCommand.failure(copy + " has " + own + (own == 1 ? " commit" : " commits") + " of its own, and is left as it is: git can merge them", null);
		try {
			git(copy, monitor, "merge", "--quiet", "--ff-only", "@{upstream}");
		} catch (CoreException e) {
			String changed = git(copy, monitor, "diff", "--name-only", "HEAD").replace("\n", ", ");
			throw changed.isEmpty() ? e : JopCommand.failure(copy + " is left as it is: these were changed here, and would be written over: " + changed, e);
		}
	}

	private static String git(Path copy, IProgressMonitor monitor, String... args) throws CoreException {
		// Nobody is there to type a password.
		List<String> line = new ArrayList<>(List.of("git", "-c", "core.askPass=true", "-c", "credential.interactive=false"));
		line.addAll(List.of(args));
		return JopCommand.run(line, copy.toFile(), monitor);
	}
}
