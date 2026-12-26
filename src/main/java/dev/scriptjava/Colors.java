package dev.scriptjava;

import java.util.Locale;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

/** Colors that are written like {@code "#3b1c78"} or {@code "dark_purple"}. */
final class Colors {
	private Colors() {}

	static TextColor parse(String text) {
		TextColor color = text.matches("#[0-9a-fA-F]{6}") ? TextColor.fromHexString(text) : NamedTextColor.NAMES.value(text.toLowerCase(Locale.ROOT));
		if (color == null) throw new IllegalArgumentException("'" + text + "' isn't a color. Write it like \"#3b1c78\" or \"dark_purple\".");
		return color;
	}
}
