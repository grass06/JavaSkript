package dev.scriptjava;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** What an argument of a command accepts. */
interface ArgumentType {
	String ALL = "Use player, amount, number, decimal, item, world, a range like 1..64, or choices like on|off.";

	/** Accepts everything. */
	ArgumentType WORD = (typed, _, _) -> typed;

	/** @return the word how the script gets it, for example a player's name with the right capital letters */
	String read(String typed, CommandSender sender, Platform platform) throws Refusal;

	/** @return everything that fits here, or null when that can't be said */
	default List<String> suggest(CommandSender sender, Platform platform) {
		return null;
	}

	/** @return the type with this name, or null when there's none */
	static ArgumentType of(String name) {
		return switch (name) {
			case "player" -> new PlayerName();
			case "amount" -> Numeric.whole(BigDecimal.ONE, null);
			case "number" -> Numeric.whole(null, null);
			case "decimal" -> Numeric.decimal(null, null);
			case "item" -> new ItemName();
			case "world" -> new WorldName();
			default -> name.contains("|") ? Choice.of(name) : Numeric.range(name);
		};
	}

	private static String find(List<String> names, String typed, String problem) throws Refusal {
		for (String name : names) if (name.equalsIgnoreCase(typed)) return name;
		throw new Refusal(problem);
	}

	/** Someone who's online, and not hidden from who's typing. */
	record PlayerName() implements ArgumentType {
		@Override
		public String read(String typed, CommandSender sender, Platform platform) throws Refusal {
			return find(suggest(sender, platform), typed, typed + " isn't online.");
		}

		@Override
		public List<String> suggest(CommandSender sender, Platform platform) {
			return platform.players().stream()
					.filter(player -> !(sender instanceof Player viewer) || viewer.canSee(player))
					.map(Player::getName)
					.toList();
		}
	}

	record WorldName() implements ArgumentType {
		@Override
		public String read(String typed, CommandSender sender, Platform platform) throws Refusal {
			return find(platform.worldNames(), typed, "There's no world called " + typed + ".");
		}

		@Override
		public List<String> suggest(CommandSender sender, Platform platform) {
			return platform.worldNames();
		}
	}

	/** The script gets it like {@link org.bukkit.Material} has it: "minecraft:bread" is BREAD. */
	record ItemName() implements ArgumentType {
		@Override
		public String read(String typed, CommandSender sender, Platform platform) throws Refusal {
			String name = typed.toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", "");
			return find(platform.itemNames(), name, typed + " isn't an item.").toUpperCase(Locale.ROOT);
		}

		@Override
		public List<String> suggest(CommandSender sender, Platform platform) {
			return platform.itemNames();
		}
	}

	record Choice(List<String> choices) implements ArgumentType {
		static Choice of(String text) {
			List<String> choices = List.of(text.split("\\|", -1));
			for (String choice : choices) {
				if (!choice.matches("\\S+")) {
					throw new IllegalArgumentException("'" + choice + "' can't be a choice. It has to be one word.");
				}
			}
			return new Choice(choices);
		}

		@Override
		public String read(String typed, CommandSender sender, Platform platform) throws Refusal {
			String allButLast = String.join(", ", choices.subList(0, choices.size() - 1));
			return find(choices, typed, typed + " isn't " + allButLast + " or " + choices.getLast() + ".");
		}

		@Override
		public List<String> suggest(CommandSender sender, Platform platform) {
			return choices;
		}
	}

	record Numeric(boolean whole, BigDecimal min, BigDecimal max) implements ArgumentType {
		private static final BigDecimal INT_MIN = BigDecimal.valueOf(Integer.MIN_VALUE);
		private static final BigDecimal INT_MAX = BigDecimal.valueOf(Integer.MAX_VALUE);
		/** From here on, a double has no room for decimals. */
		private static final BigDecimal DECIMAL_MAX = BigDecimal.valueOf(1_000_000_000_000_000L);
		private static final String NUMBER = "-?\\d+(?:\\.\\d+)?";
		private static final Pattern RANGE = Pattern.compile("(" + NUMBER + ")?\\.\\.(" + NUMBER + ")?");

		public Numeric {
			if (min.compareTo(max) > 0) {
				throw new IllegalArgumentException(min.toPlainString() + " is more than " + max.toPlainString() + ".");
			}
		}

		/** @param min the lowest, or null for the lowest int */
		static Numeric whole(BigDecimal min, BigDecimal max) {
			return new Numeric(true, min == null ? INT_MIN : min, max == null ? INT_MAX : max);
		}

		static Numeric decimal(BigDecimal min, BigDecimal max) {
			return new Numeric(false, min == null ? DECIMAL_MAX.negate() : min, max == null ? DECIMAL_MAX : max);
		}

		/** "1..64", "1.." or "..64", and with a dot in one of the numbers it's for decimals. Null for other text. */
		static Numeric range(String text) {
			Matcher range = RANGE.matcher(text);
			if (!range.matches() || text.equals("..")) return null;
			BigDecimal min = range.group(1) == null ? null : new BigDecimal(range.group(1));
			BigDecimal max = range.group(2) == null ? null : new BigDecimal(range.group(2));
			boolean decimal = Arrays.asList(min, max).stream().anyMatch(end -> end != null && end.scale() > 0);
			return decimal ? decimal(min, max) : whole(min, max);
		}

		@Override
		public String read(String typed, CommandSender sender, Platform platform) throws Refusal {
			if (!typed.matches(whole ? "[+-]?\\d+" : "[+-]?\\d*\\.?\\d+")) {
				throw new Refusal(typed + (whole ? " isn't a whole number." : " isn't a number."));
			}
			BigDecimal number = new BigDecimal(typed);
			if (number.compareTo(min) < 0) throw new Refusal(typed + " is too low, the lowest is " + min.toPlainString() + ".");
			if (number.compareTo(max) > 0) throw new Refusal(typed + " is too high, the highest is " + max.toPlainString() + ".");
			return number.toPlainString();
		}
	}
}
