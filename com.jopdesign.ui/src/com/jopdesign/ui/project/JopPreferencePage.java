package com.jopdesign.ui.project;

import java.nio.file.Path;

import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.preference.DirectoryFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringButtonFieldEditor;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.preferences.ScopedPreferenceStore;

import com.jopdesign.core.JopCorePlugin;
import com.jopdesign.core.project.JopCommand;

/** Where jop-spinalhdl is, and where a project's own copy of it comes from. */
public class JopPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	public JopPreferencePage() {
		super(GRID);
		var store = new ScopedPreferenceStore(InstanceScope.INSTANCE, JopCorePlugin.PLUGIN_ID);
		store.setDefault(JopCommand.CLONE_FROM, JopCommand.USUAL);
		setPreferenceStore(store);
		setDescription("Projects for JOP are made and run by the jop command of a jop-spinalhdl repository.");
	}

	/** A text with a button beside it that puts its default back, to be pressed if it is another. */
	private static final class WithDefault extends StringButtonFieldEditor {

		private final String usual;

		WithDefault(String key, String label, String usual, Composite parent) {
			this.usual = usual;
			init(key, label);
			setChangeButtonText("Default");
			createControl(parent);
			getTextControl().addModifyListener(e -> getChangeControl(parent).setEnabled(!getStringValue().equals(usual)));
		}

		@Override
		protected String changePressed() {
			return usual;
		}
	}

	private DirectoryFieldEditor repository;

	/** Where the repository is has no default, and is kept. */
	@Override
	protected void performDefaults() {
		String at = repository.getStringValue();
		super.performDefaults();
		repository.setStringValue(at);
	}

	@Override
	protected void createFieldEditors() {
		addField(repository = new DirectoryFieldEditor(JopCommand.REPOSITORY, "&Repository on this computer:", getFieldEditorParent()) {
			@Override
			protected boolean doCheckState() {
				String at = getTextControl().getText().strip();
				String wrong = at.isEmpty() ? null : JopCommand.wrong(Path.of(at));
				if (wrong != null) setErrorMessage(wrong);
				return wrong == null;
			}
		});
		addField(new WithDefault(JopCommand.CLONE_FROM, "&Clone new copies from:", JopCommand.USUAL, getFieldEditorParent()));
	}

	@Override
	public void init(IWorkbench workbench) {
		// Nothing of the workbench is needed.
	}
}
