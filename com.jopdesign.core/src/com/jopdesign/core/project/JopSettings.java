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
	private static final String YES = "yes";

	/** Its switch's name, or bc:float and with:eth for the part of bc= and with= that is about that. */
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

	/** Whether its switch is of parts, <what>:<how>,..., that several settings share. */
	private boolean parts(Setting s) {
		return s.key.contains(":") || all.stream().anyMatch(x -> x.key.startsWith(s.key + ":"));
	}

	private static String shared(Setting s) {
		return s.key.replaceFirst(":.*", "");
	}

	/** Whether this part is this setting's: bc:float has its own, and bc those that no other has. */
	private boolean of(Setting s, String part) {
		String key = shared(s) + ":" + part.replaceFirst(":.*", "");
		return s.key.contains(":") ? s.key.equals(key) : all.stream().noneMatch(x -> x.key.equals(key));
	}

	private List<String> partsOf(Setting s) {
		int i = at(shared(s));
		return i < 0 ? List.of() : Arrays.stream(switches.get(i).replaceFirst("[^=]*=", "").split(",")).filter(p -> !p.isBlank()).toList();
	}

	/** What its switch says, or null. */
	private String said(Setting s) {
		if (parts(s)) {
			String mine = String.join(",", partsOf(s).stream().filter(p -> of(s, p)).toList());
			return mine.isEmpty() ? null : s.key.contains(":") ? mine.replaceFirst(".*:", "") : mine;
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
		String now = v.isEmpty() || v.equals(s.usual) ? null : v;
		if (parts(s)) {
			List<String> parts = new ArrayList<>(partsOf(s).stream().filter(p -> !of(s, p)).toList());
			if (now != null) parts.add(s.key.contains(":") ? s.key.replaceFirst(".*:", "") + ":" + now : now);
			put(shared(s), parts.isEmpty() ? null : shared(s) + "=" + String.join(",", parts));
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
