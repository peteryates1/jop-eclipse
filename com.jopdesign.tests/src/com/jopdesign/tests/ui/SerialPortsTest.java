package com.jopdesign.tests.ui;

import static org.junit.Assert.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.jopdesign.ui.project.SerialPorts;

/** The ports that a project's page offers: what is connected, by a name that stays the same when Linux numbers them anew. */
public class SerialPortsTest {

	private static final String PICO = "usb-Some_Pico_0123-if03", ADAPTER = "usb-Some_Adapter-if00-port0";

	@Rule
	public final TemporaryFolder folder = new TemporaryFolder();
	private Path dev;

	@Before
	public void ports() throws Exception {
		dev = SerialPorts.dev = folder.getRoot().toPath();
		for (String s : List.of("ttyACM10", "ttyACM5", "ttyUSB0", "ttyUSB1", "tty1", "null")) Files.createFile(dev.resolve(s));
		Files.createDirectories(dev.resolve("serial/by-id"));
		Files.createSymbolicLink(dev.resolve("serial/by-id/" + PICO), Path.of("../../ttyACM5"));
		Files.createSymbolicLink(dev.resolve("serial/by-id/" + ADAPTER), Path.of("../../ttyUSB0"));
		Files.createSymbolicLink(dev.resolve("serial/by-id/usb-Gone-if00"), Path.of("../../ttyACM7"));
	}

	@After
	public void back() {
		SerialPorts.dev = Path.of("/dev");
	}

	@Test
	public void whatIsConnectedInTheOrderOfItsNumbers() {
		assertEquals(List.of(dev + "/ttyACM5  Some Pico 0123, if03", dev + "/ttyACM10", dev + "/ttyUSB0  Some Adapter, if00-port0", dev + "/ttyUSB1"),
			List.copyOf(SerialPorts.connected().keySet()));
	}

	@Test
	public void theOneChosenIsKeptByItsAdapter() throws Exception {
		String shown = dev + "/ttyACM5  Some Pico 0123, if03", kept = dev + "/serial/by-id/" + PICO;
		assertEquals(kept, SerialPorts.port(shown));
		assertEquals(shown, SerialPorts.shown(kept));
		// Linux numbers it anew.
		Files.delete(dev.resolve("serial/by-id/" + PICO));
		Files.createSymbolicLink(dev.resolve("serial/by-id/" + PICO), Path.of("../../ttyACM10"));
		assertEquals(dev + "/ttyACM10  Some Pico 0123, if03", SerialPorts.shown(kept));
	}

	@Test
	public void whatIsTypedIsLeftAsItIs() {
		for (String s : List.of("", "/tmp/jop", dev + "/ttyACM5", dev + "/ttyUSB1", dev + "/serial/by-id/usb-Unplugged-if00")) {
			assertEquals(s, SerialPorts.port(s));
			assertEquals(s, SerialPorts.shown(s));
		}
	}

	@Test
	public void nothingIsConnected() {
		SerialPorts.dev = dev.resolve("none");
		assertEquals(List.of(), List.copyOf(SerialPorts.connected().keySet()));
	}
}
