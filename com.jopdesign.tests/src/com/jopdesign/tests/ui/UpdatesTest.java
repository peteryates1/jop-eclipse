package com.jopdesign.tests.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swtbot.eclipse.finder.SWTWorkbenchBot;
import org.eclipse.swtbot.swt.finder.SWTBot;
import org.eclipse.swtbot.swt.finder.utils.SWTBotPreferences;
import org.eclipse.swtbot.swt.finder.widgets.SWTBotLink;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PreferencesUtil;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.jopdesign.core.project.JopCommand;
import com.jopdesign.core.project.JopCopy;
import com.jopdesign.core.project.JopNature;
import com.jopdesign.ui.project.Updates;

/** A project's copy that is behind is said to be, and a press of a button updates it. The repositories are made here. */
public class UpdatesTest {

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private final SWTWorkbenchBot bot = new SWTWorkbenchBot();
	private Path theirs, copy;
	private IProject project;

	private static void git(Path in, String... args) throws Exception {
		List<String> line = new ArrayList<>(List.of("git", "-c", "user.name=Somebody", "-c", "user.email=somebody@example.org"));
		line.addAll(List.of(args));
		assertEquals(String.join(" ", args), 0, new ProcessBuilder(line).directory(in.toFile()).inheritIO().start().waitFor());
	}

	private void commits(String text) throws Exception {
		Files.writeString(theirs.resolve("news"), text);
		git(theirs, "add", "-A");
		git(theirs, "commit", "--quiet", "-m", text);
	}

	@Before
	public void aProjectWithACopy() throws Exception {
		SWTBotPreferences.TIMEOUT = 15000;
		bot.views().stream().filter(v -> v.getTitle().equals("Welcome")).forEach(v -> v.close());
		theirs = folder.newFolder("theirs").toPath();
		git(theirs, "init", "--quiet", "--initial-branch=main");
		Files.writeString(theirs.resolve("jop"), "#!/bin/sh\nexit 0\n");
		assertTrue(theirs.resolve("jop").toFile().setExecutable(true));
		commits("one");
		project = ResourcesPlugin.getWorkspace().getRoot().getProject("follows");
		project.create(null);
		project.open(null);
		JopNature.toml(project).create(new java.io.ByteArrayInputStream("preset = \"one\"\n".getBytes(java.nio.charset.StandardCharsets.UTF_8)), true, null);
		IProjectDescription d = project.getDescription();
		d.setNatureIds(new String[] { JopNature.ID, org.eclipse.jdt.core.JavaCore.NATURE_ID });
		project.setDescription(d, null);
		JopCommand.own(project, "jop-spinalhdl");
		copy = project.getLocation().toPath().resolve("jop-spinalhdl");
		JopCommand.copy(theirs.toString(), copy, null);
		assertEquals(copy, JopCopy.of(project));
	}

	@After
	public void gone() throws Exception {
		InstanceScope.INSTANCE.getNode("com.jopdesign.core").remove(JopCopy.LOOK);
		project.delete(true, true, null);
	}

	private void yesterday() throws Exception {
		for (String f : new String[] { ".git/HEAD", ".git/FETCH_HEAD" })
			if (Files.exists(copy.resolve(f))) Files.setLastModifiedTime(copy.resolve(f), FileTime.from(Instant.now().minusSeconds(25 * 3600)));
	}

	/** In whichever window it is, or null. */
	private static SWTBotLink updateIt() {
		Link[] found = new Link[1];
		PlatformUI.getWorkbench().getDisplay().syncExec(() -> {
			for (Shell s : PlatformUI.getWorkbench().getDisplay().getShells()) find(s, found);
		});
		return found[0] == null ? null : new SWTBotLink(found[0]);
	}

	private static void find(Composite in, Link[] found) {
		for (Control c : in.getChildren()) {
			if (c instanceof Link l && l.getText().equals("<a>Update it</a>")) found[0] = l;
			if (c instanceof Composite more) find(more, found);
		}
	}

	private static void look() throws Exception {
		Updates.look(0).join();
		PlatformUI.getWorkbench().getDisplay().syncExec(() -> { });
	}

