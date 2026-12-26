package dev.scriptjava;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

/** Items as the text that Minecraft's own /give wants: "diamond_sword[damage=5]", or "bread 3". */
final class ItemText {
	private static final Pattern FORM = Pattern.compile("([\\w.:/-]+)(\\[.*])?(?:\\s+(\\d{1,4}))?", Pattern.DOTALL);
	private static final int MOST_SHOWN = 60;

	private ItemText() {}

	static ItemStack read(String text) {
		Matcher form = FORM.matcher(text.strip());
		// The game would only read the first word of "diamond sword".
		if (!form.matches()) {
			throw new IllegalArgumentException(start(text) + " isn't an item. Write it like in /give, for example diamond_sword[damage=5].");
		}
		String components = form.group(2) == null ? "" : form.group(2);
		try {
			ItemStack item = Bukkit.getItemFactory().createItemStack(form.group(1).toLowerCase(Locale.ROOT) + components);
			if (form.group(3) != null) item.setAmount(Integer.parseInt(form.group(3)));
			return item;
		} catch (IllegalArgumentException e) {
			String reason = e.getCause() instanceof CommandSyntaxException wrong ? wrong.getMessage() : e.getMessage();
			throw new IllegalArgumentException(start(text) + " isn't an item: " + reason);
		}
	}

	private static String start(String text) {
		return "'" + (text.length() <= MOST_SHOWN ? text : text.substring(0, MOST_SHOWN) + "...") + "'";
	}
}
