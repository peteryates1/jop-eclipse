package com.jopdesign.ui.project;

import java.nio.file.Path;

import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import com.jopdesign.core.project.JopCommand;

/** A name, the repository if it is not known, and one of its presets. */
public class NewJopProjectPage extends WizardPage {

	private Text name, repository;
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
		Button browse = new Button(c, SWT.PUSH);
		browse.setText("Browse...");
		browse.addListener(SWT.Selection, e -> {
			String at = new DirectoryDialog(getShell()).open();
			if (at != null) repository.setText(at);
		});
		presets = new PresetTree(c, this::check);
		if (JopCommand.repository() != null) repository.setText(JopCommand.repository().toString());
		show();
		name.addModifyListener(e -> check());
		repository.addModifyListener(e -> { show(); check(); });
		setControl(c);
		setPageComplete(false);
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
