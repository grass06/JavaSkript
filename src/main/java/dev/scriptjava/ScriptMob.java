package dev.scriptjava;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Your own kind of mob. Chain what it has and what it does: {@code customMob("king", Zombie.class, "<gold>Zombie King")
 * .health(200).onDeath((player, king) -> ...)}. They have a mark that players can't see, so they're still the same after a
 * restart.
 *
 * @param <T> what it is without the script, like {@code Zombie}
 */
public final class ScriptMob<T extends LivingEntity> {
	/** Of all scripts. */
	static final Marks<ScriptMob<?>> ALL = new Marks<>("mob");
	/** How low its health ever was, in percent. */
	private static final NamespacedKey LOWEST = new NamespacedKey(Marks.NAMESPACE, "lowest-health");

	private record Drop(ItemStack item, double percent) {}

	/** Something that it does again and again. */
	record Habit<T>(long ticks, ThingCallback<T> code) {}

	final ScriptRuntime script;
	final String name;
	final Class<T> type;
	private final String title;
	/** The script's own changes to a new one, or null. */
	private final Consumer<? super T> look;
	/** 0 for as much as usual. */
	private double health;
	private double speed = 1;
	private double size = 1;
	/** Less than 0 for as much as usual. */
	private double damage = -1;
	private int xp = -1;
	private double naturalPercent;
	private boolean onlyOne;
	private final List<Drop> drops = new ArrayList<>();
	/** Null for none. */
	BossBar.Color bossBar;
	final List<Habit<T>> habits = new ArrayList<>();
	/** By percent, the highest first. */
	private final Map<Double, ThingCallback<T>> below = new TreeMap<>(Comparator.reverseOrder());

	/** Null for what it doesn't do. */
	private PlayerThingCallback<T> rightClick;
	private TwoThingsCallback<T, LivingEntity> hit;
	private boolean isHitting;
	private TwoThingsCallback<T, EntityDamageEvent> hurt;
	private ThingCallback<T> death;
	private PlayerThingCallback<T> deathByPlayer;

	ScriptMob(ScriptRuntime script, String name, Class<T> type, String title, Consumer<? super T> look) {
		if (HumanEntity.class.isAssignableFrom(type)) {
			throw new IllegalArgumentException("A player can't be a mob. Mannequin.class looks like one.");
		}
		this.script = script;
		this.name = Marks.name(name, "a mob", "king");
		this.type = type;
		this.title = title;
		this.look = look;
	}

	/** Makes a new one: {@code king.spawn(player.getLocation())}. It stays there, also when nobody is around. */
	public T spawn(Location place) {
		if (place.getWorld() == null) throw new IllegalArgumentException("This place has no world. Is the world's name right?");
		if (onlyOne) all().forEach(Entity::remove);
		return script.platform().spawnMob(place, type, mob -> {
			mob.setRemoveWhenFarAway(false);
			change(mob);
		});
	}

	/** Which one is the only one. */
	private String variable() {
		return "mob." + name;
	}

	/** Whether this one had to go when another one came. */
	boolean isTooMany(Entity mob) {
		return onlyOne && !mob.getUniqueId().toString().equals(Script.vars.getString(variable()));
	}

	/** Whether something is one of these: {@code king.is(event.getEntity())}. */
	public boolean is(Entity entity) {
		ScriptMob<?> found = entity == null ? null : ALL.of(entity.getPersistentDataContainer());
		return found != null && found.name.equals(name) && type.isInstance(entity);
	}

	/** Every one of them that's alive, in the parts of the worlds that are loaded: {@code king.all().size()}. */
	public List<T> all() {
		return script.mobs().all(this);
	}

	/** Makes a normal one into one of these. */
	private void change(T mob) {
		ALL.mark(mob.getPersistentDataContainer(), name);
		if (mob instanceof Ageable ageable) ageable.setAdult();
		if (!title.isEmpty()) {
			mob.customName(Script.textFor(null, title));
			mob.setCustomNameVisible(true);
		}
		script.platform().strengthen(mob, health, speed, size);
		if (look != null) look.accept(mob);
		if (onlyOne) Script.vars.set(variable(), mob.getUniqueId().toString());
	}

	/** For one that's about to appear by itself. */
	void maybeChange(LivingEntity mob) {
		if (naturalPercent <= 0 || mob.getType().getEntityClass() != type || onlyOne && !all().isEmpty()) return;
		if (Script.chance(naturalPercent)) script.run(name, () -> change(type.cast(mob)));
	}

	/** How much health it has. A zombie has 20, and that's 10 hearts. */
	public ScriptMob<T> health(double health) {
		if (!(health > 0)) throw new IllegalArgumentException("The health of a mob has to be more than 0.");
		this.health = health;
		return this;
	}

	/** How much one hit of it takes away from someone without armor. 2 is one heart. It also counts for its arrows. */
	public ScriptMob<T> damage(double damage) {
		this.damage = damage;
		return this;
	}

	/** Makes it faster or slower. 1 is normal, and 2 is twice as fast. */
	public ScriptMob<T> speed(double speed) {
		this.speed = speed;
		return this;
	}

	/** Makes it bigger or smaller. 1 is normal, and 2 is twice as big. */
	public ScriptMob<T> size(double size) {
		this.size = size;
		return this;
	}

