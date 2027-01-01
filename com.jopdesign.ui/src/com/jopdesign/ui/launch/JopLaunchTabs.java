package com.jopdesign.ui.launch;

import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.ui.AbstractLaunchConfigurationTab;
import org.eclipse.debug.ui.AbstractLaunchConfigurationTabGroup;
import org.eclipse.debug.ui.CommonTab;
import org.eclipse.debug.ui.EnvironmentTab;
import org.eclipse.debug.ui.ILaunchConfigurationDialog;
import org.eclipse.debug.ui.ILaunchConfigurationTab;
import org.eclipse.debug.ui.sourcelookup.SourceLookupTab;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import com.jopdesign.core.project.JopNature;

public class JopLaunchTabs extends AbstractLaunchConfigurationTabGroup {

	/** Those of a launch of the microcode, which is in hardware simulation and nowhere else. */
	public static class Microcode extends JopLaunchTabs {
		@Override
		public void createTabs(ILaunchConfigurationDialog dialog, String mode) {
			setTabs(new ILaunchConfigurationTab[] { new Program(true), new EnvironmentTab(), new CommonTab() });
		}
	}

	/** Those of a launch of unit tests. */
	public static class Tests extends JopLaunchTabs {
		@Override
		public void createTabs(ILaunchConfigurationDialog dialog, String mode) {
			setTabs(new ILaunchConfigurationTab[] { new Program(false, "Test class:", "all in the project's folder of tests"), new EnvironmentTab(), new CommonTab() });
		}
	}

	@Override
	public void createTabs(ILaunchConfigurationDialog dialog, String mode) {
		setTabs(new ILaunchConfigurationTab[] { new Program(false), new SourceLookupTab(), new EnvironmentTab(), new CommonTab() });
	}

	private static final class Program extends AbstractLaunchConfigurationTab {

		private static final String[] WHERE = { "In the simulator: quick", "In hardware simulation: the design itself, by Verilator; exact, and slower", "On the board, which holds the design" };

		private Text project, main, terminal;
		private final Button[] on = new Button[WHERE.length];
		private Button loader;
		private final boolean microcode;

		private final String what, all;

		Program(boolean microcode) {
			this(microcode, "Program:", "the one jop.toml names");
		}

		Program(boolean microcode, String what, String all) {
			this.microcode = microcode;
			this.what = what;
			this.all = all;
		}

		@Override
		public void createControl(Composite parent) {
			Composite c = new Composite(parent, SWT.NONE);
			GridLayoutFactory.swtDefaults().numColumns(2).applyTo(c);
			project = text(c, "Project:", "");
			main = text(c, what, all);
			if (microcode) {
				loader = new Button(c, SWT.CHECK);
				loader.setText("The boot loader, which waits for jop run --port on the serial port below");
				GridDataFactory.fillDefaults().span(2, 1).applyTo(loader);
				loader.addListener(SWT.Selection, e -> changed());
			} else for (int i = 0; i < on.length; ++i) {
				on[i] = new Button(c, SWT.RADIO);
				on[i].setText(WHERE[i]);
				GridDataFactory.fillDefaults().span(2, 1).applyTo(on[i]);
				on[i].addListener(SWT.Selection, e -> changed());
			}
			terminal = text(c, "Serial port to make:", "for a terminal, for instance /tmp/jop; empty: Eclipse's console");
			setControl(c);
		}

		private Text text(Composite c, String label, String hint) {
			new Label(c, SWT.NONE).setText(label);
			Text t = new Text(c, SWT.BORDER);
			t.setMessage(hint);
			GridDataFactory.fillDefaults().grab(true, false).applyTo(t);
			t.addModifyListener(e -> changed());
			return t;
		}

		private void changed() {
			if (microcode) main.setEnabled(!loader.getSelection());
			else terminal.setEnabled(on[1].getSelection());
			updateLaunchConfigurationDialog();
		}

		@Override
		public void setDefaults(ILaunchConfigurationWorkingCopy c) {
			c.setAttribute(JopLaunch.ON, JopLaunch.SIMULATOR);
		}

		@Override
		public void initializeFrom(ILaunchConfiguration c) {
			try {
				project.setText(c.getAttribute(JopLaunch.PROJECT, ""));
				main.setText(c.getAttribute(JopLaunch.MAIN, ""));
				terminal.setText(c.getAttribute(JopLaunch.TERMINAL, ""));
				if (microcode) {
					loader.setSelection(c.getAttribute(JopMicrocodeLaunch.LOADER, false));
					main.setEnabled(!loader.getSelection());
					return;
				}
				int where = Math.max(0, JopLaunch.WHERE.indexOf(c.getAttribute(JopLaunch.ON, JopLaunch.SIMULATOR)));
				for (int i = 0; i < on.length; ++i) on[i].setSelection(i == where);
				terminal.setEnabled(where == 1);
			} catch (CoreException e) {
				setErrorMessage(e.getStatus().getMessage());
			}
		}

		@Override
		public void performApply(ILaunchConfigurationWorkingCopy c) {
			c.setAttribute(JopLaunch.PROJECT, project.getText().strip());
			c.setAttribute(JopLaunch.MAIN, main.getText().strip());
			c.setAttribute(JopLaunch.TERMINAL, terminal.getText().strip());
			if (microcode) c.setAttribute(JopMicrocodeLaunch.LOADER, loader.getSelection());
			else for (int i = 0; i < on.length; ++i) if (on[i].getSelection()) c.setAttribute(JopLaunch.ON, JopLaunch.WHERE.get(i));
		}

		@Override
		public boolean isValid(ILaunchConfiguration c) {
			String name = project.getText().strip();
			boolean good = !name.isEmpty() && ResourcesPlugin.getWorkspace().validateName(name, org.eclipse.core.resources.IResource.PROJECT).isOK()
				&& JopNature.has(ResourcesPlugin.getWorkspace().getRoot().getProject(name));
			if (good && microcode && loader.getSelection() && terminal.getText().isBlank()) {
				setErrorMessage("Which serial port is to be made? jop run sends the program there");
				return false;
			}
			setErrorMessage(good ? null : name.isEmpty() ? "Which project?" : "There is no open JOP project " + name);
			return good;
		}

		@Override
		public String getName() {
			return "Program";
		}
	}
}