	@Test
	public void itIsSaidOnceADayAndUpdated() throws Exception {
		look();
		assertEquals("just cloned", null, updateIt());
		commits("two");
		look();
		assertEquals("it was asked today", null, updateIt());
		yesterday();
		look();
		SWTBotLink update = updateIt();
		assertTrue("the popup", update != null);
		update.click("Update it");
		for (long end = System.nanoTime() + 20_000_000_000L; !Files.readString(copy.resolve("news")).equals("two"); Thread.sleep(100)) assertTrue("the copy is updated", System.nanoTime() < end);
		assertEquals(0, JopCopy.behind(copy));
	}

	@Test
	public void nobodyIsAskedWhoseOwnerDoesNotWantIt() throws Exception {
		InstanceScope.INSTANCE.getNode("com.jopdesign.core").putBoolean(JopCopy.LOOK, false);
		commits("two");
		yesterday();
		look();
		assertEquals(null, updateIt());
		assertTrue("nobody has asked", JopCopy.due(copy));
	}

	@Test
	public void theProjectsPropertiesSayIt() throws Exception {
		commits("two");
		PlatformUI.getWorkbench().getDisplay().asyncExec(() -> PreferencesUtil.createPropertyDialogOn(PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell(), project, "com.jopdesign.ui.properties", null, null).open());
		SWTBot page = bot.shell("Properties for follows").activate().bot();
		page.tabItem("Repository").activate();
		page.label("It is up to date.");
		assertFalse(page.button("Update").isEnabled());
		page.button("Look Now").click();
		page.label("It is 1 commit behind.");
		page.button("Update").click();
		page.label("It is up to date.");
		assertEquals("two", Files.readString(copy.resolve("news")));
		page.button("Cancel").click();
	}

	/** The Git plugin's view, if that plugin is there: from it the copy is pulled like any other. Who takes it out is not given it again. */
	@Test
	public void theGitPluginShowsIt() throws Exception {
		var git = org.eclipse.egit.core.RepositoryUtil.INSTANCE;
		String it = copy.resolve(".git").toString();
		assertFalse(git.getConfiguredRepositories().contains(it));
		look();
		assertTrue("" + git.getConfiguredRepositories(), git.getConfiguredRepositories().contains(it));
		PlatformUI.getWorkbench().getDisplay().syncExec(() -> {
			try {
				PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage().showView("org.eclipse.egit.ui.RepositoriesView");
			} catch (org.eclipse.ui.PartInitException e) {
				throw new IllegalStateException(e);
			}
		});
		var tree = bot.viewById("org.eclipse.egit.ui.RepositoriesView").bot().tree();
		for (long end = System.nanoTime() + 20_000_000_000L; java.util.Arrays.stream(tree.getAllItems()).noneMatch(i -> i.getText().contains("jop-spinalhdl")); Thread.sleep(100)) assertTrue("its view shows it", System.nanoTime() < end);
		commits("two");
		var row = java.util.Arrays.stream(tree.getAllItems()).filter(i -> i.getText().contains("jop-spinalhdl")).findFirst().get();
		row.select().contextMenu("Pull").click();
		for (long end = System.nanoTime() + 30_000_000_000L; !Files.readString(copy.resolve("news")).equals("two"); Thread.sleep(100)) assertTrue("it is pulled from there", System.nanoTime() < end);
		git.removeDir(copy.resolve(".git").toFile());
		look();
		assertFalse("taken out by somebody, and put in again", git.getConfiguredRepositories().contains(it));
	}

	/** After an update the design is made, for a minute or more: whoever waits is told that, and not only of the update. */
	@Test
	public void whatItWaitsForIsSaid() throws Exception {
		Files.writeString(copy.resolve("jop"), "#!/bin/sh\necho 'a line of a tool'\necho 'jop: making the platform of one, which has changed; about a minute'\nsleep 2\n");
		List<String> said = new ArrayList<>();
		project.build(org.eclipse.core.resources.IncrementalProjectBuilder.FULL_BUILD, new org.eclipse.core.runtime.NullProgressMonitor() {
			@Override
			public void subTask(String what) {
				said.add(what);
			}
		});
		assertTrue("" + said, said.stream().anyMatch(t -> t.contains("making the platform of one, which has changed; about a minute")));
		assertTrue("" + said, said.stream().noneMatch(t -> t.contains("a line of a tool")));
	}
}