	/** What it drops when it dies, instead of the usual things. Use it again for more. */
	public ScriptMob<T> drop(ItemStack item) {
		return drop(item, 100);
	}

	/** Something that it only drops sometimes: with 10, that's one of ten. */
	public ScriptMob<T> drop(ItemStack item, double percent) {
		drops.add(new Drop(item.clone(), percent));
		return this;
	}

	/** How much experience someone gets for killing it. */
	public ScriptMob<T> xp(int amount) {
		xp = amount;
		return this;
	}

	/** Shows its health at the top of the screen of players who are less than 50 blocks away. */
	public ScriptMob<T> bossBar(BossBar.Color color) {
		bossBar = color;
		if (script.isRunning()) script.mobs().showBars();
		return this;
	}

	/** Takes the old one away when a new one spawns, also when it's somewhere far away. Then there's never more than one. */
	public ScriptMob<T> onlyOne() {
		onlyOne = true;
		return this;
	}

	/** Makes some of the normal ones that appear by themselves into one of these: with 5, that's 5 of 100. */
	public ScriptMob<T> naturally(double percent) {
		naturalPercent = percent;
		return this;
	}

	/** Runs again and again for each one, as long as it's alive: {@code .every(seconds(10), king -> ...)}. */
	public ScriptMob<T> every(long ticks, ThingCallback<T> code) {
		Habit<T> habit = new Habit<>(ticks, code);
		habits.add(habit);
		if (script.isRunning()) script.mobs().start(this, habit);
		return this;
	}

	/** Runs when a player right clicks on it. It doesn't do anything else then, like showing the trades of a villager. */
	public ScriptMob<T> onRightClick(PlayerThingCallback<T> code) {
		rightClick = code;
		return this;
	}

	/** @return whether that's what these are for */
	boolean clicked(Player player, Entity mob, boolean isFirst) {
		if (rightClick == null) return false;
		if (isFirst) script.run(name, () -> rightClick.run(player, type.cast(mob)));
		return true;
	}

	/** Runs when it hits a player or another mob, also with an arrow: {@code (king, target) -> target.setFireTicks(60)}. */
	public ScriptMob<T> onHit(TwoThingsCallback<T, LivingEntity> code) {
		hit = code;
		return this;
	}

	void hits(Entity mob, EntityDamageByEntityEvent event) {
		if (damage >= 0) event.setDamage(damage);
		// Code that lets it hit again would never end.
		if (hit == null || isHitting || !(event.getEntity() instanceof LivingEntity target)) return;
		isHitting = true;
		script.run(name, () -> hit.run(type.cast(mob), target));
		isHitting = false;
	}

	/**
	 * Runs when something hurts it, just before it loses health: {@code (king, event) -> ... event.getDamage() ...}. With {@code
	 * event.setCancelled(true)} it doesn't lose any.
	 */
	public ScriptMob<T> onHurt(TwoThingsCallback<T, EntityDamageEvent> code) {
		hurt = code;
		return this;
	}

	void isHurt(EntityDamageEvent event) {
		if (hurt != null) script.run(name, () -> hurt.run(type.cast(event.getEntity()), event));
	}

	/** Runs once for each one, when it has less health left than that many percent: {@code .onHealthBelow(50, king -> ...)}. */
	public ScriptMob<T> onHealthBelow(double percent, ThingCallback<T> code) {
		below.put(percent, code);
		return this;
	}

	void healthFellTo(double percent, Entity entity) {
		if (below.isEmpty()) return;
		PersistentDataContainer data = entity.getPersistentDataContainer();
		Double before = data.get(LOWEST, PersistentDataType.DOUBLE);
		if (before != null && percent >= before) return;
		data.set(LOWEST, PersistentDataType.DOUBLE, percent);
		T mob = type.cast(entity);
		below.forEach((step, code) -> {
			if (percent >= step || before != null && before < step) return;
			// It doesn't have less health before the event is over.
			script.later(name, 0, () -> {
				if (!mob.isDead()) code.run(mob);
			});
		});
	}

	/** Who hurt one of them, and how much. Whoever did the most is first. Only players who are still online are in it. */
	public Map<Player, Double> hurtBy(T mob) {
		return script.mobs().hurtBy(mob);
	}

	/** Runs when it dies, whatever the reason is. */
	public ScriptMob<T> onDeath(ThingCallback<T> code) {
		death = code;
		return this;
	}

	/** Runs when a player kills it: {@code (player, king) -> broadcast(player.getName() + " killed the king!")}. */
	public ScriptMob<T> onDeath(PlayerThingCallback<T> code) {
		deathByPlayer = code;
		return this;
	}

	void dies(EntityDeathEvent event) {
		T mob = type.cast(event.getEntity());
		Player killer = mob.getKiller();
		if (!drops.isEmpty()) {
			event.getDrops().clear();
			for (Drop drop : drops) if (Script.chance(drop.percent)) event.getDrops().add(drop.item.clone());
		}
		if (xp >= 0 && killer != null) event.setDroppedExp(xp);
		if (death != null) script.run(name, () -> death.run(mob));
		if (deathByPlayer != null && killer != null) script.run(name, () -> deathByPlayer.run(killer, mob));
	}
}
