package dev.scriptjava;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.bukkit.command.CommandSender;

/** What comes after a command: {@code <player> <price:1..64> [reason...]}. What's in [ ] can be left out. */
final class CommandPattern {
	private static final Pattern PARTS = Pattern.compile("<([^<>]*)>|\\[([^\\[\\]]*)]|(\\S+)");
	private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}_' -]+");

	/**
	 * @param shown how players see it, like {@code <price>}
	 * @param rest whether it's everything that's left of the line
	 */
	private record Argument(String shown, ArgumentType type, boolean optional, boolean rest) {}

	private final List<Argument> arguments;

	private CommandPattern(List<Argument> arguments) {
		this.arguments = arguments;
	}

	/** @throws IllegalArgumentException when there's a mistake in it, and the message explains it */
	static CommandPattern parse(String text) {
		List<Argument> arguments = new ArrayList<>();
		for (MatchResult part : PARTS.matcher(text).results().toList()) {
			String other = part.group(3);
			if (other != null) throw notInBrackets(other);
			Argument argument = part.group(1) != null ? argument(part.group(1), '<', '>') : argument(part.group(2), '[', ']');
			if (!arguments.isEmpty()) {
				if (arguments.getLast().rest) throw new IllegalArgumentException("Only the last one can have ... in it.");
				if (arguments.getLast().optional && !argument.optional) {
					throw new IllegalArgumentException("What's in [ ] has to come last.");
				}
			}
			arguments.add(argument);
		}
		return new CommandPattern(arguments);
	}

	private static IllegalArgumentException notInBrackets(String text) {
		return new IllegalArgumentException(switch (text.charAt(0)) {
			case '<' -> "The < has no >.";
			case '[' -> "The [ has no ].";
			default -> "Put < > or [ ] around '" + text + "'.";
		});
	}

	private static Argument argument(String inside, char open, char close) {
		String text = inside.strip();
		// Skript writes [<player>].
		if (text.startsWith("<") && text.endsWith(">")) text = text.substring(1, text.length() - 1).strip();
		if (text.isEmpty()) throw new IllegalArgumentException("There's nothing between " + open + " and " + close + ".");

		boolean rest = text.endsWith("...");
		if (rest) text = text.substring(0, text.length() - 3).strip();
		int colon = text.indexOf(':');
		String typeName = text.substring(colon + 1).strip();
		ArgumentType type = ArgumentType.of(typeName);
		if (type == null && colon >= 0) throw new IllegalArgumentException("'" + typeName + "' isn't a type. " + ArgumentType.ALL);
		if (type != null && rest) throw new IllegalArgumentException("Only a name without a type can have ... in it.");

		String name = colon >= 0 ? text.substring(0, colon).strip() : text;
		if ((type == null || colon >= 0) && !NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("'" + name + "' can't be a name. Use letters, numbers and spaces.");
		}
		// The choices say more than a name for them.
		String shown = type instanceof ArgumentType.Choice ? typeName : name + (rest ? "..." : "");
		return new Argument(open + shown + close, type == null ? ArgumentType.WORD : type, open == '[', rest);
	}

	/** How it's shown to players, without the types. */
	String usage() {
		return arguments.stream().map(Argument::shown).collect(Collectors.joining(" "));
	}

	/**
	 * Checks what someone typed after the command.
	 *
	 * @param help says what they should have typed
	 * @return the arguments how the script gets them, without the optional ones that are missing
	 */
	String[] check(String[] words, String help, CommandSender sender, Platform platform) throws Refusal {
		List<String> args = new ArrayList<>();
		int next = nextWord(words, 0);
		for (Argument argument : arguments) {
			if (next == words.length) {
				if (argument.optional) break;
				throw new Refusal(help);
			}
			if (argument.rest) {
				args.add(String.join(" ", Arrays.copyOfRange(words, next, words.length)));
				next = words.length;
				break;
			}
			try {
				args.add(argument.type.read(words[next], sender, platform));
			} catch (Refusal refusal) {
				throw new Refusal(refusal.getMessage() + " " + help);
			}
			next = nextWord(words, next + 1);
		}
		if (next < words.length) throw new Refusal(help);
		return args.toArray(String[]::new);
	}

	/** Two spaces in a row make an empty word, so go on until there's one with something in it. */
	private static int nextWord(String[] words, int from) {
		int next = from;
		while (next < words.length && words[next].isEmpty()) next++;
		return next;
	}

	/**
	 * @param words what's typed so far, the last one is still being typed
	 * @return everything that fits there, or null when that can't be said
	 */
	List<String> suggest(String[] words, CommandSender sender, Platform platform) {
		int before = (int) Arrays.stream(words, 0, words.length - 1).filter(word -> !word.isEmpty()).count();
		if (before < arguments.size()) return arguments.get(before).type.suggest(sender, platform);
		return !arguments.isEmpty() && arguments.getLast().rest ? null : List.of();
	}
}
