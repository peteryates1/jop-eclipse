package com.jopdesign.microcode.design;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Writer;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * A `jop microcode --listen`: a command is a line, and an answer one or more of fields. Its
 * stops come whenever they do, and go to whoever was given; the answers to whoever asks.
 */
public final class DesignSession {

	private static final Set<String> LAST = Set.of("ok", "no", "at");

	private final Socket socket;
	private final Writer out;
	private final LinkedBlockingQueue<String[]> answers = new LinkedBlockingQueue<>();

	public DesignSession(int port) throws IOException {
		socket = new Socket(InetAddress.getLoopbackAddress(), port);
		socket.setTcpNoDelay(true);
		out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
	}

	/** From here on each stop goes there, and at the end one that says so. */
	public void listen(Consumer<String[]> stops) throws IOException {
		BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
		Thread t = new Thread(() -> {
			try {
				for (String l; (l = in.readLine()) != null && !l.equals("end");) {
					String[] f = l.split("\t", -1);
					if (f[0].equals("stop") || f[0].equals("java")) stops.accept(f); else answers.add(f);
				}
			} catch (IOException e) {
				// Its end as well.
			}
			answers.add(new String[] { "no", "it has ended" });
			stops.accept(new String[] { "end" });
		}, "JOP microcode");
		t.setDaemon(true);
		t.start();
	}

	/** One that is answered by a stop, some time. */
	public synchronized void tell(String command) throws IOException {
		out.write(command + "\n");
		out.flush();
	}

	/** What is answered, with its last line, `no` and why for one that is refused. */
	public synchronized List<String[]> ask(String command) throws IOException {
		answers.clear();
		tell(command);
		List<String[]> all = new ArrayList<>();
		try {
			do {
				String[] f = answers.poll(10, TimeUnit.SECONDS);
				if (f == null) throw new IOException("jop microcode does not answer");
				all.add(f);
			} while (!LAST.contains(all.get(all.size() - 1)[0]));
		} catch (InterruptedException e) {
			throw new IOException("interrupted");
		}
		return all;
	}

	public void close() {
		try {
			socket.close();
		} catch (IOException e) {
			// It is, then.
		}
	}
}
