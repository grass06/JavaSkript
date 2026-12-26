package dev.scriptjava;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;

/**
 * Text that floats in the air, or an item: {@code hologram(place, "<gold>Welcome!", "<gray>Have fun")}. It turns to whoever
 * looks at it, and goes away with the script.
 */
public final class Hologram extends ScriptEntity<Hologram> {
	/** In pixels. Lines only end where the script says so. */
	private static final int WIDTH = 10_000;

	private Component text;
	private final ItemStack item;

	Hologram(ScriptRuntime script, Location place, List<String> lines) {
		super(script, place, TextDisplay.class, null);
		item = null;
		text = join(lines);
	}

	Hologram(ScriptRuntime script, Location place, ItemStack item) {
		super(script, place, ItemDisplay.class, null);
		this.item = item.clone();
	}

	/** A color in one line doesn't go on in the next one. */
	private static Component join(List<String> lines) {
		return Component.join(JoinConfiguration.newlines(), lines.stream().map(line -> Script.textFor(null, line)).toList());
	}

	@Override
	void prepare(Entity entity) {
		((Display) entity).setBillboard(item == null ? Display.Billboard.CENTER : Display.Billboard.VERTICAL);
		if (entity instanceof TextDisplay display) display.setLineWidth(WIDTH);
	}

	@Override
	void dress(Entity entity) {
		if (entity instanceof TextDisplay display) display.text(text);
		if (entity instanceof ItemDisplay display) display.setItemStack(item);
	}

	@Override
	Hologram self() {
		return this;
	}

	/** Changes the text: {@code board.lines("<gold>Top coins", "1. Steve")}. */
	public Hologram lines(String... lines) {
		return lines(List.of(lines));
	}

	/** Like the other one, with the lines in a list. */
	public Hologram lines(List<String> lines) {
		if (item != null) throw new IllegalStateException("This hologram is an item. Make another one for the text.");
		text = join(lines);
		return update();
	}
}
