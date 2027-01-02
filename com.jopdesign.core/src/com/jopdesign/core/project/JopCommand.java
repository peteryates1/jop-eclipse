package com.jopdesign.core.project;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.eclipse.core.resources.FileInfoMatcherDescription;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResourceFilterDescription;
import org.eclipse.core.resources.ProjectScope;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.osgi.service.prefs.BackingStoreException;

import com.jopdesign.core.JopCorePlugin;

/**
 * The `jop` of a jop-spinalhdl repository. Everything the plugin does to a program or a design
 * is one of its commands: what is known about boards, presets, linking and simulating is known
 * there, and works without Eclipse as well.
 */
public final class JopCommand {

	/** The preference that says where the repository is. */
	public static final String REPOSITORY = "repository";

	/** The preference that says where a project's own copy is cloned from: this one, or somebody's fork. */
	public static final String CLONE_FROM = "cloneFrom";
	public static final String USUAL = "https://github.com/peteryates1/jop-spinalhdl.git";

	private JopCommand() {}

	public static String cloneFrom() {
		String from = InstanceScope.INSTANCE.getNode(JopCorePlugin.PLUGIN_ID).get(CLONE_FROM, "");
		return from.isBlank() ? USUAL : from.strip();
	}

	/** Where the repository is, or null; $JOP_REPOSITORY if the preference does not say. */
	public static Path repository() {
		String at = InstanceScope.INSTANCE.getNode(JopCorePlugin.PLUGIN_ID).get(REPOSITORY, "");
		if (at.isBlank() && System.getenv("JOP_REPOSITORY") != null) at = System.getenv("JOP_REPOSITORY");
		return at.isBlank() ? null : Path.of(at.strip());
	}

	/** This project's: a copy of its own, if it has one, or the one in the preferences. */
	public static Path repository(IProject project) {
		String own = new ProjectScope(project).getNode(JopCorePlugin.PLUGIN_ID).get(REPOSITORY, "");
		return own.isBlank() || project.getLocation() == null ? repository() : project.getLocation().toPath().resolve(own);
	}

	/** Gives this project a repository of its own: a folder in it, which Eclipse is not to look through. */
	public static void own(IProject project, String folder) throws CoreException {
		project.createFilter(IResourceFilterDescription.EXCLUDE_ALL | IResourceFilterDescription.FOLDERS,
			new FileInfoMatcherDescription("org.eclipse.core.resources.regexFilterMatcher", Pattern.quote(folder)), 0, null);
		var node = new ProjectScope(project).getNode(JopCorePlugin.PLUGIN_ID);
		node.put(REPOSITORY, folder);
		try {
			node.flush();
		} catch (BackingStoreException e) {
			throw failure("cannot write the project's settings", e);
		}
	}

	/** git clone; the folder must not be there, and its parent need not. */
	public static void copy(String from, Path to, IProgressMonitor monitor) throws CoreException {
		try {
			Files.createDirectories(to.getParent());
		} catch (IOException e) {
			throw failure("cannot make " + to.getParent(), e);
		}
		run(List.of("git", "clone", "--quiet", from, to.toString()), to.getParent().toFile(), monitor);
	}

	/** What is wrong with this folder as a repository, or null. */
	public static String wrong(Path repository) {
		if (repository == null) return "Say where jop-spinalhdl is: Window > Preferences > JOP";
		return Files.isExecutable(repository.resolve("jop")) ? null : repository + " has no jop: it is no jop-spinalhdl, or an old one";
	}

	public static List<String> line(IProject project, List<String> args) throws CoreException {
		Path repository = repository(project);
		String wrong = wrong(repository);
		if (wrong != null) throw failure(wrong, null);
		List<String> line = new ArrayList<>(List.of(repository.resolve("jop").toString()));
		line.addAll(args);
		return line;
	}

	/** Runs it, and gives what it says; a command that fails is a CoreException with its last line. */
	public static String run(IProject project, IProgressMonitor monitor, String... args) throws CoreException {
		return run(line(project, List.of(args)), project.getLocation().toFile(), monitor);
	}

	/** Whether the project's jop has this option: the project may have a repository that is older than this plugin. */
	public static boolean knows(IProject project, String option) throws CoreException {
		return run(project, null, "platform", "help").contains(option);
	}

	/** The presets of this repository, which need not be the one in the preferences yet: a board's line, then its presets', indented. Each with the design, what ran on its board and what it is, after a tab each, if the repository can say. */
	public static List<String> presets(Path repository) throws CoreException {
		String wrong = wrong(repository);
		if (wrong != null) throw failure(wrong, null);
		// One from before 2027 takes no notice of --about, and gives their names.
		return run(List.of(repository.resolve("jop").toString(), "presets", "--about"), repository.toFile(), null).lines().toList();
	}

	static String run(List<String> line, File folder, IProgressMonitor monitor) throws CoreException {
		try {
			Path said = Files.createTempFile("jop", ".txt");
			try {
				Process p = new ProcessBuilder(line).directory(folder).redirectErrorStream(true)
					.redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null"))).redirectOutput(said.toFile()).start();
				String now = null;
				while (!p.waitFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)) {
					String last = monitor == null ? null : doing(said);
					if (last != null && !last.equals(now)) monitor.subTask(now = last);
					if (monitor != null && monitor.isCanceled()) {
						p.descendants().forEach(ProcessHandle::destroy);
						p.destroy();
						throw new org.eclipse.core.runtime.OperationCanceledException();
					}
				}
				String text = Files.readString(said, StandardCharsets.UTF_8).strip();
				if (p.exitValue() == 0) return text;
				String[] lines = text.split("\n");
				throw failure(lines[lines.length - 1].replaceFirst("^jop: ", ""), null);
			} finally {
				Files.delete(said);
			}
		} catch (IOException e) {
			throw failure(e.getMessage(), e);
		} catch (InterruptedException e) {
			throw new org.eclipse.core.runtime.OperationCanceledException();
		}
	}

	/** What jop has said last of what it does, as "making the platform of ...; about a minute"; or null. Not its tools' lines. */
	private static String doing(Path said) throws IOException {
		return Files.readString(said, StandardCharsets.ISO_8859_1).lines().filter(l -> l.startsWith("jop: ")).reduce((a, b) -> b).map(l -> l.substring(5)).orElse(null);
	}

	public static CoreException failure(String what, Throwable why) {
		return new CoreException(new Status(IStatus.ERROR, JopCorePlugin.PLUGIN_ID, what, why));
	}
}
