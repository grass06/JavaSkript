package dev.scriptjava.e2e;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** A Paper server in its own folder that's used through its console. */
final class PaperServer {
	/** Unpacking these takes long and doesn't change what a test sees. */
	private static final Set<String> KEPT_BETWEEN_TESTS = Set.of("cache", "libraries", "versions");
	private static final Duration START_TIME = Duration.ofMinutes(5);
	private static final Duration ANSWER_TIME = Duration.ofSeconds(30);

	private final Path folder;
	private final Path jar;
	private final List<String> lines = new ArrayList<>();
	/** Lines before this one were already looked at. */
	private int next;
	private int marks;
	private Process process;
	private Writer console;

	PaperServer(Path folder, Path jar) {
		this.folder = folder;
		this.jar = jar;
	}

	/** Makes the folder like that of a new server. */
	void reset() throws IOException {
		Files.createDirectories(folder);
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.filter(file -> !KEPT_BETWEEN_TESTS.contains(file.getFileName().toString())).toList()) {
				delete(file);
			}
		}
		Files.writeString(folder.resolve("eula.txt"), "eula=true\n");
		Files.writeString(folder.resolve("server.properties"), """
				online-mode=false
				server-ip=127.0.0.1
				server-port=%d
				level-type=minecraft\\:flat
				generator-settings={"layers"\\:[{"block"\\:"minecraft\\:bedrock","height"\\:1}],"biome"\\:"minecraft\\:plains"}
				generate-structures=false
				white-list=false
				network-compression-threshold=-1
				view-distance=2
				simulation-distance=2
				""".formatted(freePort()));
		Files.createDirectories(folder.resolve("plugins"));
	}

	private static void delete(Path path) throws IOException {
		try (Stream<Path> files = Files.walk(path)) {
			for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
		}
	}

	private static int freePort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			return socket.getLocalPort();
		}
	}

	Path plugins() {
		return folder.resolve("plugins");
	}

	void start() throws IOException {
		String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
		process = new ProcessBuilder(java, "-Xmx1G", "-Dstdout.encoding=UTF-8", "-Dterminal.jline=false", "-Dterminal.ansi=false",
				"-jar", jar.toAbsolutePath().toString(), "--nogui")
				.directory(folder.toFile())
				.redirectErrorStream(true)
				.start();
		console = process.outputWriter(StandardCharsets.UTF_8);
		Thread.ofPlatform().daemon().start(this::readLines);
		waitFor("Done (", START_TIME);
	}

	private void readLines() {
		try (BufferedReader output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
			for (String line = output.readLine(); line != null; line = output.readLine()) {
				synchronized (lines) {
					lines.add(line);
					lines.notifyAll();
				}
			}
		} catch (IOException ignored) {
			// The server was killed.
		}
	}

	/** Runs a command and gives back everything the server said while it ran. */
	List<String> run(String command) {
		int from = size();
		send(command);
		// Commands run one after the other, so once this one shows, the other is done.
		String mark = "end of command " + ++marks;
		send("say " + mark);
		waitFor(mark);
		synchronized (lines) {
			return List.copyOf(lines.subList(from, next - 1));
		}
	}

	void send(String command) {
		try {
			console.write(command + "\n");
			console.flush();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Waits for a line with this text, and returns it. The next wait starts after it. */
	String waitFor(String text) {
		return waitFor(text, ANSWER_TIME);
	}

	private String waitFor(String text, Duration time) {
		long end = System.nanoTime() + time.toNanos();
		synchronized (lines) {
			while (true) {
				for (; next < lines.size(); next++) {
					if (lines.get(next).contains(text)) return lines.get(next++);
				}
				long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
				if (left <= 0) {
					return fail("The server never said \"" + text + "\". Its last lines:\n"
							+ String.join("\n", lines.subList(Math.max(0, lines.size() - 60), lines.size())));
				}
				try {
					lines.wait(left);
				} catch (InterruptedException e) {
					throw new IllegalStateException(e);
				}
			}
		}
	}

	private int size() {
		synchronized (lines) {
			return lines.size();
		}
	}

	/** Everything the server said since the test began. */
	List<String> allLines() {
		synchronized (lines) {
			return List.copyOf(lines);
		}
	}

	/** Stops the server like an admin would, and returns its exit code. */
	int stop() throws InterruptedException {
		send("stop");
		if (!process.waitFor(1, TimeUnit.MINUTES)) {
			kill();
			fail("The server didn't stop");
		}
		return process.exitValue();
	}

	boolean isRunning() {
		return process != null && process.isAlive();
	}

	void kill() {
		if (process != null) process.destroyForcibly();
	}

	/** Like when the power goes out. */
	void crash() throws InterruptedException {
		kill();
		process.waitFor();
	}
}
