package com.jopdesign.core.project;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The text of a jop.toml, one key to a line, for a page to show and change. A line it does not
 * know, a comment for one, stays as it is; what is right is for `jop` to say.
 */
public final class JopToml {

	public static final String FILE = "jop.toml";

	private static final Pattern STRING = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

	private final List<String> lines;

	public JopToml(String text) {
		lines = new ArrayList<>(text.lines().toList());
	}

	private int at(String key) {
		for (int i = 0; i < lines.size(); ++i) if (lines.get(i).matches("\\s*" + Pattern.quote(key) + "\\s*=.*")) return i;
		return -1;
	}

	public List<String> list(String key) {
		int i = at(key);
		if (i < 0) return Collections.emptyList();
		List<String> all = new ArrayList<>();
		String line = lines.get(i);
		for (Matcher m = STRING.matcher(line.substring(line.indexOf('=')).replaceFirst("(\"\\s*\\]?)\\s*#.*$", "$1")); m.find();) all.add(m.group(1).replaceAll("\\\\(.)", "$1"));
		return all;
	}

	public String get(String key) {
		List<String> all = list(key);
		return all.isEmpty() ? "" : all.get(0);
	}

	private static String quoted(String s) {
		return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}

	private void put(String key, String value) {
		int i = at(key);
		if (value == null) {
			if (i >= 0) lines.remove(i);
		} else if (i >= 0) lines.set(i, key + " = " + value);
		else lines.add(key + " = " + value);
	}

	/** An empty text takes the key out. */
	public void set(String key, String value) {
		if (!value.equals(get(key))) put(key, value.isBlank() ? null : quoted(value.strip()));
	}

	public void set(String key, List<String> values) {
		if (!values.equals(list(key))) put(key, values.isEmpty() ? null : values.stream().map(JopToml::quoted).collect(Collectors.joining(", ", "[", "]")));
	}

	@Override
	public String toString() {
		return String.join("\n", lines) + "\n";
	}
}
