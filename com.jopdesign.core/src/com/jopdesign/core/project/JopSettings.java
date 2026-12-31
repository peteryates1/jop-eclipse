package com.jopdesign.core.project;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The switches of jop.toml as settings: which there are, what each would be without its switch
 * and what it can be, jop has written in the platform's settings.tsv; here is what is chosen.
 * A switch nobody touches stays as it was written.
 */
public final class JopSettings {

	public static final String FILE = "settings.tsv";
	private static final String YES = "yes", NO = "no", BYTECODES = "bc";

	/** Its switch's name, or bc:float for the part of bc= that is about float. */
	public record Setting(String key, String label, String usual, boolean free, List<String> choices, String help, String why) { }

	private final List<Setting> all = new ArrayList<>();
	private final List<String> switches;

	public JopSettings(List<String> tsv, List<String> switches) {
		for (String line : tsv) {
			String[] f = line.split("\t", -1);
			if (!line.startsWith("#") && f.length == 8) all.add(new Setting(f[0], f[1], f[2], f[4].equals(YES), f[5].isEmpty() ? List.of() : List.of(f[5].split(" ")), f[6], f[7]));
		}
		this.switches = new ArrayList<>(switches);
	}

	public List<Setting> all() {
		return all;
	}

	public List<String> switches() {
		return switches;
	}

	private static String name(String s) {
		return s.replaceFirst("=.*", "");
	}

	private int at(String name) {
		for (int i = 0; i < switches.size(); ++i) if (name(switches.get(i)).equalsIgnoreCase(name)) return i;
		return -1;
	}

	private static boolean bytecodes(Setting s) {
		return s.key.equals(BYTECODES) || s.key.startsWith(BYTECODES + ":");
	}

	/** Whether this part of bc= is this setting's: a kind has one of its own, and the others share one. */
	private boolean of(Setting s, String pair) {
		String kind = BYTECODES + ":" + pair.replaceFirst(":.*", "");
		return s.key.equals(BYTECODES) ? all.stream().noneMatch(x -> x.key.equals(kind)) : s.key.equals(kind);
	}

	private List<String> pairs() {
		int i = at(BYTECODES);
		return i < 0 ? List.of() : Arrays.stream(switches.get(i).substring(BYTECODES.length() + 1).split(",")).filter(p -> !p.isBlank()).toList();
	}

	/** What its switch says, or null. */
	private String said(Setting s) {
		if (bytecodes(s)) {
			String mine = String.join(",", pairs().stream().filter(p -> of(s, p)).toList());
			return mine.isEmpty() ? null : s.key.equals(BYTECODES) ? mine : mine.replaceFirst(".*:", "");
		}
		int i = at(s.key);
		return i < 0 ? null : switches.get(i).contains("=") ? switches.get(i).replaceFirst("[^=]*=", "") : YES;
	}

	public boolean changed(Setting s) {
		return said(s) != null;
	}

	public String value(Setting s) {
		return changed(s) ? said(s) : s.usual;
	}

	/** The usual value is what there is without a switch. */
	public void set(Setting s, String value) {
		String v = value.strip();
		String now = v.isEmpty() || v.equals(s.usual) || v.equals(NO) ? null : v;
		if (bytecodes(s)) {
			List<String> pairs = new ArrayList<>(pairs().stream().filter(p -> !of(s, p)).toList());
			if (now != null) pairs.add(s.key.equals(BYTECODES) ? now : s.key.substring(BYTECODES.length() + 1) + ":" + now);
			put(BYTECODES, pairs.isEmpty() ? null : BYTECODES + "=" + String.join(",", pairs));
		} else put(s.key, now == null ? null : now.equals(YES) ? s.key : s.key + "=" + now);
	}

	/** Back to what the design has by itself. */
	public void back(Setting s) {
		set(s, "");
	}

	private void put(String name, String as) {
		int i = at(name);
		if (as == null) {
			if (i >= 0) switches.remove(i);
		} else if (i >= 0) switches.set(i, as);
		else switches.add(as);
	}
}
