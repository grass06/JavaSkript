package dev.scriptjava;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * A file in the scripts folder or the shared folder. A name that starts with - turns a file off, or everything in a
 * folder.
 *
 * @param name the path in that folder without ".java" and without the - of the file itself, like "games/Parkour"
 */
record ScriptFile(String name, Path path, boolean enabled) {
	static final String EXTENSION = ".java";
	static final Comparator<ScriptFile> BY_NAME =
			Comparator.comparing(ScriptFile::name, String.CASE_INSENSITIVE_ORDER).thenComparing(ScriptFile::name);

	static ScriptFile of(Path folder, Path file) {
		String path = folder.relativize(file).toString().replace('\\', '/');
		int start = path.lastIndexOf('/') + 1;
		String fileName = path.substring(start, path.length() - EXTENSION.length());
		String name = path.substring(0, start) + fileName.replaceFirst("^-+", "");
		return new ScriptFile(name, file, !path.startsWith("-") && !path.contains("/-"));
	}

	/** Every file in a folder and in the folders in it, also the disabled ones, sorted by name. */
	static List<ScriptFile> in(Path folder) {
		if (Files.notExists(folder)) return List.of();
		try (Stream<Path> files = Files.walk(folder, FileVisitOption.FOLLOW_LINKS)) {
			return files.filter(file -> file.toString().endsWith(EXTENSION) && Files.isRegularFile(file))
					.map(file -> of(folder, file))
					.sorted(BY_NAME)
					.toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The name without folders. The class should have it too. */
	String shortName() {
		return name.substring(name.lastIndexOf('/') + 1);
	}

	/** Whether someone who types this can mean this file: its name, or without the folder. Case doesn't matter. */
	boolean isCalled(String typedName) {
		return name.equalsIgnoreCase(typedName) || shortName().equalsIgnoreCase(typedName);
	}

	/** The folder that turns this file off, or null. */
	String disabledFolder() {
		String[] parts = name.split("/");
		for (int i = 0; i < parts.length - 1; i++) {
			if (parts[i].startsWith("-")) return parts[i];
		}
		return null;
	}
}
