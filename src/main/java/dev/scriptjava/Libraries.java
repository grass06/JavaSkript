package dev.scriptjava;

import dev.scriptjava.SourceFolder.Stamp;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.stream.Stream;

/** The jars that an admin added for scripts: files in a folder, and names of libraries that everyone can download. */
final class Libraries {
	interface Downloads {
		/** @return the jars of all these libraries, and of what they need themselves */
		List<Path> get(List<String> names) throws Exception;
	}

	private final Path folder;
	private final Supplier<List<String>> names;
	private final Downloads downloads;
	private final Platform platform;

	Libraries(Path folder, Supplier<List<String>> names, Downloads downloads, Platform platform) {
		this.folder = folder;
		this.names = names;
		this.downloads = downloads;
		this.platform = platform;
	}

	/** The jars that work, and how they are now. For the others the console says why they don't. This can take a while. */
	Map<Path, Stamp> find() {
		List<Path> jars = new ArrayList<>(inFolder());
		jars.addAll(downloaded());
		Map<Path, Stamp> found = new LinkedHashMap<>();
		for (Path jar : jars) {
			// The compiler would say it for every script.
			try (JarFile _ = new JarFile(jar.toFile())) {
				found.put(jar.toAbsolutePath(), SourceFolder.stamp(jar));
			} catch (IOException e) {
				warn("Scripts can't use " + jar.getFileName() + " (" + e.getMessage() + ").");
			}
		}
		return found;
	}

	private List<Path> inFolder() {
		if (Files.notExists(folder)) return List.of();
		try (Stream<Path> files = Files.walk(folder, FileVisitOption.FOLLOW_LINKS)) {
			return files.filter(file -> file.toString().endsWith(".jar") && Files.isRegularFile(file)).sorted().toList();
		} catch (IOException | UncheckedIOException e) {
			warn("Can't look into " + folder + " (" + e.getMessage() + ").");
			return List.of();
		}
	}

	private List<Path> downloaded() {
		List<String> all = names.get();
		if (all.isEmpty()) return List.of();
		try {
			// Together, because two of them can need the same one.
			return downloads.get(all);
		} catch (Exception e) {
			List<Path> jars = new ArrayList<>();
			for (String name : all) {
				try {
					jars.addAll(downloads.get(List.of(name)));
				} catch (Exception reason) {
					warn("Can't get the library " + name + " (" + reason.getMessage() + ").");
				}
			}
			return jars.stream().distinct().toList();
		}
	}

	private void warn(String text) {
		platform.log(Level.WARNING, text, null);
	}
}
