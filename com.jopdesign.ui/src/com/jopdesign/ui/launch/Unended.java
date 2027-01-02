package com.jopdesign.ui.launch;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * A process that has not ended before Eclipse knows it. Of one that has (a command refuses, the
 * computer is busy) RuntimeProcess says so from the beginning: its console is closed before anybody has
 * begun to read, and what the command said is lost.
 */
final class Unended extends Process {

	private final Process it;
	private final CountDownLatch known = new CountDownLatch(1);

	Unended(Process it) {
		this.it = it;
	}

	/** Eclipse reads what it says, and may hear that it has ended. */
	void known() {
		known.countDown();
	}

	@Override
	public int waitFor() throws InterruptedException {
		known.await();
		return it.waitFor();
	}

	@Override
	public boolean waitFor(long time, TimeUnit unit) throws InterruptedException {
		long end = System.nanoTime() + unit.toNanos(time);
		return known.await(time, unit) && it.waitFor(end - System.nanoTime(), TimeUnit.NANOSECONDS);
	}

	@Override
	public int exitValue() {
		if (known.getCount() > 0) throw new IllegalThreadStateException("nobody knows it yet");
		return it.exitValue();
	}

	@Override public boolean isAlive() { return known.getCount() > 0 || it.isAlive(); }
	@Override public InputStream getInputStream() { return it.getInputStream(); }
	@Override public InputStream getErrorStream() { return it.getErrorStream(); }
	@Override public OutputStream getOutputStream() { return it.getOutputStream(); }
	@Override public void destroy() { it.destroy(); }
	@Override public Process destroyForcibly() { it.destroyForcibly(); return this; }
	@Override public boolean supportsNormalTermination() { return it.supportsNormalTermination(); }
	@Override public long pid() { return it.pid(); }
	@Override public ProcessHandle toHandle() { return it.toHandle(); }
	@Override public ProcessHandle.Info info() { return it.info(); }
	@Override public Stream<ProcessHandle> children() { return it.children(); }
	@Override public Stream<ProcessHandle> descendants() { return it.descendants(); }
	@Override public CompletableFuture<Process> onExit() { return it.onExit().thenApply(p -> this); }
}
