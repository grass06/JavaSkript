package dev.scriptjava;

import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A file that someone can change in the game.
 *
 * @param name how to ask for it, like "Shop", "shared/Money", "settings/Shop" or "config.yml"
 * @param fileName like "Shop.java"
 * @param script what loads again when it's saved, like "Shop" or "shared/Money". Null when nothing does
 */
record Editable(String name, String fileName, Path path, String script) {
	boolean isYaml() {
		return fileName.endsWith(".yml");
	}

	/** Whether a message is about this file. */
	boolean isIn(String message) {
		return message.contains(fileName);
	}

	/** Which line of this file a message is about, or 0. */
	int lineIn(String message) {
		Matcher line = Pattern.compile(Pattern.quote(fileName) + " line (\\d+)").matcher(message);
		return line.find() ? Integer.parseInt(line.group(1)) : 0;
	}
}
