package dev.scriptjava;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A command of a script. Chain its options: {@code command("spawn", ...).aliases("hub").permission("my.spawn")}. */
public final class ScriptCommand {
	final String name;
	/** What has to follow after the name, or null when anything can. */
	final CommandPattern pattern;
	final boolean onlyPlayers;
	final CommandCallback callback;
	final List<String> aliases = new ArrayList<>();
	String permission;
	/** In ticks, 0 for none. */
	long cooldown;
	String description = "";
	String usage;
	TabCallback tabCallback;

	/** @param text the name, or the name and a {@link CommandPattern}: "pay &lt;player&gt; &lt;amount&gt;" */
	ScriptCommand(String text, boolean onlyPlayers, CommandCallback callback) {
		String[] parts = text.strip().split("\\s+", 2);
		name = cleanName(parts[0]);
		pattern = parts.length == 1 ? null : parse(text, parts[1]);
		this.onlyPlayers = onlyPlayers;
		this.callback = callback;
		usage = "/" + name + (pattern == null ? "" : " " + pattern.usage());
	}

	private static CommandPattern parse(String text, String pattern) {
		try {
			return CommandPattern.parse(pattern);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Can't read \"" + text + "\": " + e.getMessage());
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
