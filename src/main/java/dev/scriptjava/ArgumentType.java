package dev.scriptjava;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.argument.resolvers.ArgumentResolver;
import io.papermc.paper.math.Position;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** What an argument of a command accepts. */
interface ArgumentType {
	/** Accepts one word, whatever it is. */
	ArgumentType WORD = new Word();
	/** Accepts all that's left of the line. */
	ArgumentType TEXT = new Text();
	/** Like 5, 1.5 or .5. The ++ keep patterns fast: a changed game can send a lot of text, and they never try it twice. */
	String DECIMAL = "(?:\\d++(?:\\.\\d++)?+|\\.\\d++)";

	/** What someone typed. Some things are only looked up when the command runs, like who's close by. */
	@FunctionalInterface
	interface Typed {
		Value find(CommandSourceStack source) throws CommandSyntaxException;
	}

	/**
	 * @param text what a script gets as {@code args[0]}, for example a player's name with the right capital letters
	 * @param value what a script gets from {@link Args}
	 */
	record Value(String text, Object value) implements Typed {
		@Override
		public Value find(CommandSourceStack source) {
			return this;
		}
	}

	/**
	 * Reads as much as belongs to it. The next thing that's typed is never a space.
	 *
	 * @param source what Minecraft's own types want to have. Since 26.4 it isn't who's typing, that's only known later
	 */
	Typed read(StringReader typed, Object source, Platform platform) throws CommandSyntaxException;

