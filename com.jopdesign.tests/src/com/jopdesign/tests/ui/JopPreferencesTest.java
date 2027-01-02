package com.jopdesign.tests.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.eclipse.swtbot.eclipse.finder.SWTWorkbenchBot;
import org.eclipse.swtbot.swt.finder.junit.SWTBotJunit4ClassRunner;
import org.eclipse.swtbot.swt.finder.utils.SWTBotPreferences;
import org.eclipse.ui.PlatformUI;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import com.jopdesign.core.project.JopCommand;

/** Window > Preferences > JOP: what is said there once, the wizard does not ask again. */
@RunWith(SWTBotJunit4ClassRunner.class)
public class JopPreferencesTest {

	/** jop.toml and design.toml open in Eclipse, and not in whatever the desktop has for them. */
	@Test
	public void aTomlFileOpensInEclipse() throws Exception {
		var editor = org.eclipse.ui.PlatformUI.getWorkbench().getEditorRegistry().getDefaultEditor("jop.toml",
			org.eclipse.core.runtime.Platform.getContentTypeManager().findContentTypeFor("jop.toml"));
		org.junit.Assert.assertNotNull("no editor of Eclipse's for it", editor);
		org.junit.Assert.assertTrue(editor.getId(), editor.isInternal());
	}

	/** What a command says that ends at once, as with a mistake, is in the console; Eclipse by itself loses it. */
	@Test
	public void whatAQuickCommandSaysIsShown() throws Exception {
		for (int i = 0; i < 20; ++i) {
			Process p = new ProcessBuilder("sh", "-c", "echo jop: there is no Java; echo and a mistake >&2; exit 3").start();
			p.waitFor();
			var launch = new org.eclipse.debug.core.Launch(null, org.eclipse.debug.core.ILaunchManager.RUN_MODE, null);
			var launches = org.eclipse.debug.core.DebugPlugin.getDefault().getLaunchManager();
			launches.addLaunch(launch);
			var process = com.jopdesign.ui.launch.JopLaunch.known(launch, p, "quick", java.util.Map.of());
			String said = "";
			for (long end = System.nanoTime() + 5_000_000_000L; !(said.contains("no Java") && said.contains("a mistake")) && System.nanoTime() < end; Thread.sleep(20)) {
				if (org.eclipse.debug.ui.DebugUITools.getConsole(process) instanceof org.eclipse.ui.console.TextConsole c) said = c.getDocument().get();
			}
			org.junit.Assert.assertTrue("time " + i + " the console has: " + said, said.contains("no Java") && said.contains("a mistake"));
			for (long end = System.nanoTime() + 5_000_000_000L; !process.isTerminated() && System.nanoTime() < end; Thread.sleep(20)) { }
			assertEquals("how it ended", 3, process.getExitValue());
			launches.removeLaunch(launch);
		}
	}

	private static final String MINE = "https://example.org/a-fork/jop-spinalhdl.git";
	private static final SWTWorkbenchBot bot = new SWTWorkbenchBot();

	@BeforeClass
	public static void begin() {
		SWTBotPreferences.TIMEOUT = 15000;
		bot.views().stream().filter(v -> v.getTitle().equals("Welcome")).forEach(v -> v.close());
	}

	private static void openPage() {
		PlatformUI.getWorkbench().getDisplay().syncExec(() -> PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell().forceActive());
		bot.menu("Window").menu("Preferences...").click();
		bot.shell("Preferences").activate();
		bot.tree().select("JOP");
	}

	/** The address the wizard offers. */
	private static String offered() {
		JopProjectTest.newOther();
		bot.shell("New").activate();
		bot.tree().expandNode("JOP").select("JOP Project");
		bot.button("Next >").click();
		bot.textWithLabel("Project name:").setText("offered");
		bot.button("Clone a Copy for This Project...").click();
		bot.shell("Clone a Copy").activate();
		String from = bot.text().getText();
		bot.button("Cancel").click();
		bot.shell("New JOP Project").activate();
		bot.button("Cancel").click();
		return from;
	}

	@Test
	public void aForkIsNamedOnce() {
		String usual = offered();
		openPage();
		assertEquals("the page shows the usual one", usual, bot.textWithLabel("Clone new copies from:").getText());
		bot.textWithLabel("Clone new copies from:").setText(MINE);
		bot.button("Apply and Close").click();
		assertEquals(MINE, offered());
		openPage();
		assertEquals(MINE, bot.textWithLabel("Clone new copies from:").getText());
		bot.button("Default").click();
		assertEquals(usual, bot.textWithLabel("Clone new copies from:").getText());
		assertFalse("nothing to go back from", bot.button("Default").isEnabled());
		bot.button("Apply and Close").click();
		assertEquals(usual, offered());
	}

	@Test
	public void theDefaultsLeaveTheRepositoryWhereItIs() {
		String at = System.getenv("JOP_REPOSITORY");
		openPage();
		assertFalse("the usual address is there", bot.button("Default").isEnabled());
		bot.textWithLabel("Repository on this computer:").setText(at);
		bot.textWithLabel("Clone new copies from:").setText(MINE);
		assertTrue("it is changed", bot.button("Default").isEnabled());
		bot.button("Restore Defaults").click();
		assertEquals(at, bot.textWithLabel("Repository on this computer:").getText());
		assertEquals(JopCommand.USUAL, bot.textWithLabel("Clone new copies from:").getText());
		bot.button("Cancel").click();
	}
}
