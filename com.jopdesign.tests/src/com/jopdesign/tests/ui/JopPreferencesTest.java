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
