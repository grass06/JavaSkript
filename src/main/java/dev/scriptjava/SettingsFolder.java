package dev.scriptjava;

import dev.scriptjava.SourceFolder.Stamp;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The folder with the settings of all scripts. It can tell which files someone changed since scripts read them. */
final class SettingsFolder {
	private static final Stamp NO_FILE = new Stamp(FileTime.fromMillis(0), -1);

	private final Path path;
	/** By the name of the script. */
	private final Map<String, Stamp> read = new ConcurrentHashMap<>();

	SettingsFolder(Path path) {
		this.path = path;
	}

	/** Reads them again when the script asks for one. */
	ScriptSettings of(String script) {
		return new ScriptSettings(this, script);
	}

	Path file(String script) {
		return path.resolve(script + ".yml");
	}

	/** An empty text when there's no file. */
	String read(String script) throws IOException {
		// The stamp goes first: when someone saves the file right now, it still counts as saved later.
		read.put(script, stamp(script));
		return text(script);
	}

	private String text(String script) throws IOException {
		return Files.exists(file(script)) ? Files.readString(file(script)) : "";
	}

	/** @param old what was in the file. When someone changed it in the meantime, that stays */
	void write(String script, String old, String text) throws IOException {
		if (!text(script).equals(old)) return;
		Files.createDirectories(file(script).getParent());
		Files.writeString(file(script), text);
		read.put(script, stamp(script));
	}

	private Stamp stamp(String script) throws IOException {
		try {
			return SourceFolder.stamp(file(script));
		} catch (NoSuchFileException e) {
			return NO_FILE;
		}
	}

	/** How the files that scripts have read are now. */
	Map<String, Stamp> look() throws IOException {
		Map<String, Stamp> stamps = new HashMap<>();
		for (String script : read.keySet()) stamps.put(script, stamp(script));
		return stamps;
	}

	boolean isUpToDate(Map<String, Stamp> now) {
		return changed(now).isEmpty();
	}

	private List<String> changed(Map<String, Stamp> now) {
		return now.keySet().stream().filter(script -> !now.get(script).equals(read.get(script))).sorted().toList();
	}

	/** The scripts whose settings were changed or deleted since they were read. It only says so once. */
	List<String> takeChanged(Map<String, Stamp> now) {
		List<String> changed = changed(now);
		changed.forEach(script -> read.put(script, now.get(script)));
		return changed;
	}
}
