package com.jopdesign.tests.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.DebugEvent;
import org.eclipse.debug.core.DebugException;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.IDebugEventSetListener;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.debug.core.model.IStackFrame;
import org.eclipse.debug.core.model.IThread;
import org.eclipse.debug.core.model.IVariable;
import org.eclipse.debug.ui.DebugUITools;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.debug.core.IJavaStackFrame;
import org.eclipse.jdt.debug.core.IJavaThread;
import org.eclipse.jdt.debug.core.JDIDebugModel;
import org.eclipse.swtbot.eclipse.finder.SWTWorkbenchBot;
import org.eclipse.swtbot.swt.finder.junit.SWTBotJunit4ClassRunner;
import org.eclipse.swtbot.swt.finder.utils.SWTBotPreferences;
import org.eclipse.swtbot.swt.finder.widgets.SWTBotShell;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.console.TextConsole;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import com.jopdesign.core.project.JopCommand;
import com.jopdesign.core.project.JopLibrary;
import com.jopdesign.core.project.JopNature;
import com.jopdesign.core.project.JopToml;
import com.jopdesign.microcode.debug.MicrocodeDebugTarget;
import com.jopdesign.microcode.design.DesignTarget;
import com.jopdesign.ui.launch.JopLaunch;
import com.jopdesign.ui.project.SerialPorts;
import com.jopdesign.ui.launch.JopLaunchShortcut;
import com.jopdesign.ui.launch.JopMicrocodeLaunch;

/**
 * What somebody does with a JOP project, in Eclipse's own windows, one after the other: makes
 * one by the wizard, runs it, debugs it, and changes its design. $JOP_REPOSITORY is a
 * jop-spinalhdl, whose jop really makes the designs.
 */
