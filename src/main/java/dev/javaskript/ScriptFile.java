package dev.javaskript;

import java.nio.file.Path;

/**
 * A file in the scripts folder. A name that starts with - turns a file off, or everything in a folder.
 *
 * @param name the path in the scripts folder without ".java" and without the - of the file itself, like "games/Parkour"
 */
record ScriptFile(String name, Path path, boolean enabled) {
	static final String EXTENSION = ".java";

	static ScriptFile of(Path scriptsFolder, Path file) {
		String path = scriptsFolder.relativize(file).toString().replace('\\', '/');
		int start = path.lastIndexOf('/') + 1;
		String fileName = path.substring(start, path.length() - EXTENSION.length());
		String name = path.substring(0, start) + fileName.replaceFirst("^-+", "");
		return new ScriptFile(name, file, !path.startsWith("-") && !path.contains("/-"));
	}

	/** The name without folders. The class should have it too. */
	String shortName() {
		return name.substring(name.lastIndexOf('/') + 1);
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
