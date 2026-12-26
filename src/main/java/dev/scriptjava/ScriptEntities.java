package dev.scriptjava;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.bukkit.entity.Entity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Keeps the NPCs, holograms and pictures of one script in the world, and sees who clicks on them. */
final class ScriptEntities {
	private static final long KEEP_TICKS = 10;
	private static final long LOOK_TICKS = 2;

	private final ScriptRuntime script;
	private final List<ScriptEntity<?>> all = new ArrayList<>();

	ScriptEntities(ScriptRuntime script) {
		this.script = script;
		script.every("npcs", KEEP_TICKS, _ -> List.copyOf(all).forEach(each -> script.run("npc", each::keep)));
		script.every("npcs", LOOK_TICKS, _ -> all.forEach(each -> {
			if (each instanceof Npc npc) npc.look();
		}));
		// First of all: plugins that protect the place would forbid it.
		script.listen(PlayerInteractAtEntityEvent.class, EventPriority.LOWEST, event -> {
			Npc npc = ignore(event, event.getRightClicked());
			// The other hand clicks too.
			if (npc != null && event.getHand() == EquipmentSlot.HAND) npc.clicked(event.getPlayer());
		});
		script.listen(PrePlayerAttackEntityEvent.class, EventPriority.LOWEST, event -> {
			Npc npc = ignore(event, event.getAttacked());
			if (npc != null) npc.clicked(event.getPlayer());
		});
		// Someone in creative mode can hurt what's invulnerable, and zombies burn in the sun.
		script.listen(EntityDamageEvent.class, EventPriority.LOWEST, event -> ignore(event, event.getEntity()));
		script.listen(EntityCombustEvent.class, EventPriority.LOWEST, event -> ignore(event, event.getEntity()));
		script.listen(HangingBreakEvent.class, EventPriority.LOWEST, event -> ignore(event, event.getEntity()));
	}

	/** @return the NPC that this happened to, or null when it's something else */
	private <E extends Event & Cancellable> Npc ignore(E event, Entity entity) {
		for (ScriptEntity<?> each : all) {
			if (!entity.equals(each.entity())) continue;
			event.setCancelled(true);
			return each instanceof Npc npc ? npc : null;
		}
		return null;
	}

	void add(ScriptEntity<?> entity) {
		all.add(entity);
		entity.keep();
	}

	/** Instead of what hangs there now. */
	void hang(PictureFrame frame) {
		for (PictureFrame other : frames()) {
			if (!other.isAtPlaceOf(frame)) continue;
			if (other.looksLike(frame)) return;
			other.remove();
		}
		add(frame);
	}

	void takeDown(Picture picture) {
		frames().stream().filter(frame -> frame.picture == picture).forEach(PictureFrame::remove);
	}

	private List<PictureFrame> frames() {
		return all.stream().filter(PictureFrame.class::isInstance).map(PictureFrame.class::cast).toList();
	}

	void forget(ScriptEntity<?> entity) {
		all.remove(entity);
	}

	void hideAll() {
		all.forEach(ScriptEntity::hide);
	}

	/** Like "1 NPC" and "2 holograms". */
	List<String> counts() {
		int pictures = (int) frames().stream().filter(frame -> frame.number == 0).count();
		return Stream.of(count(Npc.class, "NPC"), count(Hologram.class, "hologram"), pictures == 0 ? "" : Plural.of(pictures, "picture"))
				.filter(text -> !text.isEmpty()).toList();
	}

	private String count(Class<?> type, String name) {
		int number = (int) all.stream().filter(type::isInstance).count();
		return number == 0 ? "" : Plural.of(number, name);
	}
}
