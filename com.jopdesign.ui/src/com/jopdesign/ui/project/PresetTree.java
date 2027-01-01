package com.jopdesign.ui.project;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeColumn;
import org.eclipse.swt.widgets.TreeItem;

import com.jopdesign.core.project.JopCommand;

/** The repository's presets, under the boards they are for. */
final class PresetTree {

	private final Tree tree;

	PresetTree(Composite parent, Runnable changed) {
		tree = new Tree(parent, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
		tree.setHeaderVisible(true);
		String[] titles = { "Preset", "Design", "Last ran on its board", "What it is" };
		int[] widths = { 230, 170, 170, 420 };
		for (int i = 0; i < titles.length; ++i) {
			TreeColumn c = new TreeColumn(tree, SWT.NONE);
			c.setText(titles[i]);
			c.setWidth(widths[i]);
		}
		GridDataFactory.fillDefaults().grab(true, true).span(3, 1).hint(820, 260).applyTo(tree);
		tree.addListener(SWT.Selection, e -> changed.run());
	}

	/** Shows this repository's, and selects this preset. Null, or why not. */
	String show(Path repository, String preset) {
		tree.removeAll();
		Map<String, List<String>> boards = new LinkedHashMap<>();
		try {
			List<String> of = new ArrayList<>();
			for (String line : JopCommand.presets(repository)) {
				if (line.startsWith("  ")) of.add(line.strip()); else boards.put(line, of = new ArrayList<>());
			}
		} catch (CoreException e) {
			return e.getStatus().getMessage();
		}
		boards.forEach((board, presets) -> {
			TreeItem b = new TreeItem(tree, SWT.NONE);
			b.setText(board);
			for (String p : presets) {
				TreeItem i = new TreeItem(b, SWT.NONE);
				String[] about = p.split("\\s*\t\\s*");
				i.setText(about);
				if (about[0].equals(preset)) tree.setSelection(i);
			}
		});
		return null;
	}

	void none() {
		tree.deselectAll();
	}

	/** Empty if none is selected, or a board. */
	String selected() {
		TreeItem[] s = tree.getSelection();
		return s.length == 0 || s[0].getParentItem() == null ? "" : s[0].getText();
	}
}
