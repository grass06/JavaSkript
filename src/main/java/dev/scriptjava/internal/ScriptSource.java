package dev.scriptjava.internal;

import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The text of a script file, and the text the compiler gets for it: the same, with the usual imports in front. They go
 * on the first line so that line numbers stay the same.
 */
public final class ScriptSource {
	/** Everything in these packages. */
	public static final List<String> WILDCARD_IMPORTS = List.of(
			"org.bukkit",
			"org.bukkit.attribute",
			"org.bukkit.block",
			"org.bukkit.command",
			"org.bukkit.enchantments",
			"org.bukkit.entity",
			"org.bukkit.event",
			"org.bukkit.event.block",
			"org.bukkit.event.command",
			"org.bukkit.event.enchantment",
			"org.bukkit.event.entity",
			"org.bukkit.event.hanging",
			"org.bukkit.event.inventory",
			"org.bukkit.event.player",
			"org.bukkit.event.raid",
			"org.bukkit.event.server",
			"org.bukkit.event.vehicle",
			"org.bukkit.event.weather",
			"org.bukkit.event.world",
			"org.bukkit.inventory",
			"org.bukkit.inventory.meta",
			"org.bukkit.persistence",
			"org.bukkit.potion",
			"org.bukkit.scoreboard",
			"org.bukkit.util",
			"io.papermc.paper.event.player",
			"com.destroystokyo.paper.event.player",
			"net.kyori.adventure.text",
			"net.kyori.adventure.text.format",
			"net.kyori.adventure.title",
			"java.time",
			"java.util",
			"java.util.concurrent",
			"java.util.function",
			"java.util.stream",
			"dev.scriptjava");

	/** Single classes: they say which one a name is when two of the packages have it, or their package has too many. */
	public static final List<String> SINGLE_IMPORTS = List.of(
			"org.bukkit.block.data.BlockData",
			"org.bukkit.event.player.PlayerRecipeBookClickEvent",
			"org.bukkit.inventory.meta.Damageable",
			"org.bukkit.util.Vector",
			"net.kyori.adventure.bossbar.BossBar",
			"java.awt.Font",
			"java.awt.Graphics2D",
			"java.awt.image.BufferedImage",
			"java.util.Comparator",
			"java.util.function.Consumer");

	/** What a script inherits, for the other classes. */
	public static final String STATIC_IMPORT = "dev.scriptjava.Script";

	private static final Pattern PACKAGE = Pattern.compile("package\\s");
	private static final Pattern IMPORT = Pattern.compile("import\\s[^;]*?([\\w$*]+)\\s*;");
	private static final Pattern TYPE = Pattern.compile("\\b(?:class|interface|enum|record)\\s+(\\w+)");

	private final String name;
	private final String addedInFront;
	private final String text;
	private final String[] lines;

	private ScriptSource(String name, String text, Set<String> own) {
		this.name = name;
		this.text = text.startsWith("\uFEFF") ? text.substring(1) : text;
		this.addedInFront = importsFor(this.text, own);
		this.lines = this.text.split("\r\n|\r|\n", -1);
	}

	/**
	 * @param name the path without ".java", like "games/Parkour"
	 * @param own classes the file can use without an import. They win from the usual imports
	 */
	public static ScriptSource of(String name, String text, Set<String> own) {
		return new ScriptSource(name, text, own);
	}

	public static boolean hasPackage(String text) {
		return PACKAGE.matcher(text).region(skipComments(text, 0), text.length()).lookingAt();
	}

	private static String importsFor(String text, Set<String> own) {
		// Imports have to come after a package line, so a file that has one brings its own.
		if (hasPackage(text)) return "";

		// Java doesn't allow importing two classes with the same name, or one with a name the script uses itself.
		Set<String> taken = TYPE.matcher(text).results().map(type -> type.group(1)).collect(Collectors.toSet());
		taken.addAll(own);
		int start = skipComments(text, 0);
		Matcher statement = IMPORT.matcher(text);
		for (int i = start; statement.region(i, text.length()).lookingAt(); i = skipComments(text, statement.end())) {
			taken.add(statement.group(1));
		}
		return Stream.of(
				WILDCARD_IMPORTS.stream().map(name -> name + ".*"),
				Stream.of("static " + STATIC_IMPORT + ".*"),
				SINGLE_IMPORTS.stream().filter(name -> !taken.contains(name.substring(name.lastIndexOf('.') + 1))))
				.flatMap(names -> names)
				.map(name -> "import " + name + "; ")
				.collect(Collectors.joining());
	}

	/** The next place at or after this one that has code. */
	private static int skipComments(String text, int from) {
		int i = from;
		while (i < text.length()) {
			if (Character.isWhitespace(text.charAt(i))) i++;
			else if (text.startsWith("//", i)) i = endOf("\n", text, i);
			else if (text.startsWith("/*", i)) i = endOf("*/", text, i + 2);
			else break;
		}
		return i;
	}

	private static int endOf(String what, String text, int from) {
		int start = text.indexOf(what, from);
		return start < 0 ? text.length() : start + what.length();
	}

	/** With its folders, like "games/Parkour.java". */
	public String fileName() {
		return name + ".java";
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
