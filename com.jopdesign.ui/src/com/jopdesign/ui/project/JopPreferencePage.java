package com.jopdesign.ui.project;

import java.nio.file.Path;

import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.preference.DirectoryFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.preferences.ScopedPreferenceStore;

import com.jopdesign.core.JopCorePlugin;
import com.jopdesign.core.project.JopCommand;

/** Where jop-spinalhdl is. */
public class JopPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	public JopPreferencePage() {
		super(GRID);
		setPreferenceStore(new ScopedPreferenceStore(InstanceScope.INSTANCE, JopCorePlugin.PLUGIN_ID));
		setDescription("Projects for JOP are made and run by the jop command of a jop-spinalhdl repository.");
	}

	@Override
	protected void createFieldEditors() {
		addField(new DirectoryFieldEditor(JopCommand.REPOSITORY, "&Repository:", getFieldEditorParent()) {
			@Override
			protected boolean doCheckState() {
				String at = getTextControl().getText().strip();
				String wrong = at.isEmpty() ? null : JopCommand.wrong(Path.of(at));
				if (wrong != null) setErrorMessage(wrong);
				return wrong == null;
			}
		});
	}

	@Override
	public void init(IWorkbench workbench) {
		// Nothing of the workbench is needed.
	}
}
