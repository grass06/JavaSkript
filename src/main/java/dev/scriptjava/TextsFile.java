package dev.scriptjava;

import dev.scriptjava.SourceFolder.Stamp;
import dev.scriptjava.internal.SettingsText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;
import org.yaml.snakeyaml.error.YAMLException;

/** The file with the {@link Texts}. */
final class TextsFile {
	private static final String START = """
			# What players read from script.java itself. You can write it in your own language,
			# and give it colors like <gold>. It counts as soon as you save this file.
			# <command>, <word> and so on turn into something else, so keep those.
			""";

	private final Path path;
	private final Consumer<String> log;
	/** How the file was when it was read. Null when there was none. */
	private Stamp read;
	private Stamp lastLook;

	TextsFile(Path path, Consumer<String> log) {
		this.path = path;
		this.log = log;
	}

	/**
	 * Reads it, and writes the ones that aren't in there yet.
	 *
	 * @return false when that doesn't work. Then the ones from before stay
	 */
	synchronized boolean read() {
		try {
			read = stamp();
			String old = read == null ? "" : Files.readString(path);
			SettingsText file = new SettingsText(old.isBlank() ? START : old);
			for (Texts text : Texts.values()) {
				Object written = file.get(text.path);
				text.change(written instanceof String own ? own : text.usual);
				if (!file.has(text.path)) file.add(text.path, text.usual);
			}
			if (!file.toString().equals(old)) {
				Files.writeString(path, file.toString());
				read = stamp();
			}
			return true;
		} catch (IOException | YAMLException e) {
			log.accept(path.getFileName() + " can't be read (" + Variables.reason(e) + ").");
			return false;
		}
	}

	/** Reads it again after someone saved it. Call this every now and then. */
	synchronized void lookForChanges() {
		try {
			Stamp now = stamp();
			boolean settled = Objects.equals(now, lastLook);
			lastLook = now;
			if (!settled || Objects.equals(now, read)) return;
		} catch (IOException e) {
			// The next look may work again.
			return;
		}
		if (read()) log.accept("Read " + path.getFileName() + " again.");
	}

	private Stamp stamp() throws IOException {
		try {
			return SourceFolder.stamp(path);
		} catch (NoSuchFileException e) {
			return null;
		}
	}
}
