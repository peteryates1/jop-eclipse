package com.jopdesign.ui.project;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.window.Window;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import com.jopdesign.core.project.JopCommand;

/** A name, the repository, which can be a new copy for this project, and one of its presets. */
public class NewJopProjectPage extends WizardPage {

	private static final String FROM = "https://github.com/peteryates1/jop-spinalhdl.git";
	/** The copy's folder in the project. */
	public static final String COPY = "jop-spinalhdl";

	private Text name, repository;
	private Button browse, clone;
	private Path copied;
	private PresetTree presets;
	private String trouble;

	public NewJopProjectPage() {
		super("jop", "JOP Project", null);
		setDescription("Which design are its programs for? It can be changed later.");
	}

	@Override
	public void createControl(Composite parent) {
		Composite c = new Composite(parent, SWT.NONE);
		GridLayoutFactory.swtDefaults().numColumns(3).applyTo(c);
		name = text(c, "Project name:", 2);
		repository = text(c, "jop-spinalhdl:", 1);
		browse = new Button(c, SWT.PUSH);
		browse.setText("Browse...");
		browse.addListener(SWT.Selection, e -> {
			String at = new DirectoryDialog(getShell()).open();
			if (at != null) repository.setText(at);
		});
		new Label(c, SWT.NONE);
		clone = new Button(c, SWT.PUSH);
		clone.setText("Clone a Copy for This Project...");
		clone.setEnabled(false);
		GridDataFactory.fillDefaults().align(SWT.BEGINNING, SWT.CENTER).span(2, 1).applyTo(clone);
		clone.addListener(SWT.Selection, e -> copy());
		presets = new PresetTree(c, this::check);
		if (JopCommand.repository() != null) repository.setText(JopCommand.repository().toString());
		show();
		name.addModifyListener(e -> check());
		repository.addModifyListener(e -> { show(); check(); });
		setControl(c);
		setPageComplete(false);
	}

	/** Now, for its presets are to be chosen from. */
	private void copy() {
		InputDialog from = new InputDialog(getShell(), "Clone a Copy", "The project gets a jop-spinalhdl of its own, to change as it needs. Clone it from:", FROM, null);
		if (from.open() != Window.OK) return;
		Path to = ResourcesPlugin.getWorkspace().getRoot().getLocation().toPath().resolve(name()).resolve(COPY);
		String wrong = null;
		if (Files.exists(to)) wrong = to + " is there already";
		else try {
			getContainer().run(true, true, monitor -> {
				monitor.beginTask("Cloning into " + to, IProgressMonitor.UNKNOWN);
				try {
					JopCommand.copy(from.getValue().strip(), to, monitor);
				} catch (CoreException e) {
					throw new InvocationTargetException(e);
				} catch (OperationCanceledException e) {
					throw new InterruptedException();
				}
			});
			copied = to;
			// The copy is in this project's folder.
			for (Control c : new Control[] { name, repository, browse, clone }) c.setEnabled(false);
			repository.setText(to.toString());
			return;
		} catch (InvocationTargetException e) {
			wrong = e.getCause().getMessage();
			remove(to);
		} catch (InterruptedException e) {
			remove(to);
			return;
		}
		setErrorMessage(wrong);
	}

	/** The project is not made after all. */
	public void forget() {
		if (copied != null) remove(copied);
	}

	private static void remove(Path copy) {
		if (Files.isDirectory(copy)) try (var all = Files.walk(copy)) {
			for (Path p : all.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
		} catch (IOException | UncheckedIOException e) {
			// What is left of it is named when somebody tries again.
		}
		// The project's folder, if there is nothing else in it.
		copy.getParent().toFile().delete();
	}

	/** Whether the project has a copy of its own. */
	public boolean own() {
		return copied != null;
	}

	private static Text text(Composite c, String label, int span) {
		new Label(c, SWT.NONE).setText(label);
		Text t = new Text(c, SWT.BORDER);
		GridDataFactory.fillDefaults().grab(true, false).span(span, 1).applyTo(t);
		return t;
	}

	private void show() {
		trouble = presets.show(repository().isEmpty() ? null : Path.of(repository()), "");
		if (repository().isEmpty()) trouble = "Where is the jop-spinalhdl repository?";
	}

	private void check() {
		IStatus named = ResourcesPlugin.getWorkspace().validateName(name(), IResource.PROJECT);
		String wrong = trouble != null ? trouble : name().isEmpty() ? "" : !named.isOK() ? named.getMessage()
			: ResourcesPlugin.getWorkspace().getRoot().getProject(name()).exists() ? "There is a project " + name() + " already" : null;
		clone.setEnabled(copied == null && !name().isEmpty() && named.isOK() && !ResourcesPlugin.getWorkspace().getRoot().getProject(name()).exists());
		setErrorMessage(wrong == null || wrong.isEmpty() ? null : wrong);
		setPageComplete(wrong == null && !preset().isEmpty());
	}

	public String name() {
		return name.getText().strip();
	}

	public String repository() {
		return repository.getText().strip();
	}

	public String preset() {
		return presets.selected();
	}
}
