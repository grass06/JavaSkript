package dev.scriptjava;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * What comes after a command: {@code set <name> <price:1..64> [reason...]}. What's in [ ] can be left out, and what isn't
 * in anything has to be typed like that.
 */
final class CommandPattern {
	private static final Pattern PARTS = Pattern.compile("<([^<>]*)>|\\[([^\\[\\]]*)]|(\\S+)");
	private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}_' -]+");

	/**
	 * @param shown how players see it, like {@code <price>}
	 * @param type null for a word that has to be typed like that
	 */
	record Part(String name, String shown, ArgumentType type, boolean optional) {
		boolean isWord() {
			return type == null;
		}
	}

	final List<Part> parts;

	private CommandPattern(List<Part> parts) {
		this.parts = parts;
	}

	/**
	 * @param byName whether the script gets the arguments by their names. Then no two can have the same
	 * @throws IllegalArgumentException when there's a mistake in it, and the message explains it
	 */
	static CommandPattern parse(String text, boolean byName) {
		List<Part> parts = new ArrayList<>();
		for (MatchResult found : PARTS.matcher(text).results().toList()) {
			Part part = found.group(1) != null ? argument(found.group(1), '<', '>', byName)
					: found.group(2) != null ? argument(found.group(2), '[', ']', byName) : word(found.group(3));
			if (!parts.isEmpty()) {
				if (parts.getLast().type == ArgumentType.TEXT) throw new IllegalArgumentException("Only the last one can have ... in it.");
				if (parts.getLast().optional && !part.optional) throw new IllegalArgumentException("What's in [ ] has to come last.");
			}
			if (byName && !part.isWord() && parts.stream().anyMatch(other -> !other.isWord() && other.name.equals(part.name))) {
				throw new IllegalArgumentException("There are two called '" + part.name + "'. Give one another name, like <other:player>.");
			}
			parts.add(part);
		}
		return new CommandPattern(List.copyOf(parts));
	}

	private static Part word(String text) {
		if (text.startsWith("<")) throw new IllegalArgumentException("The < has no >.");
		if (text.startsWith("[")) throw new IllegalArgumentException("The [ has no ].");
		if (!text.matches("[^<>\\[\\]]+")) throw new IllegalArgumentException("Put a space before the < or [ in '" + text + "'.");
		return new Part(text, text, null, false);
	}

	private static Part argument(String inside, char open, char close, boolean byName) {
		String text = inside.strip();
		// Skript writes [<player>].
		if (text.startsWith("<") && text.endsWith(">")) text = text.substring(1, text.length() - 1).strip();
		if (text.isEmpty()) throw new IllegalArgumentException("There's nothing between " + open + " and " + close + ".");

		boolean rest = text.endsWith("...");
		if (rest) text = text.substring(0, text.length() - 3).strip();
		int colon = text.indexOf(':');
		String typeName = text.substring(colon + 1).strip();
		ArgumentType type = ArgumentType.of(typeName, byName);
		if (type == null && colon >= 0) throw notAType(typeName, byName);
		if (type != null && rest) throw new IllegalArgumentException("Only a name without a type can have ... in it.");

		String name = colon >= 0 ? text.substring(0, colon).strip() : text;
		if ((type == null || colon >= 0) && !NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("'" + name + "' can't be a name. Use letters, numbers and spaces.");
		}
		// The choices say more than a name for them.
		String shown = type instanceof ArgumentType.Choice ? typeName : name + (rest ? "..." : "");
		if (type == null) type = rest ? ArgumentType.TEXT : ArgumentType.WORD;
		return new Part(name, open + shown + close, type, open == '[');
	}

	private static IllegalArgumentException notAType(String name, boolean byName) {
		if (!byName && ArgumentType.onlyByName(name) != null) {
			return new IllegalArgumentException("'" + name + "' only works with the arguments in their own quotes, like"
					+ " command(\"name\", \"<" + name + ">\", (sender, args) -> ...).");
		}
		return new IllegalArgumentException("'" + name + "' isn't a type. " + ArgumentType.allTypes(byName));
	}

	/** Without the words. */
	List<Part> arguments() {
		return parts.stream().filter(part -> !part.isWord()).toList();
	}

	/** How it's shown to players, without the types. */
	String usage() {
		return parts.stream().map(Part::shown).collect(Collectors.joining(" "));
	}
}
