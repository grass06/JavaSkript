package dev.scriptjava;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import org.bukkit.entity.Player;

/**
 * What everyone sees above a player's head. The name itself is always the real one, and can only have a color.
 *
 * @param before what's in front of the name
 * @param color of the name, or null for the usual one
 * @param after what's behind the name
 */
record NameTag(Component before, NamedTextColor color, Component after, boolean hidden) {
	private static final String NAME = "<name>";
	/** Stands for the name until the text is cut there. Nobody types this one. */
	static final String MARK = "";

	static final NameTag HIDDEN = new NameTag(Component.empty(), null, Component.empty(), true);

	/** @param text with {@code <name>} where the name goes, or "" for no name at all */
	static NameTag of(Player player, String text) {
		if (text.isEmpty()) return HIDDEN;
		int name = text.indexOf(NAME);
		if (name < 0 || name != text.lastIndexOf(NAME)) {
			throw new IllegalArgumentException("There has to be one <name> in \"" + text + "\", because everyone always sees the player's real"
					+ " name there. For example nameTag(player, \"<red>[Admin] <name>\").");
		}
		return of(Script.textFor(player, text.replace(NAME, MARK)));
	}

	/** @param text with {@link #MARK} where the name goes */
	static NameTag of(Component text) {
		Halves halves = new Halves();
		halves.add(text, Style.empty());
		NamedTextColor color = halves.color.color() == null ? null : NamedTextColor.nearestTo(halves.color.color());
		return new NameTag(halves.before.build().compact(), color, halves.after.build().compact(), false);
	}

	private static final class Halves {
		final TextComponent.Builder before = Component.text();
		final TextComponent.Builder after = Component.text();
		/** How the name looks. Null as long as it didn't come. */
		Style color;

		/** @param around how it looks where the part itself says nothing about that */
		void add(Component part, Style around) {
			Style style = part.style().merge(around, Style.Merge.Strategy.IF_ABSENT_ON_TARGET);
			int name = part instanceof TextComponent words ? words.content().indexOf(MARK) : -1;
			if (name < 0) {
				append(color == null ? before : after, part.children(List.of()).style(style));
			} else {
				String words = ((TextComponent) part).content();
				append(before, Component.text(words.substring(0, name), style));
				append(after, Component.text(words.substring(name + 1), style));
				color = style;
			}
			for (Component child : part.children()) add(child, style);
		}

		private static void append(TextComponent.Builder half, Component part) {
			if (!(part instanceof TextComponent words && words.content().isEmpty())) half.append(part);
		}
	}
}
