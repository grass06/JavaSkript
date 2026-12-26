package dev.scriptjava;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Firework;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;

/** Fireworks that are only nice to look at. The ones of the game hurt everyone who's close to them. */
final class Fireworks implements Listener {
	private static final NamespacedKey HARMLESS = new NamespacedKey(Marks.NAMESPACE, "harmless");
	private static final List<FireworkEffect.Type> SHAPES =
			List.of(FireworkEffect.Type.BALL, FireworkEffect.Type.BALL_LARGE, FireworkEffect.Type.BURST, FireworkEffect.Type.STAR);
	private static final List<Color> BRIGHT = List.of(Color.RED, Color.ORANGE, Color.YELLOW, Color.LIME, Color.AQUA, Color.BLUE, Color.FUCHSIA, Color.WHITE);

	/** @param colors none for random ones */
	static Firework launch(Location place, Color... colors) {
		if (place.getWorld() == null) throw new IllegalArgumentException("This place has no world. Is the world's name right?");
		FireworkEffect effect = FireworkEffect.builder().with(Script.random(SHAPES)).withColor(colors.length > 0 ? List.of(colors) : twoColors())
				.trail(Script.chance(50)).flicker(Script.chance(50)).build();
		return place.getWorld().spawn(place, Firework.class, rocket -> {
			rocket.getPersistentDataContainer().set(HARMLESS, PersistentDataType.BOOLEAN, true);
			FireworkMeta meta = rocket.getFireworkMeta();
			meta.addEffect(effect);
			meta.setPower(1);
			rocket.setFireworkMeta(meta);
		});
	}

	private static List<Color> twoColors() {
		List<Color> colors = new ArrayList<>(BRIGHT);
		Collections.shuffle(colors);
		return colors.subList(0, 2);
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void onDamage(EntityDamageByEntityEvent event) {
		if (event.getDamager() instanceof Firework rocket && rocket.getPersistentDataContainer().has(HARMLESS)) event.setCancelled(true);
	}
}
