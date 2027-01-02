package com.jopdesign.ui.wizard;

import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.ProjectScope;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jface.dialogs.ErrorDialog;
import org.eclipse.jface.resource.ResourceLocator;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.wizard.Wizard;
import org.eclipse.ui.INewWizard;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.actions.WorkspaceModifyOperation;
import org.eclipse.ui.ide.IDE;
import org.osgi.service.prefs.BackingStoreException;

import com.jopdesign.core.JopCorePlugin;
import com.jopdesign.core.project.JopCommand;
import com.jopdesign.core.project.JopLibrary;
import com.jopdesign.core.project.JopNature;
import com.jopdesign.core.project.JopToml;
import com.jopdesign.ui.project.GitView;
import com.jopdesign.ui.project.NewJopProjectPage;

/** File > New > JOP Project: a Java project with JOP's library, a jop.toml and a program to begin with. */
public class NewJopProjectWizard extends Wizard implements INewWizard {

	private static final String HELLO = """
		public class Hello {

			public static void main(String[] args) {
				int sum = 0;
				for (int i = 1; i <= 100; ++i) {
					sum += i;
				}
				System.out.println("Hello from JOP, 1 to 100 is " + sum);
			}
		}
		""";

	private NewJopProjectPage page;
	private IWorkbench workbench;

	@Override
	public void init(IWorkbench workbench, IStructuredSelection selection) {
		this.workbench = workbench;
		setWindowTitle("New JOP Project");
		setNeedsProgressMonitor(true);
		ResourceLocator.imageDescriptorFromBundle("com.jopdesign.ui", "icons/jop-banner.png").ifPresent(this::setDefaultPageImageDescriptor);
	}

	@Override
	public void addPages() {
		addPage(page = new NewJopProjectPage());
	}

	@Override
	public boolean performCancel() {
		page.forget();
		return true;
	}

	@Override
	public boolean performFinish() {
		String name = page.name(), preset = page.preset(), repository = page.repository();
		boolean own = page.own();
		if (!own && !repository.equals(String.valueOf(JopCommand.repository()))) {
			var node = InstanceScope.INSTANCE.getNode(JopCorePlugin.PLUGIN_ID);
			node.put(JopCommand.REPOSITORY, repository);
			try {
				node.flush();
			} catch (BackingStoreException e) {
				// It is asked for again the next time.
			}
		}
		IProject project = ResourcesPlugin.getWorkspace().getRoot().getProject(name);
		try {
			getContainer().run(true, true, new WorkspaceModifyOperation() {
				@Override
				protected void execute(IProgressMonitor monitor) throws CoreException {
					make(project, preset, own, monitor);
				}
			});
			IDE.openEditor(workbench.getActiveWorkbenchWindow().getActivePage(), project.getFile("src/Hello.java"));
		} catch (InvocationTargetException e) {
			if (e.getCause() instanceof CoreException c) ErrorDialog.openError(getShell(), "New JOP Project", null, c.getStatus());
			else throw new IllegalStateException(e.getCause());
			return false;
		} catch (InterruptedException e) {
			return false;
		} catch (CoreException e) {
			// The project is there; only its editor is not.
		}
		return true;
	}

	public static void make(IProject project, String preset, boolean own, IProgressMonitor monitor) throws CoreException {
		IProjectDescription d = project.getWorkspace().newProjectDescription(project.getName());
		project.create(d, monitor);
		project.open(monitor);
		project.setDefaultCharset("UTF-8", monitor);
		if (own) JopCommand.own(project, NewJopProjectPage.COPY);
		JopToml toml = new JopToml("# What this project's programs are for; `jop help` says what can be in here.\n");
		toml.set("preset", preset);
		toml.set("main", "src/Hello.java");
		write(JopNature.toml(project), toml.toString());
		IFolder src = project.getFolder("src");
		src.create(true, true, monitor);
		write(src.getFile("Hello.java"), HELLO);
		IFolder tests = JopNature.tests(project);
		tests.create(true, true, monitor);
		// As jop build compiles them.
		var java = new ProjectScope(project).getNode(JavaCore.PLUGIN_ID);
		for (String level : new String[] { JavaCore.COMPILER_SOURCE, JavaCore.COMPILER_COMPLIANCE, JavaCore.COMPILER_CODEGEN_TARGET_PLATFORM }) java.put(level, "1.8");
		try {
			java.flush();
		} catch (BackingStoreException e) {
			throw JopCommand.failure("cannot write the project's settings", e);
		}
		d = project.getDescription();
		d.setNatureIds(new String[] { JopNature.ID, JavaCore.NATURE_ID });
		project.setDescription(d, monitor);
		IJavaProject p = JavaCore.create(project);
		p.setRawClasspath(new IClasspathEntry[] { JavaCore.newSourceEntry(src.getFullPath()), JavaCore.newSourceEntry(tests.getFullPath()), JavaCore.newContainerEntry(JopLibrary.PATH) },
			project.getFullPath().append("bin"), monitor);
		GitView.show(project);
	}

	private static void write(IFile file, String text) throws CoreException {
		file.create(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), true, null);
	}
}
