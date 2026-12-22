package dev.jskript;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The scripts in the README. They have to work when someone copies them. */
public final class Examples {
	private static final Pattern CODE_BLOCK = Pattern.compile("(?ms)^( *)```java\n(.*?)^ *```$");
	private static final Pattern NAME = Pattern.compile("public class (\\w+) extends Script");

	private Examples() {}

	/** Their code, by the name their file should have. */
	public static Map<String, String> all() throws IOException {
		Map<String, String> scripts = new LinkedHashMap<>();
		for (MatchResult block : CODE_BLOCK.matcher(Files.readString(Path.of("README.md"))).results().toList()) {
			// Code that belongs to a step in a list is indented along with it.
			add(scripts, block.group(2).replaceAll("(?m)^" + block.group(1), ""));
		}
		return scripts;
	}

	private static void add(Map<String, String> scripts, String code) {
		Matcher name = NAME.matcher(code);
		if (!name.find()) throw new IllegalStateException("Not a whole script:\n" + code);
		if (scripts.put(name.group(1), code) != null) throw new IllegalStateException("Two examples are called " + name.group(1));
	}
}
