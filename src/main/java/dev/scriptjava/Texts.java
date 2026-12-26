package dev.scriptjava;

import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/** What players read from script.java itself. Every server can write it in its own language, see {@link TextsFile}. */
enum Texts {
	NO_PERMISSION("commands", "You don't have permission to use <command>."),
	ONLY_PLAYERS("commands", "Only players can use <command>."),
	COOLDOWN("commands", "You can use <command> again in <time>."),
	USAGE("commands", "Use <command>."),
	WENT_WRONG("commands", "Something went wrong with <command>."),

	NOT_ONLINE("arguments", "<word> isn't online."),
	NEVER_HERE("arguments", "Nobody called <word> was here yet."),
	NO_NUMBER("arguments", "<word> isn't a number."),
	NO_WHOLE_NUMBER("arguments", "<word> isn't a whole number."),
	TOO_LOW("arguments", "<word> is too low, the lowest is <lowest>."),
	TOO_HIGH("arguments", "<word> is too high, the highest is <highest>."),
	NO_CHOICE("arguments", "<word> isn't <choices>."),
	NO_WORLD("arguments", "There's no world called <word>."),
	NO_ITEM("arguments", "<word> isn't an item."),
	NO_TIME("arguments", "Write a time like 10s, 5m, 2h or 1d."),
	NO_DIRECTION("arguments", "Write three numbers, like 0,10,0."),

	STAND_STILL("waiting", "<yellow>Don't move for <time>."),
	MOVED("waiting", "<red>You moved."),
	HURT("waiting", "<red>You got hurt."),

	JOINED("games", "<gray><player> is in <game> (<count>/<most>)."),
	LEFT("games", "<gray><player> left <game> (<count>/<most>)."),
	STARTS_IN("games", "<yellow><game> starts in <time>."),
	TOO_FEW("games", "<red>There aren't enough players for <game> any more."),
	FULL("games", "<red><game> is full."),
	RUNNING("games", "<red><game> is running already. Wait until it's over."),
	ALREADY_IN("games", "<red>You're in <game> already."),

	QUESTION("pack", "It has the pictures and sounds of this server."),

	DAY("times", "day"),
	DAYS("times", "days"),
	HOUR("times", "hour"),
	HOURS("times", "hours"),
	MINUTE("times", "minute"),
	MINUTES("times", "minutes"),
	SECOND("times", "second"),
	SECONDS("times", "seconds"),
	AND("times", "and"),
	OR("times", "or");

	/** Its name in the file, like "commands.no-permission". */
	final String path;
	final String usual;
	private volatile String text;

	Texts(String part, String usual) {
		this.path = part + "." + name().toLowerCase(Locale.ROOT).replace('_', '-');
		this.usual = usual;
		text = usual;
	}

	void change(String text) {
		this.text = text;
	}

	/** @param replaced a name in the text and what's there instead, then the next ones: {@code "command", "/home"} */
	Component with(String... replaced) {
		TagResolver.Builder names = TagResolver.builder();
		for (int i = 0; i < replaced.length; i += 2) names.resolver(Placeholder.unparsed(replaced[i], replaced[i + 1]));
		return MiniMessage.miniMessage().deserialize(text, names.build());
	}

	/** Only for the ones that are a single word. */
	String word() {
		return text;
	}
}
