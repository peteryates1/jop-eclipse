package com.jopdesign.ui.project;

import java.nio.file.Path;

import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.DirectoryFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringButtonFieldEditor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.preferences.ScopedPreferenceStore;

import com.jopdesign.core.JopCorePlugin;
import com.jopdesign.core.project.JopCommand;
import com.jopdesign.core.project.JopCopy;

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

	/** A box to tick, with a button beside it that puts its default back, to be pressed if it is another. */
	private static final class TickedByDefault extends BooleanFieldEditor {

		private final Button usual;

		TickedByDefault(String key, String label, Composite parent) {
			super(key, label, parent);
			usual = new Button(parent, SWT.PUSH);
			usual.setText("Default");
			usual.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
			usual.addListener(SWT.Selection, e -> {
				loadDefault();
				shows(true);
			});
		}

		@Override
		public int getNumberOfControls() {
			return 2;
		}

		@Override
		protected void adjustForNumColumns(int columns) {
			super.adjustForNumColumns(columns - 1);
		}

		@Override
		protected void doLoad() {
			super.doLoad();
			shows(getBooleanValue());
		}

		@Override
		protected void valueChanged(boolean before, boolean now) {
			super.valueChanged(before, now);
			shows(now);
		}

		private void shows(boolean now) {
			usual.setEnabled(!now);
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
		getPreferenceStore().setDefault(JopCopy.LOOK, true);
		addField(new TickedByDefault(JopCopy.LOOK, "&Look once a day whether a project's copy is behind", getFieldEditorParent()));
	}

	@Override
	public void init(IWorkbench workbench) {
		// Nothing of the workbench is needed.
	}
}
