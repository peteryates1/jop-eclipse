package com.jopdesign.tests.core;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

import com.jopdesign.core.project.JopToml;

public class JopTomlTest {

	private static final String TEXT = "# mine\npreset = \"a\"   # the design\nswitches = [\"cores=2\", \"x\"] # two\n\nmain = \"src/\\\"q\\\".java\"\n";

	@Test
	public void readsWhatIsThere() {
		JopToml t = new JopToml(TEXT);
		assertEquals("a", t.get("preset"));
		assertEquals(List.of("cores=2", "x"), t.list("switches"));
		assertEquals("src/\"q\".java", t.get("main"));
		assertEquals("", t.get("port"));
	}

	@Test
	public void changesOnlyWhatIsAsked() {
		JopToml t = new JopToml(TEXT);
		t.set("preset", "a");
		t.set("switches", List.of("cores=2", "x"));
		assertEquals("the same values leave the text alone, comments and all", TEXT, t.toString());
		t.set("preset", "b");
		t.set("switches", List.of());
		t.set("port", "/dev/x");
		assertEquals("# mine\npreset = \"b\"\n\nmain = \"src/\\\"q\\\".java\"\nport = \"/dev/x\"\n", t.toString());
	}
}
