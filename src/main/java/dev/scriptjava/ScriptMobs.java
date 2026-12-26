package dev.scriptjava;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.EntityTransformEvent.TransformReason;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Knows which mobs of one script are in the world now, and sees what happens to them. */
final class ScriptMobs {
	private static final int BAR_TICKS = 5;
	/** In blocks. */
	private static final double BAR_REACH = 50;

	private final ScriptRuntime script;
	/** The ones in loaded parts of the worlds. */
	private final Map<UUID, Present<?>> present = new LinkedHashMap<>();
	/** How much players hurt them. This one also has the ones that aren't loaded now. */
	private final Map<UUID, Map<UUID, Double>> damage = new HashMap<>();
	private boolean hasBars;

	ScriptMobs(ScriptRuntime script) {
		this.script = script;
		script.listen(EntityAddToWorldEvent.class, EventPriority.MONITOR, event -> {
			Entity entity = event.getEntity();
			ScriptMob<?> kind = ours(entity);
			if (kind == null) return;
			// It can't go in the middle of this event.
			if (kind.isTooMany(entity)) script.later(kind.name, 0, entity::remove);
			else add(kind, entity);
		});
		script.listen(EntityRemoveEvent.class, EventPriority.MONITOR, event -> {
			UUID id = event.getEntity().getUniqueId();
			Present<?> gone = present.remove(id);
			if (gone != null) gone.stop();
			if (event.getCause() != EntityRemoveEvent.Cause.UNLOAD) damage.remove(id);
		});
		// Late, so that other scripts and plugins can say no first.
		script.listen(CreatureSpawnEvent.class, EventPriority.HIGH, event -> {
			if (event.isCancelled() || event.getSpawnReason() != SpawnReason.NATURAL) return;
			for (ScriptMob<?> kind : ScriptMob.ALL.of(script)) {
				if (ours(event.getEntity()) == null) kind.maybeChange(event.getEntity());
			}
		});
		script.listen(EntityDamageByEntityEvent.class, EventPriority.HIGH, event -> {
			// Thorns aren't a hit.
			if (event.isCancelled() || event.getCause() == DamageCause.THORNS || isByCode()) return;
			Entity attacker = event.getDamageSource().getCausingEntity();
			ScriptMob<?> kind = ours(attacker);
			if (kind != null) kind.hits(attacker, event);
		});
		script.listen(EntityDamageEvent.class, EventPriority.HIGH, event -> {
			ScriptMob<?> kind = ours(event.getEntity());
			if (kind != null && !event.isCancelled()) kind.isHurt(event);
		});
		script.listen(EntityDamageEvent.class, EventPriority.MONITOR, this::count);
		script.listen(EntityDeathEvent.class, EventPriority.HIGH, event -> {
			ScriptMob<?> kind = ours(event.getEntity());
			if (kind != null && !event.isCancelled()) kind.dies(event);
		});
		script.listen(EntityTransformEvent.class, EventPriority.HIGH, event -> {
			// A king that drowns would only be a drowned zombie.
			if (event.getTransformReason() != TransformReason.SPLIT && ours(event.getEntity()) != null) event.setCancelled(true);
		});
		script.listen(EntityCombustEvent.class, EventPriority.HIGH, event -> {
			// The sun burns nobody. Fire, lava and arrows have an event of their own.
			if (event.getClass() == EntityCombustEvent.class && ours(event.getEntity()) != null) event.setCancelled(true);
		});
		// First of all: plugins that protect the place would forbid it. The game asks twice for each hand.
		script.listen(PlayerInteractAtEntityEvent.class, EventPriority.LOWEST, event -> click(event, event.getHand() == EquipmentSlot.HAND));
		script.listen(PlayerInteractEntityEvent.class, EventPriority.LOWEST, event -> {
			if (!(event instanceof PlayerInteractAtEntityEvent)) click(event, false);
		});
	}

	/** Whether code like {@code player.damage(4, king)} did it, and not the king. But {@code king.attack(player)} is a hit. */
	private static boolean isByCode() {
		return Usage.isInsideOther() && !StackWalker.getInstance().walk(calls -> calls
				.filter(call -> call.getClassName().startsWith("org.bukkit.craftbukkit.entity.")).findFirst()
				.map(call -> call.getMethodName().equals("attack")).orElse(false));
	}

	/** Null when it's no mob of this script. */
	private ScriptMob<?> ours(Entity entity) {
		ScriptMob<?> kind = entity == null ? null : ScriptMob.ALL.of(entity.getPersistentDataContainer());
		return kind != null && kind.script == script && kind.type.isInstance(entity) ? kind : null;
	}

