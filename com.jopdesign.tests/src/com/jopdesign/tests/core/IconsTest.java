package com.jopdesign.tests.core;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.graphics.ImageData;
import org.junit.Test;
import org.osgi.framework.Bundle;

/** Every icon a plugin.xml names is in its bundle, also in twice the size: a missing one is a blank, and no message. */
public class IconsTest {

	@Test
	public void theyAreThere() throws Exception {
		int seen = 0;
		for (String name : new String[] { "com.jopdesign.ui", "com.jopdesign.microcode" }) {
			Bundle b = Platform.getBundle(name);
			String xml;
			try (var in = b.getEntry("plugin.xml").openStream()) {
				xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
			for (Matcher m = Pattern.compile("icon=\"([^\"]*)\"").matcher(xml); m.find(); ++seen) {
				String icon = m.group(1);
				int[] wide = new int[2];
				for (int k = 1; k <= 2; ++k) {
					var at = b.getEntry(k == 1 ? icon : icon.replace(".png", "@2x.png"));
					assertNotNull(name + " has no " + icon + " in size " + k, at);
					try (var in = at.openStream()) {
						wide[k - 1] = new ImageData(in).width;
					}
				}
				assertTrue(icon + " is " + wide[0] + " and " + wide[1] + " wide", wide[1] == 2 * wide[0] && (wide[0] == 16 || icon.contains("nature")));
			}
		}
		assertTrue("only " + seen, seen >= 12);
	}
}
