package com.jopdesign.ui.project;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.ICoreRunnable;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.jobs.JobChangeAdapter;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PropertyPage;
import org.eclipse.ui.ide.IDE;

import com.jopdesign.core.project.JopCommand;
import com.jopdesign.core.project.JopCopy;
import com.jopdesign.core.project.JopNature;
import com.jopdesign.core.project.JopToml;

/** A project's jop.toml. Whether it is right is for the build to say, at the line. */
public class JopPropertyPage extends PropertyPage {

	private PresetTree presets;
	private SettingsTable settings;
	private final Map<String, Text> fields = new LinkedHashMap<>();
	private final Map<String, Combo> ports = new LinkedHashMap<>();
	private JopToml toml;

	private IFile file() {
		return JopNature.toml(Adapters.adapt(getElement(), IProject.class));
	}

	@Override
	protected Control createContents(Composite parent) {
		noDefaultAndApplyButton();
		TabFolder tabs = new TabFolder(parent, SWT.NONE);
		try {
			toml = new JopToml(file().readString());
		} catch (CoreException e) {
			setErrorMessage(e.getStatus().getMessage());
			return tabs;
		}
		IProject project = file().getProject();
		Composite c = tab(tabs, "Design");
		Label design = new Label(c, SWT.NONE);
		GridDataFactory.fillDefaults().grab(true, false).span(2, 1).align(SWT.FILL, SWT.CENTER).applyTo(design);
		Button own = new Button(c, SWT.PUSH);
		own.setText("Make It a Design of Its Own");
		own.addListener(SWT.Selection, e -> own(design, own));
		shows(design, own);
		presets = new PresetTree(c, () -> { });
		setErrorMessage(presets.show(JopCommand.repository(project), toml.get("preset")));
		settings = new SettingsTable(tab(tabs, "Settings"), JopNature.platform(project), toml.list("switches"));
		c = tab(tabs, "Program");
		field(c, "main", "Program:", "src/Hello.java", toml.get("main"));
		port(c, "port", "Board's console:", toml.get("port"));
		port(c, "debug-port", "Debugger's own line:", toml.get("debug-port"));
		repository(tab(tabs, "Repository"), project);
		new Label(c, SWT.NONE);
		Label l = new Label(c, SWT.WRAP);
		l.setText("Leave them empty, and the board is found; or choose a port that is connected, or type one. Only a design with debug=<part> has a line for its debugger.");
		GridDataFactory.fillDefaults().grab(true, false).span(2, 1).hint(300, SWT.DEFAULT).applyTo(l);
		return tabs;
	}

	private static Composite tab(TabFolder tabs, String name) {
		Composite c = new Composite(tabs, SWT.NONE);
		GridLayoutFactory.swtDefaults().numColumns(3).applyTo(c);
		TabItem i = new TabItem(tabs, SWT.NONE);
		i.setText(name);
		i.setControl(c);
		return c;
	}

	/** Where its jop-spinalhdl is, and how old. */
	private static void repository(Composite c, IProject project) {
		Path copy = JopCopy.of(project);
		Label at = new Label(c, SWT.WRAP);
		GridDataFactory.fillDefaults().grab(true, false).span(3, 1).hint(400, SWT.DEFAULT).applyTo(at);
		if (copy == null) {
			at.setText("It uses the one in Window > Preferences > JOP: " + JopCommand.repository(project));
			return;
		}
		at.setText("It has a copy of its own: " + copy);
		Label how = new Label(c, SWT.NONE);
		GridDataFactory.fillDefaults().grab(true, false).align(SWT.FILL, SWT.CENTER).applyTo(how);
		Button look = new Button(c, SWT.PUSH), update = new Button(c, SWT.PUSH);
		look.setText("Look Now");
		update.setText("Update");
		Runnable shows = () -> {
			int behind = JopCopy.behind(copy);
			how.setText("It " + Updates.words(behind) + ".");
			update.setEnabled(behind > 0);
		};
		shows.run();
		look.addListener(SWT.Selection, e -> during(c, "Looking for a newer jop-spinalhdl", m -> JopCopy.fetch(copy, m), shows));
		update.addListener(SWT.Selection, e -> during(c, "Updating", m -> {
			JopCopy.update(copy, m);
			project.build(IncrementalProjectBuilder.FULL_BUILD, m);
		}, shows));
	}

	private static void during(Composite c, String what, ICoreRunnable it, Runnable then) {
		Job j = Job.create(what, it);
		j.setUser(true);
		j.addJobChangeListener(new JobChangeAdapter() {
			@Override
			public void done(IJobChangeEvent e) {
				c.getDisplay().asyncExec(() -> {
					if (!c.isDisposed()) then.run();
				});
			}
		});
		j.schedule();
	}

	private void shows(Label design, Button own) {
		boolean has = !toml.get("design").isEmpty();
		design.setText(has ? "Its design is its own, " + toml.get("design") + "; choosing a preset puts that in its place." : "Its design is a preset:");
		own.setEnabled(!has);
	}

	/** By jop design, from the preset jop.toml names now; the file is the project's to change. */
	private void own(Label design, Button own) {
		IProject project = file().getProject();
		try {
			JopCommand.run(project, null, "design");
			project.refreshLocal(IResource.DEPTH_ONE, null);
			toml = new JopToml(file().readString());
			presets.none();
			shows(design, own);
			IDE.openEditor(PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage(), project.getFile(toml.get("design")));
		} catch (CoreException e) {
			setErrorMessage(e.getStatus().getMessage());
		}
	}

	private void field(Composite c, String key, String label, String hint, String value) {
		new Label(c, SWT.NONE).setText(label);
		Text t = new Text(c, SWT.BORDER);
		t.setMessage(hint);
		t.setText(value);
		GridDataFactory.fillDefaults().grab(true, false).span(2, 1).applyTo(t);
		fields.put(key, t);
	}

	private void port(Composite c, String key, String label, String value) {
		new Label(c, SWT.NONE).setText(label);
		Combo ports = new Combo(c, SWT.DROP_DOWN);
		ports.setItems(SerialPorts.connected().keySet().toArray(String[]::new));
		ports.setText(SerialPorts.shown(value));
		// One plugged in while the page is open.
		ports.addListener(SWT.FocusIn, e -> {
			String[] now = SerialPorts.connected().keySet().toArray(String[]::new);
			if (Arrays.equals(now, ports.getItems())) return;
			String typed = ports.getText();
			ports.setItems(now);
			ports.setText(typed);
		});
		GridDataFactory.fillDefaults().grab(true, false).span(2, 1).hint(300, SWT.DEFAULT).applyTo(ports);
		this.ports.put(key, ports);
	}

	@Override
	public boolean performOk() {
		if (toml == null || fields.isEmpty()) return true;
		String before = toml.toString();
		if (!presets.selected().isEmpty()) {
			toml.set("design", "");
			toml.set("preset", presets.selected());
		}
		toml.set("switches", settings.switches());
		fields.forEach((key, t) -> toml.set(key, t.getText().strip()));
		ports.forEach((key, p) -> toml.set(key, SerialPorts.port(p.getText().strip())));
		if (before.equals(toml.toString())) return true;
		try {
			// Changing it builds the project, if Eclipse builds automatically.
			file().setContents(new ByteArrayInputStream(toml.toString().getBytes(StandardCharsets.UTF_8)), true, true, null);
			return true;
		} catch (CoreException e) {
			setErrorMessage(e.getStatus().getMessage());
			return false;
		}
	}
}