@RunWith(SWTBotJunit4ClassRunner.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class JopProjectTest {

	private static final String NAME = "hello", SAYS = "Hello from JOP, 1 to 100 is 5050", PRESET = "ep4cgx150Serial";
	private static final SWTWorkbenchBot bot = new SWTWorkbenchBot();

	@BeforeClass
	public static void begin() {
		assertNotNull("JOP_REPOSITORY names a jop-spinalhdl", System.getenv("JOP_REPOSITORY"));
		SWTBotPreferences.TIMEOUT = 15000;
		bot.views().stream().filter(v -> v.getTitle().equals("Welcome")).forEach(v -> v.close());
	}

	private static IProject project() {
		return ResourcesPlugin.getWorkspace().getRoot().getProject(NAME);
	}

	private static void until(String what, int seconds, BooleanSupplier is) throws InterruptedException {
		for (long end = System.nanoTime() + seconds * 1_000_000_000L; !is.getAsBoolean(); Thread.sleep(100)) {
			assertTrue("in " + seconds + " s not: " + what, System.nanoTime() < end);
		}
	}

	/**
	 * Eclipse shows the line a program has stopped at, some time after it has stopped, and puts the cursor there.
	 * Whoever has moved the cursor before that finds it moved back: on a busy computer a breakpoint came
	 * to the line of the stop, and was taken for a lost one.
	 */
	private void shown(String file, int line) throws InterruptedException {
		until(file + ":" + line + " is shown", 30, () -> {
			var e = bot.activeEditor();
			return e.getTitle().equals(file) && e.toTextEditor().cursorPosition().line == line - 1;
		});
	}

	private static String problems() {
		try {
			return Arrays.stream(project().findMarkers(IMarker.PROBLEM, true, IResource.DEPTH_INFINITE)).filter(m -> m.getAttribute(IMarker.SEVERITY, 0) == IMarker.SEVERITY_ERROR)
				.map(m -> m.getResource().getName() + ":" + m.getAttribute(IMarker.LINE_NUMBER, 0) + ": " + m.getAttribute(IMarker.MESSAGE, "")).collect(Collectors.joining("\n"));
		} catch (CoreException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void build() throws CoreException {
		project().build(IncrementalProjectBuilder.INCREMENTAL_BUILD, null);
	}

	/** What Eclipse's console shows of it. */
	private static String output(ILaunch launch) {
		return launch.getProcesses().length > 0 && DebugUITools.getConsole(launch.getProcesses()[0]) instanceof TextConsole c ? c.getDocument().get() : "";
	}

	/** In the console of any launch; and if it is in none, what there is instead. */
	private static void says(String what, String said) throws InterruptedException {
		var launches = DebugPlugin.getDefault().getLaunchManager();
		try {
			until(what, 60, () -> Arrays.stream(launches.getLaunches()).anyMatch(l -> output(l).contains(said)));
		} catch (AssertionError e) {
			throw new AssertionError(e.getMessage() + "; open are " + Arrays.stream(bot.shells()).map(SWTBotShell::getText).toList() + ", and the launches are "
				+ Arrays.stream(launches.getLaunches()).map(l -> (l.isTerminated() ? "ended, " : "running, ") + Arrays.stream(l.getProcesses()).map(p -> p.getLabel() + " (" + DebugUITools.getConsole(p) + ")").toList() + ": " + output(l).strip()).toList(), e);
		}
	}

	private static ILaunch launch(String on, String mode, String terminal) throws CoreException {
		ILaunchConfigurationWorkingCopy c = JopLaunchShortcut.configuration(project(), "", on).getWorkingCopy();
		c.setAttribute(JopLaunch.TERMINAL, terminal);
		return c.launch(mode, null, true);
	}

	static void newOther() {
		// Without a window manager none is active once a dialog has closed.
		PlatformUI.getWorkbench().getDisplay().syncExec(() -> PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell().forceActive());
		bot.menu("File").menu("New").menu("Other...").click();
	}

	@Test
	public void a_theWizardMakesAProject() throws Exception {
		newOther();
		SWTBotShell shell = bot.shell("New");
		shell.activate();
		bot.tree().expandNode("JOP").select("JOP Project");
		bot.button("Next >").click();
		bot.textWithLabel("Project name:").setText(NAME);
		assertTrue("not without a design", !bot.button("Finish").isEnabled());
		bot.tree().expandNode("qmtech-ep4cgx150-db-v4").select(PRESET);
		var row = bot.tree().getTreeItem("qmtech-ep4cgx150-db-v4").getNode(PRESET);
		assertTrue("its design: " + row.cell(1), row.cell(1).matches("sdr, \\d+ MHz, 1 core"));
		assertTrue("what ran on its board: " + row.cell(2), row.cell(2).matches("\\w+, 20\\d\\d-\\d\\d-\\d\\d"));
		assertTrue("what it is", !row.cell(3).isBlank());
		bot.button("Finish").click();
		until("the wizard's project", 300, () -> project().exists() && JopNature.has(project()));
		build();
		assertEquals("", problems());
		assertEquals(PRESET, new JopToml(JopNature.toml(project()).readString()).get("preset"));
		assertNotNull("its design is made", JopNature.platform(project()));
		assertTrue("its String is JOP's", JavaCore.create(project()).findType("java.lang.String").getPath().toString().endsWith("jop-runtime.jar"));
	}

	@Test
	public void b_theEditorKnowsWhatJopHasNot() throws Exception {
		IFile f = project().getFile("src/Bad.java");
		f.create(new ByteArrayInputStream("class Bad { java.util.concurrent.ForkJoinPool p; }".getBytes(StandardCharsets.UTF_8)), true, null);
		try {
			build();
			assertTrue(problems(), problems().startsWith("Bad.java:1: java.util.concurrent cannot be resolved"));
		} finally {
			f.delete(true, null);
		}
		build();
		assertEquals("", problems());
	}

	/** This design has a light for a program, and no network. */
	@Test
	public void ba_theEditorKnowsTheDesignsDevices() throws Exception {
		IFile f = project().getFile("src/Devices.java");
		f.create(new ByteArrayInputStream("class Devices {\n\tcom.jopdesign.hw.Led light;\n\tcom.jopdesign.hw.EthMac network;\n}\n".getBytes(StandardCharsets.UTF_8)), true, null);
		try {
			build();
			assertEquals("Devices.java:3: com.jopdesign.hw.EthMac cannot be resolved to a type", problems());
		} finally {
			f.delete(true, null);
		}
		build();
		assertEquals("", problems());
	}

	/** As Eclipse has it when it starts with a workspace again: what the library was is known, and it is asked for anew. */
	@SuppressWarnings("unchecked")
	@Test
	public void bb_theLibraryIsThereAfterARestart() throws Exception {
		var of = JavaCore.create(project());
		var before = JavaCore.getClasspathContainer(JopLibrary.PATH, of);
		assertTrue(before.getClasspathEntries().length > 0);
		Class<?> manager = org.eclipse.core.runtime.Platform.getBundle(JavaCore.PLUGIN_ID).loadClass("org.eclipse.jdt.internal.core.JavaModelManager");
		Object m = manager.getMethod("getJavaModelManager").invoke(null);
		var now = (java.util.Map<Object, Object>) manager.getField("containers").get(m);
		var last = (java.util.Map<Object, Object>) manager.getField("previousSessionContainers").get(m);
		last.put(of, new java.util.HashMap<>(java.util.Map.of(JopLibrary.PATH, before)));
		now.remove(of);
		var after = JavaCore.getClasspathContainer(JopLibrary.PATH, of);
		assertNotNull("it is gone", after);
		assertEquals(before.getClasspathEntries().length, after.getClasspathEntries().length);
		assertEquals("JOP library", after.getDescription());
	}

	@Test
	public void c_runsInTheSimulator() throws Exception {
		ILaunch l = launch(JopLaunch.SIMULATOR, ILaunchManager.RUN_MODE, "");
		until("the program's end", 120, l::isTerminated);
		until("its output in the console", 10, () -> output(l).contains(SAYS));
	}

	@Test
	public void d_runsOnTheDesignWithATerminal() throws Exception {
		java.nio.file.Path port = java.nio.file.Files.createTempDirectory("jop").resolve("port");
		ILaunch l = launch(JopLaunch.DESIGN, ILaunchManager.RUN_MODE, port.toString());
		until("a serial port", 120, () -> java.nio.file.Files.exists(port));
		// As a terminal does, from before the program begins to after its end.
		StringBuilder heard = new StringBuilder();
		try (var in = new java.io.FileInputStream(port.toFile())) {
			byte[] some = new byte[1024];
			for (int n; (n = in.read(some)) > 0;) heard.append(new String(some, 0, n, StandardCharsets.US_ASCII));
		} catch (java.io.IOException gone) {
			heard.append(" [").append(gone.getMessage()).append("]");
		}
		assertTrue("the terminal shows " + heard, heard.indexOf(SAYS) >= 0 && heard.indexOf("JVM exit!") >= 0);
		until("the program's end", 60, l::isTerminated);
	}

	private static void debugs(String on) throws Exception {
		LinkedBlockingQueue<IJavaThread> stopped = new LinkedBlockingQueue<>();
		IDebugEventSetListener listener = all -> {
			for (DebugEvent e : all) if (e.getKind() == DebugEvent.SUSPEND && e.getSource() instanceof IJavaThread t) stopped.add(t);
		};
		DebugPlugin.getDefault().addDebugEventListener(listener);
		var at = JDIDebugModel.createLineBreakpoint(project().getFile("src/Hello.java"), "Hello", 8, -1, -1, 0, true, null);
		try {
			ILaunch l = launch(on, ILaunchManager.DEBUG_MODE, "");
			IJavaThread t = stopped.poll(120, TimeUnit.SECONDS);
			assertNotNull("it comes to the breakpoint; it says " + output(l), t);
			IJavaStackFrame f = (IJavaStackFrame) t.getTopStackFrame();
			assertEquals(8, f.getLineNumber());
			assertEquals("5050", f.findVariable("sum").getValue().getValueString());
			assertTrue("its source is found", l.getSourceLocator().getSourceElement(f) instanceof IFile);
			f.findVariable("sum").setValue("1");
			t.resume();
			until("the program's end", 60, l::isTerminated);
			until("the changed value in the console", 10, () -> output(l).matches("(?s).*1 to 100 is 1\\s.*"));
		} finally {
			at.delete();
			DebugPlugin.getDefault().removeDebugEventListener(listener);
		}
	}

	@Test
	public void e_debugsInTheSimulator() throws Exception {
		debugs(JopLaunch.SIMULATOR);
	}

	@Test
	public void f_debugsOnTheDesign() throws Exception {
		debugs(JopLaunch.DESIGN);
	}

	/** What Run As has for this one: the texts of its entries. */
	private static java.util.List<String> runAs(org.eclipse.swtbot.swt.finder.widgets.SWTBotTreeItem item) {
		return item.select().contextMenu("Run As").menuItems();
	}

	/** Wherever Run As has Java's own entry, it has JOP's: for the project, the file, the class and its main. */
	@Test
	public void da_whereverJavaRunsJopDoes() throws Exception {
		bot.perspectiveById("com.jopdesign.ui.jopPerspective").activate();
		bot.viewById("org.eclipse.jdt.ui.PackageExplorer").show();
		var tree = bot.viewById("org.eclipse.jdt.ui.PackageExplorer").bot().tree();
		var project = tree.getTreeItem(NAME);
		var file = project.expand().expandNode("src", "(default package)").getNode("Hello.java");
		var type = file.expand().getNode("Hello");
		var main = type.expand().getNode("main(String[]) : void");
		int offered = 0;
		for (var item : new org.eclipse.swtbot.swt.finder.widgets.SWTBotTreeItem[] { project, file, type, main }) {
			var has = runAs(item);
			if (has.stream().noneMatch(e -> e.endsWith("Java Application"))) continue;
			++offered;
			for (String on : new String[] { "in the Simulator", "in Hardware Simulation", "on the Board" }) {
				assertTrue(item.getText() + " has only " + has, has.stream().anyMatch(e -> e.endsWith("JOP Program " + on)));
			}
		}
		assertTrue("Java's own is offered nowhere: this asserts nothing", offered >= 3);
		// And from main it is this program that runs.
		// A new one: those that are over can go when it comes.
		var before = java.util.Set.of(DebugPlugin.getDefault().getLaunchManager().getLaunches());
		java.util.function.Supplier<java.util.Optional<ILaunch>> fresh = () -> Arrays.stream(DebugPlugin.getDefault().getLaunchManager().getLaunches()).filter(x -> !before.contains(x)).findFirst();
		String entry = runAs(main).stream().filter(e -> e.endsWith("JOP Program in the Simulator")).findFirst().get();
		main.select().contextMenu("Run As").menu(entry).click();
		until("it is launched", 30, () -> fresh.get().isPresent());
		ILaunch l = fresh.get().get();
		until("the program's end", 60, l::isTerminated);
		until("its output in the console", 10, () -> output(l).contains(SAYS));
		assertEquals("src/Hello.java", l.getLaunchConfiguration().getAttribute(JopLaunch.MAIN, ""));
	}

	/** The project's JUnit tests, run on JOP from Run As, and in Eclipse's JUnit view. */
	@Test
	public void db_unitTests() throws Exception {
		unitTests("in the Simulator", 90);
		unitTests("in Hardware Simulation", 120);
	}

	/** One that is right and one that is wrong are told apart; their names are of this place, as the view may still show the last ones. */
	private void unitTests(String on, int seconds) throws Exception {
		String right = "right" + on.replace(" ", ""), wrong = "wrong" + on.replace(" ", "");
		write(project().getFile("test/SumTest.java"), """
			import static org.junit.jupiter.api.Assertions.*;

			import org.junit.jupiter.api.Test;

			class SumTest {
				@Test void %s() { assertEquals(3, 1 + 2); }
				@Test void %s() { assertEquals(4, 1 + 2); }
			}
			""".formatted(right, wrong));
		build();
		assertEquals("the editor knows JUnit", "", problems());
		bot.perspectiveById("com.jopdesign.ui.jopPerspective").activate();
		bot.viewById("org.eclipse.jdt.ui.PackageExplorer").show();
		var project = bot.viewById("org.eclipse.jdt.ui.PackageExplorer").bot().tree().getTreeItem(NAME).expand();
		var program = project.expandNode("src", "(default package)").getNode("Hello.java");
		assertTrue("a program is no test", runAs(program).stream().noneMatch(e -> e.contains("JOP Unit Tests")));
		var file = project.expandNode("test", "(default package)").getNode("SumTest.java");
		var has = runAs(file);
		for (String one : new String[] { "in the Simulator", "in Hardware Simulation", "on the Board" }) assertTrue("" + has, has.stream().anyMatch(e -> e.endsWith("JOP Unit Tests " + one)));
		file.select().contextMenu("Run As").menu(has.stream().filter(e -> e.endsWith("JOP Unit Tests " + on)).findFirst().get()).click();
		// A design that is not built is asked about, and built.
		BooleanSupplier asked = () -> Arrays.stream(bot.shells()).anyMatch(s -> s.getText().equals("JOP FPGA Design"));
		// The view by its identity: its title has the results in it.
		BooleanSupplier there = () -> bot.views().stream().anyMatch(v -> v.getViewReference().getId().equals("org.eclipse.jdt.junit.ResultView"))
			&& Arrays.stream(bot.viewById("org.eclipse.jdt.junit.ResultView").bot().tree().getAllItems()).anyMatch(t -> Arrays.stream(t.expand().getItems()).anyMatch(i -> i.getText().startsWith(wrong)));
		if (on.equals("on the Board")) {
			until("a question or the results", seconds, () -> asked.getAsBoolean() || there.getAsBoolean());
			if (asked.getAsBoolean()) {
				bot.shell("JOP FPGA Design").activate();
				bot.button("Build, Load and Run").click();
				until("the design built, and the results", 3600, there);
			}
		} else until("its results " + on, seconds, there);
		// And it was there that they ran.
		var all = DebugPlugin.getDefault().getLaunchManager().getLaunches();
		String command = all[all.length - 1].getProcesses()[0].getLabel();
		assertEquals(command, on.equals("in Hardware Simulation"), command.contains(" --model "));
		assertEquals(command, on.equals("on the Board"), command.contains(" --board "));
		var view = bot.viewById("org.eclipse.jdt.junit.ResultView");
		assertEquals(1, view.bot().tree().getAllItems().length);
		var type = view.bot().tree().getAllItems()[0];
		assertTrue(type.getText(), type.getText().startsWith("SumTest"));
		assertEquals(2, type.getItems().length);
		assertTrue(type.getItems()[0].getText(), type.getItems()[0].getText().startsWith(right));
		// What the view says of each: of the wrong one what JUnit says, and of the right one nothing.
		type.getItems()[1].select();
		until("why it fails", 10, () -> trace(view).contains("expected: <4> but was: <3>"));
		type.getItems()[0].select();
		until("the other one does not: " + trace(view), 10, () -> trace(view).isBlank());
		// To the line of the failure, by a double click on the test.
		type.getItems()[1].doubleClick();
		until("its source", 20, () -> bot.activeEditor().getTitle().equals("SumTest.java"));
	}

	/** What the JUnit view shows below its tests, of the one that is selected. */
	private static String trace(org.eclipse.swtbot.eclipse.finder.widgets.SWTBotView view) {
		var table = view.bot().table();
		return java.util.stream.IntStream.range(0, table.rowCount()).mapToObj(i -> table.getTableItem(i).getText()).collect(Collectors.joining("\n"));
	}

	/** Halted at line 4, before the loop, and with Run > Run to Line on to line 8, after it. */
	private void runsToLine(String on) throws Exception {
		LinkedBlockingQueue<IJavaThread> stopped = new LinkedBlockingQueue<>();
		IDebugEventSetListener listener = all -> {
			for (DebugEvent e : all) if (e.getKind() == DebugEvent.SUSPEND && e.getSource() instanceof IJavaThread t) stopped.add(t);
		};
		DebugPlugin.getDefault().addDebugEventListener(listener);
		IFile hello = project().getFile("src/Hello.java");
		var at = JDIDebugModel.createLineBreakpoint(hello, "Hello", 4, -1, -1, 0, true, null);
		bot.perspectiveById("org.eclipse.debug.ui.DebugPerspective").activate();
		try {
			ILaunch l = launch(on, ILaunchManager.DEBUG_MODE, "");
			IJavaThread t = stopped.poll(120, TimeUnit.SECONDS);
			assertNotNull("it comes to the breakpoint; it says " + output(l), t);
			assertEquals(4, t.getTopStackFrame().getLineNumber());
			until("Java's frame is chosen", 20, () -> DebugUITools.getDebugContext() instanceof IJavaStackFrame);
			shown("Hello.java", 4);
			var editor = bot.editorByTitle("Hello.java");
			editor.show();
			editor.setFocus();
			editor.toTextEditor().navigateTo(7, 4);
			until("Run to Line can be chosen", 10, () -> bot.menu("Run").menu("Run to Line").isEnabled());
			bot.menu("Run").menu("Run to Line").click();
			assertNotNull("it comes to the line; it says " + output(l), stopped.poll(20, TimeUnit.SECONDS));
			assertEquals(8, t.getTopStackFrame().getLineNumber());
			assertEquals("5050", ((IJavaStackFrame) t.getTopStackFrame()).findVariable("sum").getValue().getValueString());
			t.resume();
			until("the program's end", 60, l::isTerminated);
			until("its output in the console", 10, () -> output(l).contains(SAYS));
		} finally {
			at.delete();
			DebugPlugin.getDefault().removeDebugEventListener(listener);
			for (ILaunch l : DebugPlugin.getDefault().getLaunchManager().getLaunches()) if (!l.isTerminated()) l.terminate();
		}
	}

	@Test
	public void ea_runsToALineInTheSimulator() throws Exception {
		runsToLine(JopLaunch.SIMULATOR);
	}

	@Test
	public void fb_runsToALineInHardwareSimulation() throws Exception {
		runsToLine(JopLaunch.DESIGN);
	}

	/** A project may have a copy of the repository from before `jop debug --microcode`: debugged as it was then. */
	@Test
	public void fa_debugsWithAnOlderRepository() throws Exception {
		java.nio.file.Path now = JopCommand.repository(), old = java.nio.file.Files.createTempDirectory("jop-older");
		try (var all = java.nio.file.Files.list(now)) {
			for (var p : (Iterable<java.nio.file.Path>) all::iterator) if (!p.getFileName().toString().equals("jop")) java.nio.file.Files.createSymbolicLink(old.resolve(p.getFileName()), p);
		}
		java.nio.file.Files.writeString(old.resolve("jop"), """
			#!/bin/sh
			case "$*" in
			"platform help") "%1$s/jop" platform help | grep -v -e --microcode ;;
			*" --microcode "*) echo "jop: what is '--microcode'?" >&2; exit 2 ;;
			*) exec "%1$s/jop" "$@" ;;
			esac
			""".formatted(now));
		assertTrue(old.resolve("jop").toFile().setExecutable(true));
		var preferences = org.eclipse.core.runtime.preferences.InstanceScope.INSTANCE.getNode("com.jopdesign.core");
		String before = preferences.get(JopCommand.REPOSITORY, "");
		preferences.put(JopCommand.REPOSITORY, old.toString());
		try {
			debugs(JopLaunch.DESIGN);
		} finally {
			preferences.put(JopCommand.REPOSITORY, before);
		}
	}

	/**
	 * On a board, for a design that nobody has built: it is offered, built, and then the program runs. The
	 * repository is one whose jop answers for a board, and for tools that take a second.
	 */
	@Test
	public void ka_runOnTheBoardBuildsTheDesign() throws Exception {
		java.nio.file.Path now = JopCommand.repository(), other = java.nio.file.Files.createTempDirectory("jop-board");
		try (var all = java.nio.file.Files.list(now)) {
			for (var p : (Iterable<java.nio.file.Path>) all::iterator) if (!p.getFileName().toString().equals("jop")) java.nio.file.Files.createSymbolicLink(other.resolve(p.getFileName()), p);
		}
		java.nio.file.Files.writeString(other.resolve("jop"), """
			#!/bin/sh
			built="%2$s/built"
			case "$1" in
			fpga) if [ -f "$built" ]; then printf 'built\\tyes\\nboard\\tno\\n'; else printf 'built\\tno\\nboard\\tunknown\\tthis design is not built\\n'; fi ;;
			bitstream) echo "the tools are at work"; sleep 1; touch "$built" ;;
			load) echo "loaded into the board" ;;
			run) if [ -f "$built" ]; then echo "on the board, with its design"; else echo "on what the board has"; fi ;;
			*) exec "%1$s/jop" "$@" ;;
			esac
			""".formatted(now, other));
		assertTrue(other.resolve("jop").toFile().setExecutable(true));
		var preferences = org.eclipse.core.runtime.preferences.InstanceScope.INSTANCE.getNode("com.jopdesign.core");
		String before = preferences.get(JopCommand.REPOSITORY, "");
		preferences.put(JopCommand.REPOSITORY, other.toString());
		try {
			ILaunchConfigurationWorkingCopy c = JopLaunchShortcut.configuration(project(), "", JopLaunch.BOARD).getWorkingCopy();
			// As the button does it: beside the window, which has to ask.
			DebugUITools.launch(c.doSave(), ILaunchManager.RUN_MODE);
			bot.waitUntil(org.eclipse.swtbot.swt.finder.waits.Conditions.shellIsActive("JOP FPGA Design"), 60000);
			bot.button("Run on What the Board Has").click();
			says("it runs as it is", "on what the board has");
			DebugUITools.launch(c.doSave(), ILaunchManager.RUN_MODE);
			bot.waitUntil(org.eclipse.swtbot.swt.finder.waits.Conditions.shellIsActive("JOP FPGA Design"), 60000);
			bot.button("Build, Load and Run").click();
			until("it is built", 60, () -> java.nio.file.Files.exists(other.resolve("built")));
			says("and then the program runs", "on the board, with its design");
			// By hand, from the project's menu.
			bot.perspectiveById("com.jopdesign.ui.jopPerspective").activate();
			var tree = bot.viewById("org.eclipse.jdt.ui.PackageExplorer").bot().tree();
			tree.getTreeItem(NAME).select().contextMenu("JOP FPGA Design").menu("Load into the Board").click();
			says("it is loaded", "loaded into the board");
		} finally {
			preferences.put(JopCommand.REPOSITORY, before);
		}
	}

	private static int word(IStackFrame f, String name) throws Exception {
		for (IVariable v : f.getVariables()) if (v.getName().equals(name)) return Integer.parseInt(v.getValue().getValueString().replaceFirst(" .*", ""));
		throw new AssertionError("there is no " + name);
	}

	@Test
	public void ff_itsMicrocode() throws Exception {
		LinkedBlockingQueue<IThread> stopped = new LinkedBlockingQueue<>();
		IDebugEventSetListener listener = all -> {
			for (DebugEvent e : all) if (e.getKind() == DebugEvent.SUSPEND && e.getSource() instanceof IThread t && t.getDebugTarget() instanceof DesignTarget) stopped.add(t);
		};
		DebugPlugin.getDefault().addDebugEventListener(listener);
		try {
			ILaunch l = JopLaunchShortcut.configuration(project(), "", "microcode").launch(ILaunchManager.DEBUG_MODE, null, true);
			IThread t = stopped.poll(60, TimeUnit.SECONDS);
			assertNotNull("it stops at the start; it says " + output(l), t);
			// From reset on, in the source.
			assertTrue(t.getTopStackFrame().getName(), t.getTopStackFrame().getName().startsWith("jvm_start  jvm.asm:"));
			IFile asm = (IFile) l.getSourceLocator().getSourceElement(t.getTopStackFrame());
			String[] source = new String(asm.getContents().readAllBytes(), StandardCharsets.ISO_8859_1).split("\n");
			assertEquals("nop", source[t.getTopStackFrame().getLineNumber() - 1].replaceFirst("//.*", "").strip());
			t.stepOver();
			assertNotNull(stopped.poll(10, TimeUnit.SECONDS));
			assertTrue(t.getTopStackFrame().getName(), t.getTopStackFrame().getName().startsWith("jvm_start+1 "));
			shown("jvm.asm", t.getTopStackFrame().getLineNumber());
			// A breakpoint, in its editor.
			int iadd = 0;
			while (!source[iadd].startsWith("iadd:")) ++iadd;
			PlatformUI.getWorkbench().getDisplay().syncExec(() -> {
				try {
					IDE.openEditor(PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage(), asm);
				} catch (PartInitException e) {
					throw new IllegalStateException(e);
				}
			});
			bot.perspectiveById("com.jopdesign.ui.jopPerspective").activate();
			var editor = bot.editorByTitle("jvm.asm");
			editor.show();
			editor.toTextEditor().navigateTo(iadd, 0);
			bot.menu("Run").menu("Toggle Breakpoint").click();
			var breakpoints = DebugPlugin.getDefault().getBreakpointManager();
			until("a breakpoint", 10, () -> breakpoints.getBreakpoints(MicrocodeDebugTarget.MODEL_ID).length == 1);
			t.resume();
			assertNotNull(stopped.poll(30, TimeUnit.SECONDS));
			IStackFrame f = t.getTopStackFrame();
			assertEquals("iadd  jvm.asm:" + (iadd + 1), f.getName());
			assertEquals("the breakpoint is known by it", 1, t.getBreakpoints().length);
			// What the bytecode does.
			int sum = word(f, "A") + word(f, "B");
			t.stepOver();
			assertNotNull(stopped.poll(10, TimeUnit.SECONDS));
			assertEquals(sum, word(t.getTopStackFrame(), "A"));
			IVariable[] all = t.getTopStackFrame().getVariables();
			assertTrue("the stack is there", all[all.length - 2].getValue().getVariables().length > 10);
			assertTrue("and the microcode's own", Arrays.stream(all[all.length - 1].getValue().getVariables()).anyMatch(v -> {
				try {
					return v.getName().equals("mp");
				} catch (DebugException e) {
					return false;
				}
			}));
			t.stepReturn();
			assertNotNull(stopped.poll(10, TimeUnit.SECONDS));
			assertFalse("a bytecode's beginning", t.getTopStackFrame().getName().contains("+"));
			breakpoints.getBreakpoints(MicrocodeDebugTarget.MODEL_ID)[0].delete();
			t.resume();
			until("the program's end", 60, l::isTerminated);
			until("its output in the console", 10, () -> output(l).contains(SAYS));
		} finally {
			// One that is left would stop the tests after this.
			for (var b : DebugPlugin.getDefault().getBreakpointManager().getBreakpoints(MicrocodeDebugTarget.MODEL_ID)) b.delete();
			DebugPlugin.getDefault().removeDebugEventListener(listener);
		}
	}

	/** The boot loader's microcode, from reset, and a program sent to it over its serial port. */
	@Test
	public void fh_theBootLoader() throws Exception {
		LinkedBlockingQueue<IThread> stopped = new LinkedBlockingQueue<>();
		IDebugEventSetListener listener = all -> {
			for (DebugEvent e : all) if (e.getKind() == DebugEvent.SUSPEND && e.getSource() instanceof IThread t && t.getDebugTarget() instanceof DesignTarget) stopped.add(t);
		};
		DebugPlugin.getDefault().addDebugEventListener(listener);
		String port = System.getProperty("java.io.tmpdir") + "/jop-loader-" + ProcessHandle.current().pid();
		try {
			ILaunchConfigurationWorkingCopy c = JopLaunchShortcut.configuration(project(), "", "microcode").copy("loader");
			c.setAttribute(JopMicrocodeLaunch.LOADER, true);
			c.setAttribute(JopLaunch.TERMINAL, port);
			ILaunch l = c.launch(ILaunchManager.DEBUG_MODE, null, true);
			IThread t = stopped.poll(60, TimeUnit.SECONDS);
			assertNotNull("it stops at the start; it says " + output(l), t);
			assertTrue(t.getTopStackFrame().getName(), t.getTopStackFrame().getName().startsWith("jvm_start  jvm.asm:"));
			IFile asm = (IFile) l.getSourceLocator().getSourceElement(t.getTopStackFrame());
			// Where the loader has got a byte: that is not in the other microcode.
			String[] source = new String(asm.getContents().readAllBytes(), StandardCharsets.ISO_8859_1).split("\n");
			int at = 0;
			while (!source[at].matches("rdy_got_byte:.*")) ++at;
			var b = new com.jopdesign.microcode.debug.MicrocodeLineBreakpoint(asm, at + 1);
			DebugPlugin.getDefault().getBreakpointManager().addBreakpoint(b);
			try {
				t.resume();
				until("the loader runs", 10, () -> !t.isSuspended());
				Process sends = new ProcessBuilder(JopCommand.repository(project()).resolve("jop").toString(), "run", "--port", port)
					.directory(project().getLocation().toFile()).redirectErrorStream(true).start();
				try {
					assertNotNull("sending resets the board, and it stops at the start again", stopped.poll(60, TimeUnit.SECONDS));
					assertTrue(t.getTopStackFrame().getName(), t.getTopStackFrame().getName().startsWith("jvm_start  jvm.asm:"));
					t.resume();
					assertNotNull("it stops at what is sent", stopped.poll(60, TimeUnit.SECONDS));
					assertTrue(t.getTopStackFrame().getName(), t.getTopStackFrame().getName().startsWith("rdy_got_byte  jvm"));
					b.delete();
					t.resume();
					String said = new String(sends.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
					assertTrue(said, said.contains(SAYS));
				} finally {
					sends.destroy();
				}
			} finally {
				if (b.getMarker().exists()) b.delete();
				l.terminate();
			}
		} finally {
			DebugPlugin.getDefault().removeDebugEventListener(listener);
		}
	}

	/** From a Java breakpoint into the microcode of its line, by the menu, and back to Java. */
	@Test
	public void fg_fromJavaIntoTheMicrocodeAndBack() throws Exception {
		LinkedBlockingQueue<IThread> java = new LinkedBlockingQueue<>(), microcode = new LinkedBlockingQueue<>();
		IDebugEventSetListener listener = all -> {
			for (DebugEvent e : all) if (e.getKind() == DebugEvent.SUSPEND && e.getSource() instanceof IThread t) (t.getDebugTarget() instanceof DesignTarget ? microcode : java).add(t);
		};
		DebugPlugin.getDefault().addDebugEventListener(listener);
		var at = JDIDebugModel.createLineBreakpoint(project().getFile("src/Hello.java"), "Hello", 8, -1, -1, 0, true, null);
		bot.perspectiveById("org.eclipse.debug.ui.DebugPerspective").activate();
		try {
			ILaunch l = launch(JopLaunch.DESIGN, ILaunchManager.DEBUG_MODE, "");
			IJavaThread j = (IJavaThread) java.poll(120, TimeUnit.SECONDS);
			assertNotNull("it comes to the breakpoint; it says " + output(l), j);
			until("its microcode, beside it", 20, () -> Arrays.stream(l.getDebugTargets()).anyMatch(d -> d instanceof DesignTarget));
			until("Java's frame is chosen", 20, () -> DebugUITools.getDebugContext() instanceof IJavaStackFrame);
			bot.menu("Run").menu("Step into Microcode").click();
			IThread m = microcode.poll(20, TimeUnit.SECONDS);
			assertNotNull("it is in the microcode", m);
			assertFalse("for Eclipse Java's thread runs", j.isSuspended());
			assertTrue("System.out: " + m.getTopStackFrame().getName(), m.getTopStackFrame().getName().startsWith("getstatic"));
			assertTrue("its source is found", l.getSourceLocator().getSourceElement(m.getTopStackFrame()) instanceof IFile f && f.getName().endsWith("asm"));
			m.stepOver();
			assertNotNull(microcode.poll(10, TimeUnit.SECONDS));
			m.stepReturn();
			assertNotNull(microcode.poll(10, TimeUnit.SECONDS));
			assertFalse("the next bytecode's beginning", m.getTopStackFrame().getName().contains("+"));
			until("the microcode's frame is chosen", 20, () -> DebugUITools.getDebugContext() instanceof DesignTarget.Frame);
			bot.menu("Run").menu("Back to Java").click();
			assertNotNull("Java is halted again", java.poll(20, TimeUnit.SECONDS));
			IJavaStackFrame f = (IJavaStackFrame) j.getTopStackFrame();
			assertEquals("main", f.getMethodName());
			assertEquals(8, f.getLineNumber());
			assertEquals("5050", f.findVariable("sum").getValue().getValueString());
			f.findVariable("sum").setValue("7");
			j.resume();
			until("the program's end", 60, l::isTerminated);
			until("the changed value in the console", 10, () -> output(l).matches("(?s).*1 to 100 is 7\\s.*"));
		} finally {
			at.delete();
			DebugPlugin.getDefault().removeDebugEventListener(listener);
		}
	}

	@Test
	public void g_aMistakeInTheDesignIsAProblemAtItsLine() throws Exception {
		IFile toml = JopNature.toml(project());
		String good = toml.readString();
		toml.setContents(new ByteArrayInputStream((good + "colour = \"red\"\n").getBytes(StandardCharsets.UTF_8)), true, true, null);
		build();
		assertTrue(problems(), problems().startsWith("jop.toml:4: there is no 'colour'"));
		try {
			launch(JopLaunch.SIMULATOR, ILaunchManager.RUN_MODE, "");
			throw new AssertionError("it runs, with a design that is refused");
		} catch (CoreException e) {
			assertTrue(e.getStatus().getMessage(), e.getStatus().getMessage().contains("colour"));
		}
		toml.setContents(new ByteArrayInputStream(good.getBytes(StandardCharsets.UTF_8)), true, true, null);
		build();
		assertEquals("", problems());
	}

	private static void openPage() {
		bot.perspectiveById("com.jopdesign.ui.jopPerspective").activate();
		bot.viewById("org.eclipse.jdt.ui.PackageExplorer").show();
		bot.viewById("org.eclipse.jdt.ui.PackageExplorer").bot().tree().getTreeItem(NAME).select()
			.contextMenu().menu("Properties", false, 0).click();  // not the one in Show In
		bot.shell("Properties for " + NAME).activate();
		bot.tree().select("JOP");
	}

	@Test
	public void h_thePageChangesTheDesign() throws Exception {
		java.nio.file.Path before = JopNature.platform(project());
		openPage();
		assertEquals("the page shows what is there", PRESET, bot.tree(1).selection().get(0, 0));
		bot.tabItem("Settings").activate();
		var table = bot.table();
		int clock = table.indexOf("Clock, MHz"), stack = table.indexOf("Stack on the chip, words"), l2 = table.indexOf("L2 cache, sets");
		table.select(l2);
		assertFalse("this design has no L2 cache", bot.comboBox().isEnabled());
		table.select(clock);
		bot.comboBox().setText("60");
		assertEquals("60", table.cell(clock, "Value"));
		assertEquals("80", table.cell(clock, "The design's"));
		bot.button("Default").click();
		assertEquals("80", table.cell(clock, "Value"));
		assertFalse("nothing to go back from", bot.button("Default").isEnabled());
		table.select(stack);
		bot.comboBox().setSelection("1024");
		assertEquals("1024", table.cell(stack, "Value"));
		assertTrue("it can go back", bot.button("Default").isEnabled());
		table.select(table.indexOf("SD card"));
		bot.comboBox().setSelection("ep4cgx150DbFull");
		bot.button("Apply and Close").click();
		until("jop.toml with it", 30, () -> {
			try {
				return new JopToml(JopNature.toml(project()).readString()).list("switches").equals(java.util.List.of("stack=1024", "with=sdNative:ep4cgx150DbFull"));
			} catch (CoreException e) {
				return false;
			}
		});
		build();
		assertEquals("", problems());
		assertTrue("another design is made", !before.equals(JopNature.platform(project())) && JopNature.platform(project()).toString().contains("stack1024"));
		assertTrue("it has the device", java.nio.file.Files.readString(JopNature.platform(project()).resolve("platform.toml")).contains("type = \"sdnative\""));
	}

	/** The board's console is chosen from what is connected, and kept by its adapter's name. */
	@Test
	public void hh_aPortIsChosen() throws Exception {
		java.nio.file.Path dev = SerialPorts.dev = java.nio.file.Files.createTempDirectory("jop-dev");
		try {
			java.nio.file.Files.createDirectories(dev.resolve("serial/by-id"));
			java.nio.file.Files.createFile(dev.resolve("ttyACM5"));
			java.nio.file.Files.createSymbolicLink(dev.resolve("serial/by-id/usb-Some_Pico_0123-if03"), java.nio.file.Path.of("../../ttyACM5"));
			String shown = dev + "/ttyACM5  Some Pico 0123, if03";
			openPage();
			bot.tabItem("Program").activate();
			assertEquals("", bot.comboBoxWithLabel("Board's console:").getText());
			bot.comboBoxWithLabel("Board's console:").setSelection(shown);
			bot.comboBoxWithLabel("Debugger's own line:").setText("/tmp/typed");
			bot.button("Apply and Close").click();
			JopToml toml = new JopToml(JopNature.toml(project()).readString());
			assertEquals(dev + "/serial/by-id/usb-Some_Pico_0123-if03", toml.get("port"));
			assertEquals("/tmp/typed", toml.get("debug-port"));
			openPage();
			bot.tabItem("Program").activate();
			assertEquals(shown, bot.comboBoxWithLabel("Board's console:").getText());
			bot.comboBoxWithLabel("Board's console:").setText("");
			bot.comboBoxWithLabel("Debugger's own line:").setText("");
			bot.button("Apply and Close").click();
			toml = new JopToml(JopNature.toml(project()).readString());
			assertEquals("", toml.get("port") + toml.get("debug-port"));
			build();
			assertEquals("", problems());
		} finally {
			SerialPorts.dev = java.nio.file.Path.of("/dev");
		}
	}

	private static void write(IFile f, String text) throws CoreException {
		var in = new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
		if (f.exists()) f.setContents(in, true, true, null); else f.create(in, true, null);
	}

	@Test
	public void i_aDesignOfItsOwn() throws Exception {
		openPage();
		bot.button("Make It a Design of Its Own").click();
		// Its editor has opened behind the page.
		bot.shell("Properties for " + NAME).activate();
		assertTrue("once", !bot.button("Make It a Design of Its Own").isEnabled());
		bot.button("Apply and Close").click();
		JopToml toml = new JopToml(JopNature.toml(project()).readString());
		assertEquals("design.toml", toml.get("design"));
		assertEquals("", toml.get("preset"));
		IFile design = project().getFile("design.toml");
		String text = design.readString();
		write(design, text.replace("[[systems.plls]]", "[[systems.plls"));
		build();
		int line = text.substring(0, text.indexOf("[[systems.plls]]")).split("\n", -1).length;
		assertTrue(problems(), problems().startsWith("design.toml:" + line + ": TOML:"));
		write(design, text.replace("name = \"main\"", "name = \"main\"\ncpuCnt = 2"));
		build();
		assertEquals("", problems());
		assertTrue(java.nio.file.Files.readString(JopNature.platform(project()).resolve("platform.toml")).contains("cores = 2"));
		ILaunch l = launch(JopLaunch.DESIGN, ILaunchManager.RUN_MODE, "");
		until("the program's end", 120, l::isTerminated);
		until("its output in the console", 10, () -> output(l).contains(SAYS));
	}

	@Test
	public void k_aRepositoryOfItsOwn() throws Exception {
		String of = "cloned";
		IProject p = ResourcesPlugin.getWorkspace().getRoot().getProject(of);
		java.nio.file.Path folder = ResourcesPlugin.getWorkspace().getRoot().getLocation().toPath().resolve(of);
		for (boolean finish : new boolean[] { false, true }) {
			newOther();
			bot.shell("New").activate();
			bot.tree().expandNode("JOP").select("JOP Project");
			bot.button("Next >").click();
			assertTrue("a copy goes into a named project", !bot.button("Clone a Copy for This Project...").isEnabled());
			bot.textWithLabel("Project name:").setText(of);
			for (String from : new String[] { "/nowhere", System.getenv("JOP_REPOSITORY") }) {
				bot.button("Clone a Copy for This Project...").click();
				bot.shell("Clone a Copy").activate();
				bot.text().setText(from);
				bot.button("OK").click();
				bot.shell("New JOP Project").activate();
				if (from.equals("/nowhere")) until("no copy left of what is no repository", 30, () -> !java.nio.file.Files.exists(folder) && bot.button("Clone a Copy for This Project...").isEnabled());
			}
			until("the copy", 120, () -> bot.tree().getAllItems().length > 0 && !bot.textWithLabel("Project name:").isEnabled());
			if (finish) {
				bot.tree().expandNode("colorlight-i5").select("colorlightI5Bram");
				bot.button("Finish").click();
			} else {
				bot.button("Cancel").click();
				until("nothing left after Cancel", 30, () -> !java.nio.file.Files.exists(folder));
			}
		}
		until("the project", 60, () -> p.exists() && JopNature.has(p));
		assertEquals(folder.resolve("jop-spinalhdl"), JopCommand.repository(p));
		assertTrue("the other project keeps the other one", !JopCommand.repository(project()).startsWith(folder));
		p.build(IncrementalProjectBuilder.INCREMENTAL_BUILD, null);
		assertEquals("", Arrays.stream(p.findMarkers(IMarker.PROBLEM, true, IResource.DEPTH_INFINITE)).map(m -> m.getResource() + ": " + m.getAttribute(IMarker.MESSAGE, "")).collect(Collectors.joining("\n")));
		assertTrue("made in the copy", java.nio.file.Files.isDirectory(folder.resolve("jop-spinalhdl/build/colorlightI5Bram")));
		p.refreshLocal(IResource.DEPTH_INFINITE, null);
		assertTrue("Eclipse does not look through it", !p.getFolder("jop-spinalhdl").exists());
		p.delete(true, true, null);
	}

	/**
	 * $JOP_BOARD is the lines of jop.toml for a board that is there, separated by semicolons:
	 * preset = "xc7k325tDdr3"; switches = ["debug=PICO_UART0"]; port = "/dev/..."; ...
	 * With more than one such programmer, `jop load --programmer` has to have been told once. What the board
	 * has not got is built first, by the unit tests.
	 */
	private static void onTheBoard() throws Exception {
		assumeTrue("no board: $JOP_BOARD", System.getenv("JOP_BOARD") != null);
		String lines = System.getenv("JOP_BOARD").replaceAll(";\\s*", "\n") + "\nmain = \"src/Hello.java\"\n";
		JopNature.toml(project()).setContents(new ByteArrayInputStream(lines.getBytes(StandardCharsets.UTF_8)), true, true, null);
		build();
		assertEquals("", problems());
	}

	@Test
	public void ia_unitTestsOnTheBoard() throws Exception {
		onTheBoard();
		unitTests("on the Board", 180);
	}

	@Test
	public void j_runsAndDebugsOnTheBoard() throws Exception {
		onTheBoard();
		ILaunch l = launch(JopLaunch.BOARD, ILaunchManager.RUN_MODE, "");
		until("the program's end", 120, l::isTerminated);
		until("its output in the console", 10, () -> output(l).contains(SAYS));
		if (System.getenv("JOP_BOARD").contains("debug=")) debugs(JopLaunch.BOARD);
	}
}