	private <T extends LivingEntity> void add(ScriptMob<T> kind, Entity entity) {
		Present<T> added = new Present<>(kind, kind.type.cast(entity));
		Present<?> before = present.put(entity.getUniqueId(), added);
		if (before != null) before.stop();
		kind.habits.forEach(added::start);
	}

	/** Finds the ones that were there before the script. */
	void find(ScriptMob<?> kind) {
		script.platform().entities(kind.type).stream().filter(kind::is).forEach(entity -> add(kind, entity));
	}

	<T extends LivingEntity> List<T> all(ScriptMob<T> kind) {
		return present.values().stream().filter(each -> each.kind == kind && !each.mob.isDead()).map(each -> kind.type.cast(each.mob)).toList();
	}

	/** Something that they do from now on. */
	@SuppressWarnings("unchecked")
	<T extends LivingEntity> void start(ScriptMob<T> kind, ScriptMob.Habit<T> habit) {
		for (Present<?> each : present.values()) if (each.kind == kind) ((Present<T>) each).start(habit);
	}

	private void click(PlayerInteractEntityEvent event, boolean isFirst) {
		ScriptMob<?> kind = ours(event.getRightClicked());
		if (kind != null && kind.clicked(event.getPlayer(), event.getRightClicked(), isFirst)) event.setCancelled(true);
	}

	/** After everyone had their say about the damage. */
	private void count(EntityDamageEvent event) {
		ScriptMob<?> kind = ours(event.getEntity());
		if (kind == null || event.isCancelled()) return;
		LivingEntity mob = (LivingEntity) event.getEntity();
		double health = mob.getHealth();
		double lost = Math.min(event.getFinalDamage(), health);
		if (!(lost > 0)) return;
		if (event.getDamageSource().getCausingEntity() instanceof Player player) {
			damage.computeIfAbsent(mob.getUniqueId(), _ -> new HashMap<>()).merge(player.getUniqueId(), lost, Double::sum);
		}
		kind.healthFellTo(script.platform().healthLeft(mob) * (health - lost) / health * 100, mob);
	}

	Map<Player, Double> hurtBy(LivingEntity mob) {
		Map<UUID, Double> counted = damage.getOrDefault(mob.getUniqueId(), Map.of());
		return script.platform().players().stream().filter(player -> counted.containsKey(player.getUniqueId()))
				.sorted(Comparator.comparing((Player player) -> counted.get(player.getUniqueId())).reversed())
				.collect(Collectors.toMap(player -> player, player -> counted.get(player.getUniqueId()), (first, _) -> first, LinkedHashMap::new));
	}

	void showBars() {
		if (hasBars) return;
		hasBars = true;
		script.every("mobs", BAR_TICKS, _ -> present.values().forEach(Present::showBar));
		script.onQuit(player -> present.values().forEach(each -> each.viewers.remove(player)));
	}

	void hideBars() {
		present.values().forEach(Present::hideBar);
	}

	/** One that's in a loaded part of a world. */
	private final class Present<T extends LivingEntity> {
		private final ScriptMob<T> kind;
		private final T mob;
		private final List<Task> habits = new ArrayList<>();
		private final Set<Player> viewers = new HashSet<>();
		/** Null until there's something to show. */
		private BossBar bar;

		private Present(ScriptMob<T> kind, T mob) {
			this.kind = kind;
			this.mob = mob;
		}

		private void start(ScriptMob.Habit<T> habit) {
			habits.add(script.every(kind.name, habit.ticks(), _ -> {
				// Dead ones lie there for a second.
				if (!mob.isDead()) habit.code().run(mob);
			}));
		}

		private void stop() {
			habits.forEach(Task::cancel);
			hideBar();
		}

		private void showBar() {
			if (kind.bossBar == null) return;
			Component name = Objects.requireNonNullElse(mob.customName(), Component.empty());
			float health = Math.clamp((float) script.platform().healthLeft(mob), 0, 1);
			if (bar == null) bar = BossBar.bossBar(name, health, kind.bossBar, BossBar.Overlay.PROGRESS);
			// It would send the same text again.
			if (!bar.name().equals(name)) bar.name(name);
			bar.progress(health).color(kind.bossBar);
			Location place = mob.getLocation();
			Set<Player> near = mob.getWorld().getPlayers().stream()
					.filter(player -> player.getLocation().distanceSquared(place) < BAR_REACH * BAR_REACH).collect(Collectors.toSet());
			for (Player player : near) if (viewers.add(player)) player.showBossBar(bar);
			viewers.removeIf(player -> {
				if (near.contains(player)) return false;
				player.hideBossBar(bar);
				return true;
			});
		}

		private void hideBar() {
			viewers.forEach(player -> player.hideBossBar(bar));
			viewers.clear();
		}
	}
}
