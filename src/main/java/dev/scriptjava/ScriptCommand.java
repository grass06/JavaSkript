package dev.scriptjava;

import dev.scriptjava.CommandPattern.Part;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** A command of a script. Chain its options: {@code command("spawn", ...).aliases("hub").permission("my.spawn")}. */
public final class ScriptCommand {
	/** What a command does. Scripts get what was typed as words, or by the names of the arguments. */
	@FunctionalInterface
	interface Code {
		/** @param sender a player when it's a command for players */
		void run(CommandSender sender, String[] words, Args args) throws Exception;
	}

	final String name;
	/** What has to follow after the name, or null when anything can. */
	final CommandPattern pattern;
	final boolean onlyPlayers;
	final Code code;
	final List<String> aliases = new ArrayList<>();
	String permission;
	/** In ticks, 0 for none. */
	long cooldown;
	String description = "";
	String usage;
	TabCallback tabCallback;

	private ScriptCommand(String name, CommandPattern pattern, boolean onlyPlayers, Code code) {
		this.name = name;
		this.pattern = pattern;
		this.onlyPlayers = onlyPlayers;
		this.code = code;
		usage = ("/" + name + " " + (pattern == null ? "" : pattern.usage())).strip();
	}

	/** @param text the name, or the name and a {@link CommandPattern}: "pay &lt;player&gt; &lt;amount&gt;" */
	static ScriptCommand withWords(String text, CommandCallback code) {
		return of(text, false, false, (sender, words, _) -> code.run(sender, words));
	}

	/** @param text the name, or the name and a {@link CommandPattern}: "pay &lt;player&gt; &lt;amount&gt;" */
	static ScriptCommand withWords(String text, PlayerCommandCallback code) {
		return of(text, true, false, (player, words, _) -> code.run((Player) player, words));
	}

	static ScriptCommand withArgs(String name, String pattern, ArgsCallback code) {
		return of(name + " " + pattern, false, true, (sender, _, args) -> code.run(sender, args));
	}

	static ScriptCommand withArgs(String name, String pattern, PlayerArgsCallback code) {
		return of(name + " " + pattern, true, true, (player, _, args) -> code.run((Player) player, args));
	}

	private static ScriptCommand of(String text, boolean onlyPlayers, boolean byName, Code code) {
		String[] parts = text.strip().split("\\s+", 2);
		String name = cleanName(parts[0]);
		if (parts.length == 1 && !byName) return new ScriptCommand(name, null, onlyPlayers, code);
		try {
			CommandPattern pattern = CommandPattern.parse(parts.length == 1 ? "" : parts[1], byName);
			return new ScriptCommand(name, pattern, onlyPlayers, code);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Can't read \"" + text.strip() + "\": " + e.getMessage());
		}
	}

	/** Command names are one lowercase word. Skript writes them with a slash, so that's fine too. */
	static String cleanName(String name) {
		String clean = name.startsWith("/") ? name.substring(1) : name;
		if (!clean.matches("[^\\s<\\[]+")) {
			throw new IllegalArgumentException("'" + name + "' can't be a command name. Use one word, like \"spawn\".");
		}
		return clean.toLowerCase(Locale.ROOT);
	}

	/** "/Kit  daily" is "kit daily": the name, and the words that always follow it. */
	static String cleanFullName(String text) {
		String[] words = text.strip().split("\\s+");
		return Stream.concat(Stream.of(cleanName(words[0])), Stream.of(words).skip(1)).collect(Collectors.joining(" "));
	}

	/** The name, and the words that always follow it. */
	String fullName() {
		Stream<String> words = parts().stream().filter(Part::isWord).map(Part::name);
		return Stream.concat(Stream.of(name), words).collect(Collectors.joining(" "));
	}

	List<Part> parts() {
		return pattern == null ? List.of() : pattern.parts;
	}

	/** Other names for the same command. */
	public ScriptCommand aliases(String... names) {
		for (String name : names) aliases.add(cleanName(name));
		return this;
	}

	/** Only lets people with this permission use the command. */
	public ScriptCommand permission(String permission) {
		this.permission = permission;
		return this;
	}

	/** How long players have to wait until they can use it again: {@code cooldown(seconds(30))}. The console never waits. */
	public ScriptCommand cooldown(long ticks) {
		cooldown = ticks;
		return this;
	}

	/** What the command does, for /help. */
	public ScriptCommand description(String description) {
		this.description = description;
		return this;
	}

	/** What to type, like "/pay &lt;player&gt; &lt;amount&gt;". Only needed when it should say something else than the name does. */
	public ScriptCommand usage(String usage) {
		this.usage = usage;
		return this;
	}

	/**
	 * Suggests what to type next. It isn't asked where the name of the command already says what fits, like with
	 * "&lt;player&gt;". Commands without that and without this suggest the names of online players.
	 */
	public ScriptCommand tabComplete(TabCallback callback) {
		tabCallback = callback;
		return this;
	}
}
