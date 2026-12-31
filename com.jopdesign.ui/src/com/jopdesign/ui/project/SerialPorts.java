package com.jopdesign.ui.project;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * The serial ports that are connected, to choose from. Linux numbers them anew after a restart
 * or another plug, so the one chosen is kept by its adapter's name, /dev/serial/by-id/...,
 * and shown with the number that it has now. What is typed is kept as it is.
 */
public final class SerialPorts {

	/** Another folder is for the tests: where those run there may be none. */
	public static Path dev = Path.of("/dev");

	private SerialPorts() { }

	/** As shown, and as kept. */
	public static Map<String, String> connected() {
		Map<Path, String> all = new TreeMap<>(Comparator.<Path, String>comparing(p -> p.toString().replaceFirst("\\d+$", "")).thenComparingInt(p -> p.toString().length()).thenComparing(Path::toString));
		try (DirectoryStream<Path> d = Files.newDirectoryStream(dev, "tty{ACM,USB}*")) {
			d.forEach(p -> all.put(p, p.toString()));
		} catch (IOException none) {
			return Map.of();
		}
		Map<Path, String> names = new TreeMap<>();
		try (DirectoryStream<Path> d = Files.newDirectoryStream(dev.resolve("serial/by-id"))) {
			for (Path p : d) {
				Path at = p.getParent().resolve(Files.readSymbolicLink(p)).normalize();
				if (all.replace(at, p.toString()) != null) names.put(at, name(p));
			}
		} catch (IOException none) {
			// Not one with a name.
		}
		Map<String, String> shown = new LinkedHashMap<>();
		all.forEach((at, kept) -> shown.put(names.containsKey(at) ? at + "  " + names.get(at) : at.toString(), kept));
		return shown;
	}

	/** usb-Some_Adapter_0123-if00-port0: Some Adapter 0123, if00-port0. */
	private static String name(Path byId) {
		return byId.getFileName().toString().replaceFirst("^usb-", "").replaceFirst("-(if\\d+.*)$", ", $1").replace('_', ' ');
	}

	/** For the one kept in jop.toml. */
	public static String shown(String port) {
		for (Map.Entry<String, String> e : connected().entrySet()) if (e.getValue().equals(port)) return port.startsWith(dev + "/serial/") ? e.getKey() : port;
		return port;
	}

	/** For the one in the field, chosen or typed. */
	public static String port(String shown) {
		return connected().getOrDefault(shown, shown);
	}
}
