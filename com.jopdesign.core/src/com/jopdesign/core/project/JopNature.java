package com.jopdesign.core.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

import org.eclipse.core.resources.ICommand;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IProjectNature;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;

/** A Java project whose programs are for JOP: it has a jop.toml, and a builder that has its design made. */
public class JopNature implements IProjectNature {

	public static final String ID = "com.jopdesign.core.jopNature";

	private IProject project;

	@Override
	public void configure() throws CoreException {
		IProjectDescription d = project.getDescription();
		List<ICommand> all = new ArrayList<>(Arrays.asList(d.getBuildSpec()));
		if (all.stream().anyMatch(c -> c.getBuilderName().equals(JopBuilder.ID))) return;
		ICommand jop = d.newCommand();
		jop.setBuilderName(JopBuilder.ID);
		// Before Java's: it makes the library the Java is compiled against.
		all.add(0, jop);
		d.setBuildSpec(all.toArray(ICommand[]::new));
		project.setDescription(d, null);
	}

	@Override
	public void deconfigure() throws CoreException {
		IProjectDescription d = project.getDescription();
		d.setBuildSpec(Arrays.stream(d.getBuildSpec()).filter(c -> !c.getBuilderName().equals(JopBuilder.ID)).toArray(ICommand[]::new));
		project.setDescription(d, null);
	}

	@Override
	public IProject getProject() {
		return project;
	}

	@Override
	public void setProject(IProject project) {
		this.project = project;
	}

	public static boolean has(IProject project) {
		try {
			return project.isOpen() && project.hasNature(ID);
		} catch (CoreException e) {
			return false;
		}
	}

	public static IFile toml(IProject project) {
		return project.getFile(JopToml.FILE);
	}

	/** Where its unit tests are: jop.toml says, or it is `test`. It need not be there. */
	public static IFolder tests(IProject project) {
		String at = "";
		try {
			if (toml(project).exists()) at = new JopToml(toml(project).readString()).get("test");
		} catch (CoreException e) {
			// It is for the build to say what is wrong with it.
		}
		return project.getFolder(at.isBlank() ? "test" : at);
	}

	/** Where the microcode's sources are seen in the project: a link to its repository's. */
	public static IFolder microcode(IProject project) {
		return project.getFolder("microcode");
	}

	/** Makes that link, if it is not there. */
	public static void link(IProject project) throws CoreException {
		IFolder at = microcode(project);
		Path sources = JopCommand.repository(project).resolve("asm/src");
		if (at.isLinked() && sources.toUri().equals(at.getRawLocationURI())) return;
		if (at.exists() && !at.isLinked()) throw JopCommand.failure("The project has a folder " + at.getName() + " of its own, where JOP's microcode is to be seen", null);
		at.createLink(sources.toUri(), IResource.REPLACE, null);
	}

	/** The project's platform, as `jop make` has left it; null before that. */
	public static Path platform(IProject project) {
		if (project.getLocation() == null) return null;
		Path own = project.getLocation().toPath().resolve(".jop");
		Properties made = new Properties();
		try (var in = Files.newBufferedReader(own.resolve("made.properties"))) {
			made.load(in);
		} catch (IOException e) {
			return null;
		}
		Path platform = own.resolve(made.getProperty("platform", ""));
		return Files.isRegularFile(platform.resolve("platform.toml")) ? platform : null;
	}
}
