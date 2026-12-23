package dev.javaskript;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A command of a script. Chain its options: {@code command("spawn", ...).aliases("hub").permission("my.spawn")}. */
public final class ScriptCommand {
	final String name;
	final CommandCallback callback;
	final List<String> aliases = new ArrayList<>();
	String permission;
	String description = "";
	String usage;
	TabCallback tabCallback;

	ScriptCommand(String name, CommandCallback callback) {
		this.name = cleanName(name);
		this.callback = callback;
		usage = "/" + this.name;
	}

	/** Command names are one lowercase word. Skript writes them with a slash, so that's fine too. */
	static String cleanName(String name) {
		String clean = name.startsWith("/") ? name.substring(1) : name;
		if (!clean.matches("\\S+")) {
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

	/** What the command does, for /help. */
	public ScriptCommand description(String description) {
		this.description = description;
		return this;
	}

	/** What to type, for /help, like "/pay &lt;player&gt; &lt;amount&gt;". */
	public ScriptCommand usage(String usage) {
		this.usage = usage;
		return this;
	}

	/** Suggests what to type next. Without this, the names of online players are suggested. */
	public ScriptCommand tabComplete(TabCallback callback) {
		tabCallback = callback;
		return this;
	}
}
