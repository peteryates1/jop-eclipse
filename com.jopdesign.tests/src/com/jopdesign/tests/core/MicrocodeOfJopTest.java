package com.jopdesign.tests.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Before;
import org.junit.Test;

import com.jopdesign.core.sim.microcode.MicrocodeInstructions;
import com.jopdesign.core.sim.microcode.MicrocodeParser;

/** The plugin's idea of the microcode against the assembler and the source of the jop-spinalhdl that $JOP_REPOSITORY is. */
public class MicrocodeOfJopTest {

	private Path jop;

	@Before
	public void repository() {
		assertNotNull("JOP_REPOSITORY names a jop-spinalhdl", System.getenv("JOP_REPOSITORY"));
		jop = Path.of(System.getenv("JOP_REPOSITORY"));
	}

	@Test
	public void itsInstructionsAreTheAssemblers() throws Exception {
		Map<String, String> theirs = new TreeMap<>(), ours = new TreeMap<>();
		Matcher m = Pattern.compile("(?m)^\\s*new Instruction\\(\"(\\w+)\",\\s*0x(\\w+)(?:\\s*\\+\\s*(?:0x)?(\\w))?,\\s*(\\d),\\s*JmpType\\.\\w+,\\s*StackType\\.(\\w+)\\)")
			.matcher(Files.readString(jop.resolve("java/tools/src/com/jopdesign/tools/Instruction.java")));
		while (m.find()) {
			int code = Integer.parseInt(m.group(2), 16) + (m.group(3) == null ? 0 : Integer.parseInt(m.group(3), 16)), operand = Integer.parseInt(m.group(4));
			String bits = String.format("%10s", Integer.toBinaryString(code)).replace(' ', '0');
			theirs.put(m.group(1), bits.substring(0, 10 - operand) + "n".repeat(operand) + " " + m.group(5));
		}
		assertTrue("Instruction.java is written otherwise now: " + theirs, theirs.size() > 60);
		MicrocodeInstructions.getAll().forEach((name, i) -> ours.put(name, i.opcode() + " " + i.stackEffect()));
		assertEquals(theirs.toString().replace(", ", "\n"), ours.toString().replace(", ", "\n"));
	}

	@Test
	public void itsParserReadsJopsMicrocode() throws Exception {
		Path said = Files.createTempFile("jvm", ".txt");
		try {
			Process gcc = new ProcessBuilder("gcc", "-E", "-P", "-nostdinc", "-x", "c", "-DSERIAL", jop.resolve("asm/src/jvm.asm").toString())
				.redirectOutput(said.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
			assertEquals("gcc", 0, gcc.waitFor());
			var program = new MicrocodeParser().parse(Files.readString(said, StandardCharsets.ISO_8859_1));
			assertTrue("" + program.statements().size(), program.statements().size() > 1000);
		} finally {
			Files.delete(said);
		}
	}

	@Test
	public void aConstantCanHaveAComment() throws Exception {
		assertEquals(Integer.valueOf(170), new MicrocodeParser().parse("rdy_byte	=	170		// 0xAA\n").constants().get("rdy_byte"));
	}
}
