package com.jopdesign.tests.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.CoreException;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.jopdesign.core.project.JopCopy;

/** A copy that is behind is seen to be, and is brought up to date, or left alone: on repositories made here. */
public class JopCopyTest {

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private Path theirs, mine;

	private static void git(Path in, String... args) throws Exception {
		List<String> line = new ArrayList<>(List.of("git", "-c", "user.name=Somebody", "-c", "user.email=somebody@example.org"));
		line.addAll(List.of(args));
		assertEquals(String.join(" ", args), 0, new ProcessBuilder(line).directory(in.toFile()).inheritIO().start().waitFor());
	}

	private static void commits(Path in, String file, String text) throws Exception {
		Files.writeString(in.resolve(file), text);
		git(in, "add", file);
		git(in, "commit", "--quiet", "-m", text);
	}

	@Before
	public void twoRepositories() throws Exception {
		theirs = folder.newFolder("theirs").toPath();
		git(theirs, "init", "--quiet", "--initial-branch=main");
		commits(theirs, "a", "one");
		mine = folder.getRoot().toPath().resolve("mine");
		git(theirs, "clone", "--quiet", theirs.toString(), mine.toString());
	}

	@Test
	public void oneThatIsBehindIsSeenToBeOnceItHasAsked() throws Exception {
		assertEquals(0, JopCopy.behind(mine));
		commits(theirs, "a", "two");
		commits(theirs, "b", "three");
		assertEquals("nobody has asked", 0, JopCopy.behind(mine));
		JopCopy.fetch(mine, null);
		assertEquals(2, JopCopy.behind(mine));
		JopCopy.update(mine, null);
		assertEquals(0, JopCopy.behind(mine));
		assertEquals("two", Files.readString(mine.resolve("a")));
	}

	@Test
	public void itAsksOnceADay() throws Exception {
		assertFalse("it is just cloned", JopCopy.due(mine));
		Files.setLastModifiedTime(mine.resolve(".git/HEAD"), FileTime.from(Instant.now().minusSeconds(25 * 3600)));
		assertTrue("cloned yesterday", JopCopy.due(mine));
		JopCopy.fetch(mine, null);
		assertFalse("it has asked", JopCopy.due(mine));
		Files.setLastModifiedTime(mine.resolve(".git/FETCH_HEAD"), FileTime.from(Instant.now().minusSeconds(25 * 3600)));
		assertTrue("yesterday", JopCopy.due(mine));
	}

	@Test
	public void whatIsChangedHereIsNotLost() throws Exception {
		commits(theirs, "a", "two");
		Files.writeString(mine.resolve("a"), "my own");
		JopCopy.fetch(mine, null);
		String why = assertThrows(CoreException.class, () -> JopCopy.update(mine, null)).getMessage();
		assertTrue(why, why.contains("changed here") && why.contains("a"));
		assertEquals("my own", Files.readString(mine.resolve("a")));
		assertEquals(1, JopCopy.behind(mine));
		// One that is not in the way stays, and the copy is brought up to date.
		git(mine, "checkout", "--quiet", "--", "a");
		commits(theirs, "b", "three");
		Files.writeString(mine.resolve("c"), "my own");
		JopCopy.update(mine, null);
		assertEquals("my own", Files.readString(mine.resolve("c")));
		assertEquals("update asks by itself", "three", Files.readString(mine.resolve("b")));
	}

	@Test
	public void commitsOfItsOwnAreSaid() throws Exception {
		commits(theirs, "a", "two");
		commits(mine, "c", "my own");
		String why = assertThrows(CoreException.class, () -> JopCopy.update(mine, null)).getMessage();
		assertTrue(why, why.contains("1 commit of its own"));
	}

	@Test
	public void oneThatFollowsNobodyIsNotBehind() throws Exception {
		git(mine, "checkout", "--quiet", "--detach");
		assertEquals(-1, JopCopy.behind(mine));
		assertEquals("nor is a folder that is no repository", -1, JopCopy.behind(folder.getRoot().toPath()));
	}
}
