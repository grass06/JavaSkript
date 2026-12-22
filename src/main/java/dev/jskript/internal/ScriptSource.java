package dev.jskript.internal;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The text of a script file, and the text the compiler gets for it: the same, with the usual imports in front. They go
 * on the first line so that line numbers stay the same.
 */
public final class ScriptSource {
	public static final List<String> WILDCARD_IMPORTS = List.of(
			"org.bukkit",
			"org.bukkit.block",
			"org.bukkit.command",
			"org.bukkit.entity",
			"org.bukkit.event",
			"org.bukkit.event.block",
			"org.bukkit.event.entity",
			"org.bukkit.event.inventory",
			"org.bukkit.event.player",
			"org.bukkit.event.server",
			"org.bukkit.event.world",
			"org.bukkit.inventory",
			"org.bukkit.potion",
			"net.kyori.adventure.text",
			"dev.jskript");

	/** Imported one by one: java.util has its own Vector, and org.bukkit.util its own Consumer. */
	public static final List<String> SINGLE_IMPORTS = List.of(
			"org.bukkit.util.BlockVector",
			"org.bukkit.util.BoundingBox",
			"org.bukkit.util.RayTraceResult",
			"org.bukkit.util.Vector",
			"java.util.ArrayDeque",
			"java.util.ArrayList",
			"java.util.Arrays",
			"java.util.Collection",
			"java.util.Collections",
			"java.util.Deque",
			"java.util.HashMap",
			"java.util.HashSet",
			"java.util.Iterator",
			"java.util.LinkedHashMap",
			"java.util.List",
			"java.util.Map",
			"java.util.Objects",
			"java.util.Optional",
			"java.util.Random",
			"java.util.Set",
			"java.util.TreeMap",
			"java.util.UUID");

	private static final String IMPORTS = Stream
			.concat(WILDCARD_IMPORTS.stream().map(name -> name + ".*"), SINGLE_IMPORTS.stream())
			.map(name -> "import " + name + "; ")
			.collect(Collectors.joining());

	private final String name;
	private final String addedInFront;
	private final String text;
	private final String[] lines;

	private ScriptSource(String name, String text) {
		this.name = name;
		this.text = text.startsWith("\uFEFF") ? text.substring(1) : text;
		this.addedInFront = hasPackage(this.text) ? "" : IMPORTS;
		this.lines = this.text.split("\r\n|\r|\n", -1);
	}

	/** @param name the script's name: its path in the scripts folder without ".java", like "games/Parkour" */
	public static ScriptSource of(String name, String text) {
		return new ScriptSource(name, text);
	}

	/** Imports have to come after a package line, so a file that has one brings its own. */
	private static boolean hasPackage(String text) {
		int i = 0;
		while (i < text.length()) {
			if (Character.isWhitespace(text.charAt(i))) {
				i++;
			} else if (text.startsWith("//", i)) {
				i = endOf("\n", text, i);
			} else if (text.startsWith("/*", i)) {
				i = endOf("*/", text, i + 2);
			} else {
				int end = i + "package".length();
				return text.startsWith("package", i) && end < text.length() && Character.isWhitespace(text.charAt(end));
			}
		}
		return false;
	}

	private static int endOf(String what, String text, int from) {
		int start = text.indexOf(what, from);
		return start < 0 ? text.length() : start + what.length();
	}

	public String name() {
		return name;
	}

	/** The name its class should have. */
	public String className() {
		return name.substring(name.lastIndexOf('/') + 1);
	}

	public String fileName() {
		return className() + ".java";
	}

	public String compiledText() {
		return addedInFront + text;
	}

	/** The column in the file, counted from 1, of a position in the compiled text. A tab counts as one character. */
	public int columnAt(int position) {
		int inFile = Math.max(0, position - addedInFront.length());
		int before = Math.max(text.lastIndexOf('\n', inFile - 1), text.lastIndexOf('\r', inFile - 1));
		return inFile - before;
	}

	/** A line of the file, counted from 1. Empty when there's no such line. */
	public String line(int line) {
		return line >= 1 && line <= lines.length ? lines[line - 1] : "";
	}
}
