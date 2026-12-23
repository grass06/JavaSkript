package dev.scriptjava;

import java.nio.file.Path;
import java.util.Comparator;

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
