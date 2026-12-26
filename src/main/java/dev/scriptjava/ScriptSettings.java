package dev.scriptjava;

import dev.scriptjava.internal.PlainData;
import dev.scriptjava.internal.SettingsText;
import dev.scriptjava.internal.TypedValue;
import java.io.IOException;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.error.YAMLException;

/** The settings of one script. It keeps what was in their file when the script asked for the first one. */
final class ScriptSettings {
	private static final Pattern NAME = Pattern.compile("\\w[\\w -]*(\\.\\w[\\w -]*)*");

	/** Null when there's no file for them. */
	private final SettingsFolder folder;
	private final String script;
	private String inFile;
	/** The same with the new ones, or null as long as nobody asked for one. */
	private SettingsText settings;

	ScriptSettings(SettingsFolder folder, String script) {
		this.folder = folder;
		this.script = script;
	}

	/** For code that has no file, so it only has the usual ones. */
	static ScriptSettings none() {
		return new ScriptSettings(null, "");
	}

	/** @param usual what it is as long as nobody changes it. It also says which type it has */
	@SuppressWarnings("unchecked")
	synchronized <T> T get(String name, T usual, String... comment) {
		if (!NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("'" + name
					+ "' can't be the name of a setting. Use letters, numbers, spaces and -, and a dot for a part in a part.");
		}
		if (usual == null) throw new IllegalArgumentException("Say what '" + name + "' is as long as nobody changes it.");
		Object plain = plain(usual);
		if (folder == null) return usual;
		if (settings == null) read();
		Object written = settings.get(name);
		if (written != null) return (T) TypedValue.ofSetting(name, fileName()).toTypeOf(usual, written);
		if (!settings.has(name)) settings.add(name, plain, comment);
		return usual;
	}

	private static Object plain(Object value) {
		try {
			return PlainData.of(value, "");
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("A setting can't be a " + value.getClass().getSimpleName() + ". It can be a number, text,"
					+ " true/false, an enum, a time, a record, or a list or map of those.");
		}
	}

	private void read() {
		try {
			String text = folder.read(script);
			settings = new SettingsText(!text.isBlank() ? text
					: "# The settings of " + script + ScriptFile.EXTENSION + ". When you save this file, the script loads again.\n");
			inFile = text;
		} catch (IOException | YAMLException e) {
			throw new IllegalStateException(fileName() + " can't be read (" + Variables.reason(e) + ").");
		}
	}

	private String fileName() {
		return "settings/" + script + ".yml";
	}

	/** Writes the ones that weren't in the file yet. */
	synchronized void save() throws IOException {
		if (settings == null || settings.toString().equals(inFile)) return;
		String text = settings.toString();
		folder.write(script, inFile, text);
		inFile = text;
	}
}
