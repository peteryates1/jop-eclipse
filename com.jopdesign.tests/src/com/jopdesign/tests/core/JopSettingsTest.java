package com.jopdesign.tests.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.jopdesign.core.project.JopSettings;

public class JopSettingsTest {

	private static final List<String> TSV = List.of("# written by jop",
		"cores\tCores\t1\t1\tyes\t1 2 4\tHow many\t",
		"bc:float\tfloat\tjava\tjava\tno\tjava hw\tHow\t",
		"bc\tSingle ones\tno\tno\tyes\tfmul:hw\tNamed\t",
		"perf\tCounters\tno\tno\tno\tyes\tFor measurements\t",
		"with:eth\tEthernet\tfull\tfull\tno\tno full mii\tThe network\t",
		"with:sd\tSD card\tno\tno\tno\tfull\tA card\t",
		"mig\tDDR3 speed\tno\tno\tno\t\tThe memory's\thas no MIG");

	private static JopSettings of(String... switches) {
		return new JopSettings(TSV, List.of(switches));
	}

	private static JopSettings.Setting one(JopSettings s, String key) {
		return s.all().stream().filter(x -> x.key().equals(key)).findFirst().get();
	}

	@Test
	public void itShowsWhatTheSwitchesSayAndElseTheDesigns() {
		JopSettings s = of("cores=2", "perf", "bc=float:hw,fmul:java,idiv:hw");
		assertEquals("2", s.value(one(s, "cores")));
		assertEquals("yes", s.value(one(s, "perf")));
		assertEquals("hw", s.value(one(s, "bc:float")));
		assertEquals("fmul:java,idiv:hw", s.value(one(s, "bc")));
		assertTrue(s.changed(one(s, "cores")));
		assertEquals("no", s.value(one(s, "mig")));
		assertFalse(s.changed(one(s, "mig")));
	}

	@Test
	public void whatIsNotTouchedStaysAsItWasWritten() {
		String[] odd = { "CORES=2", "later=7", "bc=float:hw,fmul:java" };
		assertEquals(List.of(odd), of(odd).switches());
	}

	@Test
	public void oneIsSetAndGoesBackAlone() {
		JopSettings s = of("perf", "bc=float:hw,fmul:java");
		s.set(one(s, "cores"), "4");
		s.set(one(s, "bc:float"), "java");
		assertEquals(List.of("perf", "bc=fmul:java", "cores=4"), s.switches());
		s.set(one(s, "bc:float"), "hw");
		s.back(one(s, "bc"));
		s.back(one(s, "perf"));
		assertEquals(List.of("bc=float:hw", "cores=4"), s.switches());
		s.back(one(s, "bc:float"));
		s.back(one(s, "cores"));
		assertEquals(List.of(), s.switches());
	}

	@Test
	public void aDeviceIsTakenOutAndPutIn() {
		JopSettings s = of("with=other:x");
		assertEquals("full", s.value(one(s, "with:eth")));
		s.set(one(s, "with:eth"), "no");
		s.set(one(s, "with:sd"), "full");
		assertEquals("one the table has not stays", List.of("with=other:x,eth:no,sd:full"), s.switches());
		assertEquals("no", s.value(one(s, "with:eth")));
		assertTrue(s.changed(one(s, "with:eth")));
		s.set(one(s, "with:sd"), "no");
		s.back(one(s, "with:eth"));
		assertEquals(List.of("with=other:x"), s.switches());
	}

	@Test
	public void theUsualValueNeedsNoSwitch() {
		JopSettings s = of("cores=4");
		s.set(one(s, "cores"), "1");
		assertEquals(List.of(), s.switches());
		s.set(one(s, "perf"), "yes");
		s.set(one(s, "perf"), "no");
		assertEquals(List.of(), s.switches());
	}
}
