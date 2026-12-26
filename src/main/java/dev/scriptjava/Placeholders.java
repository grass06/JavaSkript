package dev.scriptjava;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyFormat;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * Fills in what's between percent signs. Scripts make the ones like {@code %script_coins%}, and the others are
 * PlaceholderAPI's.
 */
final class Placeholders {
	/** What's in front of the names of our own. */
	static final String OURS = "script";
	static final BiFunction<OfflinePlayer, String, String> NO_OTHERS = (_, placeholder) -> placeholder;

	/** Behind a % this says that it's no placeholder. {@link Script#text} takes it out again, and the game doesn't show it. */
	private static final String STOP = "\u200c";
	private static final Pattern NOT_STOPPED = Pattern.compile("%(?!" + STOP + ")");
	private static final Pattern PLACEHOLDER = Pattern.compile(
			NOT_STOPPED + "(?<plugin>[^%\\s_]+)(?:_(?<name>[^%]*))?" + NOT_STOPPED);

	/** &sect;c, &sect;#rrggbb and &sect;x&sect;r&sect;r&sect;g&sect;g&sect;b&sect;b. */
	private static final Pattern CODE = Pattern.compile("(?i)\u00a7x(?:\u00a7[0-9a-f]){6}|\u00a7#[0-9a-f]{6}|\u00a7[0-9a-fk-or]?");
	/** How people type them, like in the prefixes of LuckPerms. With a capital letter it's more often just text, like Q&A. */
	private static final Pattern TYPED_CODE = Pattern.compile("&x(?:&[0-9a-fA-F]){6}|&#[0-9a-fA-F]{6}|&[0-9a-fk-or]");
	private static final Pattern TAG = Pattern.compile("\\\\|<(?:/?(?<name>[!#]?\\w+)(?::[\\w#:.!-]*)?/?>)?");
	private static final TagResolver STYLES = StandardTags.decorations();
	private static final TagResolver COLORS = TagResolver.resolver(STYLES, StandardTags.color(), StandardTags.shadowColor(),
			StandardTags.reset(), StandardTags.gradient(), StandardTags.rainbow(), StandardTags.transition(), StandardTags.pride());
	private static final LegacyComponentSerializer CODES = LegacyComponentSerializer.builder()
			.hexColors().useUnusualXRepeatedCharacterHexFormat().build();

	/** One that a script made. */
	private record Own(String name, ScriptRuntime script, boolean perPlayer, PlayerPlaceholderCallback code) {}

	/** When two have the same name, the last one counts. */
	private static final List<Own> OWN = new CopyOnWriteArrayList<>();
	/** Gives what another plugin has for a placeholder, or the placeholder itself when nobody knows it. */
	static volatile BiFunction<OfflinePlayer, String, String> others = NO_OTHERS;

	private Placeholders() {}

	static void add(String name, ScriptRuntime script, boolean perPlayer, PlayerPlaceholderCallback code) {
		// Some will write it the way it's used.
		String clean = name.replaceFirst("(?i)^%" + OURS + "_(.+)%$", "$1");
		if (!clean.matches("[^%{}\\s]+")) {
			throw new IllegalArgumentException(
					"'" + name + "' can't be the name of a placeholder. Use letters, numbers and _, like \"coins\".");
		}
		OWN.add(new Own(clean, script, perPlayer, code));
	}

	static void removeAll(ScriptRuntime script) {
		OWN.removeIf(own -> own.script == script);
	}

	/** The names of the ones of a script. */
	static List<String> of(ScriptRuntime script) {
		return OWN.stream().filter(own -> own.script == script).map(Own::name).distinct().sorted().toList();
	}

	static boolean areIn(String text) {
		return PLACEHOLDER.matcher(text).find();
	}

	/** @param player may be null */
	static String fill(OfflinePlayer player, String text) {
		Matcher found = PLACEHOLDER.matcher(text);
		StringBuilder filled = new StringBuilder();
		int done = 0;
		int from = 0;
		while (found.find(from)) {
			String value = value(player, found);
			if (value == null) {
				// The last % can be the first one of the next, like in 100%of%player_name%.
				from = found.end() - 1;
				continue;
			}
			filled.append(text, done, found.start()).append(stop(value));
			done = found.end();
			from = done;
		}
		return filled.append(text, done, text.length()).toString();
	}

	/** Null when nobody knows it. */
	private static String value(OfflinePlayer player, Matcher found) {
		if (found.group("plugin").equalsIgnoreCase(OURS)) {
			String value = found.group("name") == null ? null : own(player, found.group("name"));
			return value == null ? null : withTags(value);
		}
		String value;
		try {
			value = others.apply(player, found.group());
		} catch (RuntimeException e) {
			// Not every plugin expects the console, which is no player.
			if (player == null) return null;
			throw e;
		}
		if (value.equals(found.group())) return null;
		String codes = TYPED_CODE.matcher(value).replaceAll(typed -> typed.group().replace('&', '\u00a7'));
		return onlyColors(withTags(codes));
	}

	private static String own(OfflinePlayer player, String name) {
		Own own = null;
		for (Own each : OWN) if (each.name.equalsIgnoreCase(name)) own = each;
		if (own == null) return null;
		Player online = player == null ? null : player.getPlayer();
		if (online == null && own.perPlayer) return null;
		PlayerPlaceholderCallback code = own.code;
		Object[] value = new Object[1];
		if (!own.script.run("%" + OURS + "_" + own.name + "%", () -> value[0] = code.value(online))) return null;
		return switch (value[0]) {
			case null -> "";
			case Component text -> MiniMessage.miniMessage().serialize(text);
			default -> value[0].toString();
		};
	}

	/** What a placeholder of a script has, for other plugins: they want codes like &sect;c. Null when it has nothing. */
	static String withCodes(OfflinePlayer player, String name) {
		String value = own(player, name);
		return value == null ? null : CODES.serialize(Script.text(withTags(value)));
	}

	/** MiniMessage refuses codes. The last color goes on behind the value, like in a prefix that ends with one for the name. */
	private static String withTags(String value) {
		Deque<String> open = new ArrayDeque<>();
		return CODE.matcher(value).replaceAll(found -> {
			String code = found.group().toLowerCase(Locale.ROOT).replaceAll("[\u00a7#x]", "");
			if (code.isEmpty()) return "";
			LegacyFormat format = code.length() == 1 ? LegacyComponentSerializer.parseChar(code.charAt(0)) : null;
			boolean style = format != null && format.decoration() != null;
			boolean reset = format != null && format.reset();
			StringBuilder tags = new StringBuilder();
			// A color also ends bold and the like, and a reset ends everything.
			while (!open.isEmpty() && (reset || !style && STYLES.has(open.peek()))) tags.append("</").append(open.pop()).append('>');
			if (reset) return tags.toString();
			open.push(style ? format.decoration().toString() : format == null ? "#" + code : format.color().toString());
			return tags.append('<').append(open.peek()).append('>').toString();
		});
	}

	/** Players choose some values themselves, like a nickname. So nothing in there can be clicked. */
	private static String onlyColors(String value) {
		return TAG.matcher(value).replaceAll(found -> {
			String tag = found.group("name");
			boolean color = tag != null && COLORS.has(tag.toLowerCase(Locale.ROOT));
			return Matcher.quoteReplacement(color ? found.group() : "\\" + found.group());
		});
	}

	/** Makes that every % stays one. */
	static String stop(String text) {
		return NOT_STOPPED.matcher(text).replaceAll("%" + STOP);
	}

	static String withoutStops(String text) {
		return text.replace("%" + STOP, "%");
	}
}