	/**
	 * What the player's game thinks this is. It turns red what can't be right, before the server sees it.
	 *
	 * @param last whether nothing comes after this one
	 */
	com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last);

	/** Whether the player's game knows by itself what to suggest. */
	default boolean gameSuggests() {
		return false;
	}

	/** @return everything that fits here, or null when that can't be said */
	default List<String> suggest(String typed, Platform platform) {
		return null;
	}

	/** The method of {@link Args} for it. */
	String getter();

	/**
	 * @param byName whether the script gets it from {@link Args}. Only those have all types
	 * @return the type with this name, or null when there's none
	 */
	static ArgumentType of(String name, boolean byName) {
		ArgumentType type = switch (name) {
			case "player" -> new PlayerName();
			case "amount" -> Numeric.whole(BigDecimal.ONE, null);
			case "number" -> Numeric.whole(null, null);
			case "decimal" -> Numeric.decimal(null, null);
			case "item" -> new ItemName();
			case "world" -> new WorldName();
			default -> name.contains("|") ? Choice.of(name) : Numeric.range(name);
		};
		return type == null && byName ? onlyByName(name) : type;
	}

	/** The types that a word in {@code args[0]} isn't enough for. */
	static ArgumentType onlyByName(String name) {
		return switch (name) {
			case "players" -> new Players();
			case "offlineplayer" -> new KnownPlayer();
			case "entity" -> new Selected(MinecraftType.ENTITY);
			case "entities", "targets" -> new Selected(MinecraftType.ENTITIES);
			case "location" -> new Place();
			case "vector" -> new Direction();
			case "time" -> new Time();
			default -> null;
		};
	}

	static String allTypes(boolean byName) {
		return "Use player, " + (byName ? "players, offlineplayer, entity, entities, " : "") + "amount, number, decimal, item, world, "
				+ (byName ? "location, vector, time, " : "") + "a range like 1..64, or choices like on|off.";
	}

	private static String readWord(StringReader typed) {
		int start = typed.getCursor();
		while (typed.canRead() && typed.peek() != ' ') typed.skip();
		return typed.getString().substring(start, typed.getCursor());
	}

	private static String find(List<String> names, String typed, Component problem) throws Refusal {
		for (String name : names) if (name.equalsIgnoreCase(typed)) return name;
		throw new Refusal(problem);
	}

	private static Player findPlayer(String typed, Object source, Platform platform) throws Refusal {
		List<Player> players = source instanceof CommandSourceStack who ? platform.playersSeenBy(who.getSender()) : platform.players();
		for (Player player : players) if (player.getName().equalsIgnoreCase(typed)) return player;
		throw new Refusal(Texts.NOT_ONLINE.with("word", typed));
	}

	/** Lets Minecraft read it, like the selector @e[type=cow]. */
	private static Typed readSelector(MinecraftType type, StringReader typed, Object source, Platform platform)
			throws CommandSyntaxException {
		int start = typed.getCursor();
		ArgumentResolver<?> selector = (ArgumentResolver<?>) platform.read(type, typed, source);
		String text = typed.getString().substring(start, typed.getCursor());
		return who -> {
			List<?> found = List.copyOf((List<?>) selector.resolve(who));
			// Minecraft only says this itself when it had to be one.
			if (found.isEmpty()) {
				throw new Refusal(type == MinecraftType.PLAYERS ? Component.translatable("argument.entity.notfound.player", "No player was found")
						: Component.translatable("argument.entity.notfound.entity", "No entity was found"));
			}
			return switch (type) {
				case PLAYER -> new Value(((Player) found.getFirst()).getName(), found.getFirst());
				case ENTITY -> new Value(text, found.getFirst());
				default -> new Value(text, found);
			};
		};
	}

	/** One that's a single word. */
	interface OneWord extends ArgumentType {
		/** @throws Refusal when the word doesn't fit */
		Typed read(String word, Object source, Platform platform) throws Refusal;

		@Override
		default Typed read(StringReader typed, Object source, Platform platform) throws CommandSyntaxException {
			try {
				return read(readWord(typed), source, platform);
			} catch (Refusal refusal) {
				throw new Refusal(refusal.reason, typed);
			}
		}

		@Override
		default com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			return platform.minecraftType(MinecraftType.WORD);
		}
	}

	record Word() implements OneWord {
		@Override
		public Value read(String word, Object source, Platform platform) {
			return new Value(word, word);
		}

		@Override
		public String getter() {
			return "text";
		}
	}

	record Text() implements ArgumentType {
		@Override
		public Typed read(StringReader typed, Object source, Platform platform) {
			String text = typed.getRemaining();
			typed.setCursor(typed.getTotalLength());
			return new Value(text, text);
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			return StringArgumentType.greedyString();
		}

		@Override
		public String getter() {
			return "text";
		}
	}

	/** Someone who's online, and not hidden from who's typing. */
	record PlayerName() implements OneWord {
		@Override
		public Typed read(StringReader typed, Object source, Platform platform) throws CommandSyntaxException {
			if (typed.canRead() && typed.peek() == '@') return readSelector(MinecraftType.PLAYER, typed, source, platform);
			return OneWord.super.read(typed, source, platform);
		}

		@Override
		public Typed read(String word, Object source, Platform platform) throws Refusal {
			findPlayer(word, source, platform);
			return who -> {
				Player player = findPlayer(word, who, platform);
				return new Value(player.getName(), player);
			};
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			return platform.minecraftType(MinecraftType.PLAYER);
		}

		@Override
		public boolean gameSuggests() {
			return true;
		}

		@Override
		public String getter() {
			return "player";
		}
	}

	/** Someone who was here before, and may be gone now. */
	record KnownPlayer() implements OneWord {
		@Override
		public Typed read(StringReader typed, Object source, Platform platform) throws CommandSyntaxException {
			if (typed.canRead() && typed.peek() == '@') return readSelector(MinecraftType.PLAYER, typed, source, platform);
			return OneWord.super.read(typed, source, platform);
		}

		@Override
		public Value read(String word, Object source, Platform platform) throws Refusal {
			OfflinePlayer player = platform.knownPlayer(word);
			if (player == null) throw new Refusal(Texts.NEVER_HERE.with("word", word));
			return new Value(player.getName(), player);
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			return platform.minecraftType(MinecraftType.PLAYER);
		}

		@Override
		public boolean gameSuggests() {
			return true;
		}

		@Override
		public String getter() {
			return "offlinePlayer";
		}
	}

	/** One player, or more with a selector like @a. */
	record Players() implements OneWord {
		@Override
		public Typed read(StringReader typed, Object source, Platform platform) throws CommandSyntaxException {
			if (typed.canRead() && typed.peek() == '@') return readSelector(MinecraftType.PLAYERS, typed, source, platform);
			return OneWord.super.read(typed, source, platform);
		}

		@Override
		public Typed read(String word, Object source, Platform platform) throws Refusal {
			findPlayer(word, source, platform);
			return who -> {
				Player player = findPlayer(word, who, platform);
				return new Value(player.getName(), List.of(player));
			};
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			return platform.minecraftType(MinecraftType.PLAYERS);
		}

		@Override
		public boolean gameSuggests() {
			return true;
		}

		@Override
		public String getter() {
			return "players";
		}
	}

	/** What Minecraft finds: the name of a player, an id, or a selector like @e[type=cow]. */
	record Selected(MinecraftType type) implements ArgumentType {
		@Override
		public Typed read(StringReader typed, Object source, Platform platform) throws CommandSyntaxException {
			return readSelector(type, typed, source, platform);
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			return platform.minecraftType(type);
		}

		@Override
		public boolean gameSuggests() {
			return true;
		}

		@Override
		public String getter() {
			return type == MinecraftType.ENTITY ? "entity" : "entities";
		}
	}

	/** Three numbers. {@code ~ ~1 ~} is one block above who's typing. */
	record Place() implements ArgumentType {
		@Override
		public Typed read(StringReader typed, Object source, Platform platform) throws CommandSyntaxException {
			int start = typed.getCursor();
			ArgumentResolver<?> position = (ArgumentResolver<?>) platform.read(MinecraftType.LOCATION, typed, source);
			String text = typed.getString().substring(start, typed.getCursor());
			return who -> {
				Location location = who.getLocation().clone();
				Position found = (Position) position.resolve(who);
				// It keeps looking the same way, so that someone who's teleported there doesn't turn.
				return new Value(text, location.set(found.x(), found.y(), found.z()));
			};
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			return platform.minecraftType(MinecraftType.LOCATION);
		}

		@Override
		public boolean gameSuggests() {
			return true;
		}

		@Override
		public String getter() {
			return "location";
		}
	}

	/** "0,10,0", and with [ ] around it or with spaces it's fine too. */
	record Direction() implements ArgumentType {
		private static final String NUMBERS = "-?" + DECIMAL + "(?:(?:\\s*+,\\s*+|\\s++)-?" + DECIMAL + "){2}";
		private static final Pattern VECTOR = Pattern.compile("(?:\\[\\s*+" + NUMBERS + "\\s*+]|" + NUMBERS + ")(?!\\S)");

		@Override
		public Typed read(StringReader typed, Object source, Platform platform) throws CommandSyntaxException {
			Matcher vector = VECTOR.matcher(typed.getString()).region(typed.getCursor(), typed.getTotalLength());
			if (!vector.lookingAt()) {
				readWord(typed);
				throw new Refusal(Texts.NO_DIRECTION.with(), typed);
			}
			typed.setCursor(vector.end());
			double[] numbers = Stream.of(vector.group().split("[\\[\\],\\s]+")).filter(number -> !number.isEmpty())
					.mapToDouble(Double::parseDouble).toArray();
			return new Value(vector.group(), new Vector(numbers[0], numbers[1], numbers[2]));
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			// There can be spaces in it.
			return last ? StringArgumentType.greedyString() : platform.minecraftType(MinecraftType.WORD);
		}

		@Override
		public List<String> suggest(String typed, Platform platform) {
			return List.of("0,1,0");
		}

		@Override
		public String getter() {
			return "vector";
		}
	}

	/** "10s", "5m" or "1h30m". The script gets it in ticks. */
	record Time() implements OneWord {
		private static final Pattern PART = Pattern.compile("(\\d{1,9}(?:\\.\\d{1,3})?)([tsmhd])");
		private static final List<String> UNITS = List.of("s", "m", "h", "d");

		@Override
		public Value read(String word, Object source, Platform platform) throws Refusal {
			OptionalLong ticks = ticksIn(word);
			if (ticks.isEmpty()) throw new Refusal(Texts.NO_TIME.with());
			return new Value(word, ticks.getAsLong());
		}

		/** Empty when it isn't a time. */
		static OptionalLong ticksIn(String written) {
			String text = written.toLowerCase(Locale.ROOT);
			if (!text.matches("(?:" + PART + ")++")) return OptionalLong.empty();
			return OptionalLong.of(Math.round(PART.matcher(text).results()
					.mapToDouble(part -> Double.parseDouble(part.group(1)) * ticksOf(part.group(2))).sum()));
		}

		private static long ticksOf(String unit) {
			return switch (unit) {
				case "t" -> 1;
				case "s" -> Script.seconds(1);
				case "m" -> Script.minutes(1);
				case "h" -> Script.hours(1);
				default -> Script.hours(24);
			};
		}

		@Override
		public List<String> suggest(String typed, Platform platform) {
			if (typed.isEmpty()) return List.of("10s", "5m", "1h");
			return Character.isDigit(typed.charAt(typed.length() - 1)) ? UNITS.stream().map(typed::concat).toList() : List.of();
		}

		@Override
		public String getter() {
			return "time";
		}
	}

	record WorldName() implements OneWord {
		@Override
		public Value read(String word, Object source, Platform platform) throws Refusal {
			String name = find(platform.worldNames(), word, Texts.NO_WORLD.with("word", word));
			return new Value(name, platform.world(name));
		}

		@Override
		public List<String> suggest(String typed, Platform platform) {
			return platform.worldNames();
		}

		@Override
		public String getter() {
			return "world";
		}
	}

	/** {@code args[0]} has it like {@link Material} does: "minecraft:bread" is BREAD. */
	record ItemName() implements OneWord {
		@Override
		public Value read(String word, Object source, Platform platform) throws Refusal {
			String typed = word.toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", "");
			String name = find(platform.itemNames(), typed, Texts.NO_ITEM.with("word", word)).toUpperCase(Locale.ROOT);
			return new Value(name, Material.valueOf(name));
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			return platform.minecraftType(MinecraftType.ITEM);
		}

		@Override
		public boolean gameSuggests() {
			return true;
		}

		@Override
		public String getter() {
			return "item";
		}
	}

	record Choice(List<String> choices) implements OneWord {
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
		public Value read(String word, Object source, Platform platform) throws Refusal {
			String choice = find(choices, word, Texts.NO_CHOICE.with("word", word, "choices", Plural.list(choices, Texts.OR.word())));
			return new Value(choice, choice);
		}

		@Override
		public List<String> suggest(String typed, Platform platform) {
			return choices;
		}

		@Override
		public String getter() {
			return "text";
		}
	}

	record Numeric(boolean whole, BigDecimal min, BigDecimal max) implements OneWord {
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

		private boolean fitsInt() {
			return whole && min.compareTo(INT_MIN) >= 0 && max.compareTo(INT_MAX) <= 0;
		}

		@Override
		public Value read(String word, Object source, Platform platform) throws Refusal {
			if (!word.matches("[+-]?" + (whole ? "\\d++" : DECIMAL))) {
				throw new Refusal((whole ? Texts.NO_WHOLE_NUMBER : Texts.NO_NUMBER).with("word", word));
			}
			BigDecimal number = new BigDecimal(word);
			if (number.compareTo(min) < 0) throw new Refusal(Texts.TOO_LOW.with("word", word, "lowest", min.toPlainString()));
			if (number.compareTo(max) > 0) throw new Refusal(Texts.TOO_HIGH.with("word", word, "highest", max.toPlainString()));
			return new Value(number.toPlainString(), fitsInt() ? number.intValueExact() : number);
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<?> forGame(Platform platform, boolean last) {
			if (fitsInt()) return IntegerArgumentType.integer(min.intValueExact(), max.intValueExact());
			if (whole) return LongArgumentType.longArg(min.longValue(), max.longValue());
			return DoubleArgumentType.doubleArg(min.doubleValue(), max.doubleValue());
		}

		@Override
		public String getter() {
			if (!whole) return "decimal";
			return fitsInt() ? "number" : "text";
		}
	}
}
