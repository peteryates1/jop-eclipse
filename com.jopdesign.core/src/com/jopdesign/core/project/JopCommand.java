package com.jopdesign.core.project;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.preferences.InstanceScope;

import com.jopdesign.core.JopCorePlugin;

/**
 * The `jop` of a jop-spinalhdl repository. Everything the plugin does to a program or a design
 * is one of its commands: what is known about boards, presets, linking and simulating is known
 * there, and works without Eclipse as well.
 */
public final class JopCommand {

	/** The preference that says where the repository is. */
	public static final String REPOSITORY = "repository";

	private JopCommand() {}

	/** Where the repository is, or null; $JOP_REPOSITORY if the preference does not say. */
	public static Path repository() {
		String at = InstanceScope.INSTANCE.getNode(JopCorePlugin.PLUGIN_ID).get(REPOSITORY, "");
		if (at.isBlank() && System.getenv("JOP_REPOSITORY") != null) at = System.getenv("JOP_REPOSITORY");
		return at.isBlank() ? null : Path.of(at.strip());
	}

	/** What is wrong with this folder as a repository, or null. */
	public static String wrong(Path repository) {
		if (repository == null) return "Say where jop-spinalhdl is: Window > Preferences > JOP";
		return Files.isExecutable(repository.resolve("jop")) ? null : repository + " has no jop: it is no jop-spinalhdl, or an old one";
	}

	public static List<String> line(List<String> args) throws CoreException {
		String wrong = wrong(repository());
		if (wrong != null) throw failure(wrong, null);
		List<String> line = new ArrayList<>(List.of(repository().resolve("jop").toString()));
		line.addAll(args);
		return line;
	}

	/** Runs it, and gives what it says; a command that fails is a CoreException with its last line. */
	public static String run(File folder, IProgressMonitor monitor, String... args) throws CoreException {
		return run(line(List.of(args)), folder, monitor);
	}

	/** The presets of this repository, which need not be the one in the preferences yet: a board's line, then its presets', indented. */
	public static List<String> presets(Path repository) throws CoreException {
		String wrong = wrong(repository);
		if (wrong != null) throw failure(wrong, null);
		return run(List.of(repository.resolve("jop").toString(), "presets"), repository.toFile(), null).lines().toList();
	}

	private static String run(List<String> line, File folder, IProgressMonitor monitor) throws CoreException {
		try {
			Path said = Files.createTempFile("jop", ".txt");
			try {
				Process p = new ProcessBuilder(line).directory(folder).redirectErrorStream(true)
					.redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null"))).redirectOutput(said.toFile()).start();
				while (!p.waitFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)) {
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

	public static CoreException failure(String what, Throwable why) {
		return new CoreException(new Status(IStatus.ERROR, JopCorePlugin.PLUGIN_ID, what, why));
	}
}
