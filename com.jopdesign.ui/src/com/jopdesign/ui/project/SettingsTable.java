package com.jopdesign.ui.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import com.jopdesign.core.project.JopSettings;
import com.jopdesign.core.project.JopSettings.Setting;

/** The design's switches: a line for each, those that are changed in bold, and below it what the chosen one can be. */
final class SettingsTable {

	private static final String[] COLUMNS = { "Setting", "Value", "The design's" };
	private static final int[] WIDTHS = { 210, 130, 130 };

	private final Table table;
	private final Label help;
	private final Combo value;
	private final Button back;
	private JopSettings settings;
	private boolean showing;

	/** The settings of the platform that was made last, or null if there is none. */
	SettingsTable(Composite parent, Path platform, List<String> switches) {
		Composite c = new Composite(parent, SWT.NONE);
		GridLayoutFactory.swtDefaults().numColumns(3).applyTo(c);
		GridDataFactory.fillDefaults().grab(true, true).applyTo(c);
		List<String> tsv = List.of();
		if (platform != null) try {
			tsv = Files.readAllLines(platform.resolve(JopSettings.FILE));
		} catch (IOException e) {
			// As if none had been made.
		}
		settings = new JopSettings(tsv, switches);
		table = new Table(c, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
		table.setHeaderVisible(true);
		table.setLinesVisible(true);
		GridDataFactory.fillDefaults().grab(true, true).span(3, 1).hint(480, 260).applyTo(table);
		for (int i = 0; i < COLUMNS.length; ++i) {
			TableColumn column = new TableColumn(table, SWT.NONE);
			column.setText(COLUMNS[i]);
			column.setWidth(WIDTHS[i]);
		}
		for (Setting s : settings.all()) {
			TableItem i = new TableItem(table, SWT.NONE);
			i.setData(s);
			line(i);
		}
		new Label(c, SWT.NONE).setText("Value:");
		value = new Combo(c, SWT.DROP_DOWN);
		GridDataFactory.fillDefaults().grab(true, false).applyTo(value);
		back = new Button(c, SWT.PUSH);
		back.setText("Default");
		help = new Label(c, SWT.WRAP);
		GridDataFactory.fillDefaults().grab(true, false).span(3, 1).hint(480, 60).applyTo(help);
		table.addListener(SWT.Selection, e -> show());
		value.addListener(SWT.Modify, e -> {
			if (showing || selected() == null) return;
			settings.set(selected(), value.getText());
			line(table.getSelection()[0]);
			back.setEnabled(settings.changed(selected()));
		});
		back.addListener(SWT.Selection, e -> {
			settings.back(selected());
			line(table.getSelection()[0]);
			show();
		});
		show();
	}

	List<String> switches() {
		return settings.switches();
	}

	private Setting selected() {
		return table.getSelectionCount() == 0 ? null : (Setting) table.getSelection()[0].getData();
	}

	private void line(TableItem i) {
		Setting s = (Setting) i.getData();
		i.setText(new String[] { s.label(), settings.value(s), s.usual() });
		i.setFont(settings.changed(s) ? JFaceResources.getFontRegistry().getBold(JFaceResources.DEFAULT_FONT) : null);
		i.setForeground(s.why().isEmpty() || settings.changed(s) ? null : table.getDisplay().getSystemColor(SWT.COLOR_WIDGET_DISABLED_FOREGROUND));
	}

	private void show() {
		showing = true;
		Setting s = selected();
		List<String> can = new ArrayList<>();
		if (s != null) {
			// The way back is one of them, whatever it is called.
			if (s.why().isEmpty() && !s.choices().contains(s.usual())) can.add(s.usual());
			can.addAll(s.choices());
		}
		value.setItems(can.toArray(String[]::new));
		value.setText(s == null ? "" : settings.value(s));
		value.setEnabled(s != null && s.why().isEmpty());
		back.setEnabled(s != null && settings.changed(s));
		help.setText(s != null ? s.help() + "." + (s.why().isEmpty() ? "" : "\nNot in this design: " + s.why() + ".")
			: settings.all().isEmpty() ? "What can be set is known once the design has been made: Project > Build Project." : "Choose a line to change it.");
		showing = false;
	}
}
