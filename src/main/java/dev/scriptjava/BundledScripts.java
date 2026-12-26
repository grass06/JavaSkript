package dev.scriptjava;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.SequencedMap;

/** The scripts that come with script.java: the whole ones of the docs. The build puts them in the jar. */
final class BundledScripts {
	private static final String FOLDER = "/example/";

	private BundledScripts() {}

	/** What each of them is for, by their names. */
	static SequencedMap<String, String> all() {
		SequencedMap<String, String> all = new LinkedHashMap<>();
		read("list.txt").lines().map(line -> line.split("\t", 2)).forEach(parts -> all.put(parts[0], parts[1]));
		return all;
	}

	static String code(String name) {
		return read(name + ScriptFile.EXTENSION);
	}

	/** Something small to start with. */
	static String newScript(String className) {
		return """
				public class %s extends Script {
					@Override
					public void load() {
						playerCommand("%s", (player, args) -> {
							send(player, "<green>It works!");
						});
					}
				}
				""".formatted(className, className.toLowerCase(Locale.ROOT));
	}

	private static String read(String name) {
		try (InputStream file = BundledScripts.class.getResourceAsStream(FOLDER + name)) {
			return new String(file.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
