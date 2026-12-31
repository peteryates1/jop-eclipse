package com.jopdesign.core.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jdt.core.ClasspathContainerInitializer;
import org.eclipse.jdt.core.IClasspathContainer;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;

/** JOP's Java library in the JRE's place on a project's build path: the jars of the project's platform, with their source. */
public class JopLibrary extends ClasspathContainerInitializer {

	public static final IPath PATH = IPath.fromPortableString("com.jopdesign.core.JOP");

	/** Eclipse has none for this project, and asks. It must get one, whatever it remembers: while
	 *  it asks, JavaCore answers with the last session's, and will not keep that by itself. */
	@Override
	public void initialize(IPath path, IJavaProject project) throws CoreException {
		put(project, entries(JopNature.platform(project.getProject())));
	}

	/** After a build. Setting it makes everything be compiled again, so only if it is another. */
	static void set(IProject project) throws CoreException {
		IClasspathEntry[] entries = entries(JopNature.platform(project));
		IJavaProject java = JavaCore.create(project);
		IClasspathContainer now = JavaCore.getClasspathContainer(PATH, java);
		if (now == null || !Arrays.equals(now.getClasspathEntries(), entries)) put(java, entries);
	}

	private static void put(IJavaProject java, IClasspathEntry[] entries) throws CoreException {
		JavaCore.setClasspathContainer(PATH, new IJavaProject[] { java }, new IClasspathContainer[] { new IClasspathContainer() {
			@Override
			public IClasspathEntry[] getClasspathEntries() {
				return entries;
			}

			@Override
			public String getDescription() {
				return entries.length == 0 ? "JOP library (made by the first build)" : "JOP library";
			}

			@Override
			public int getKind() {
				return K_DEFAULT_SYSTEM;
			}

			@Override
			public IPath getPath() {
				return PATH;
			}
		} }, null);
	}

	private static IClasspathEntry[] entries(Path platform) throws CoreException {
		if (platform == null) return new IClasspathEntry[0];
		try (var jars = Files.list(platform.resolve("lib"))) {
			IPath source = IPath.fromPath(platform.resolve("src.zip"));
			// java.lang first.
			return jars.filter(j -> j.toString().endsWith(".jar"))
				.sorted(java.util.Comparator.comparing((Path j) -> !j.endsWith("jop-runtime.jar")).thenComparing(Path::toString))
				.map(j -> JavaCore.newLibraryEntry(IPath.fromPath(j), source, null)).toArray(IClasspathEntry[]::new);
		} catch (IOException e) {
			throw JopCommand.failure("cannot read " + platform, e);
		}
	}
}
