package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import dev.scriptjava.internal.ScriptClassLoader;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Husk;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityCombustByBlockEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.EntityTransformEvent.TransformReason;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Mobs that a script made up, like bosses. */
class MobTest extends RunningScriptTest {
	private final FakeWorld world = new FakeWorld("world");
	private final Location place = world.at(0, 64, 0);
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	private ScriptMob<Zombie> king;

	private void startWithKing() throws Throwable {
		start(script -> king = script.customMob("King", Zombie.class, "<gold>Zombie King"));
	}

	@AfterEach
	void close() {
		runtime.close();
	}

	private static FakeEntity fake(Entity entity) {
		return (FakeEntity) Proxy.getInvocationHandler(entity);
	}

	private Zombie normal() {
		return (Zombie) new FakeEntity(Zombie.class, place).entity();
	}

	private EntityDamageByEntityEvent hit(Entity attacker, Entity target, double damage, DamageCause cause) {
		DamageSource source = FakeWorld.proxy(DamageSource.class, (_, method, _) -> {
			if (method.getName().equals("getCausingEntity")) return attacker;
			throw new UnsupportedOperationException(method.toString());
		});
		EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(attacker, target, cause, source,
				new HashMap<>(Map.of(DamageModifier.BASE, damage)), new HashMap<>(Map.of(DamageModifier.BASE, _ -> -0.0)), false);
		platform.fire(event);
		if (!event.isCancelled() && target instanceof LivingEntity && !(target instanceof Player)) fake(target).health -= event.getFinalDamage();
		return event;
	}

	private EntityDeathEvent kill(Entity mob, FakeSender killer) {
		fake(mob).killer = killer == null ? null : killer.player();
		fake(mob).health = 0;
		EntityDeathEvent event = new EntityDeathEvent((LivingEntity) mob, null, new ArrayList<>(List.of(new FakeItem("flesh"))), 5);
		platform.fire(event);
		return event;
	}

	private void remove(Entity mob, EntityRemoveEvent.Cause cause) {
		fake(mob).there = false;
		platform.fire(new EntityRemoveEvent(mob, cause));
	}

	@Test
	void aNewOneIsLikeTheScriptSays() throws Throwable {
		start(script -> king = script.customMob("King", Zombie.class, "<gold>Zombie King", zombie -> {
			heard.add("dressed " + FakeSender.plain(zombie.customName()));
			zombie.setCanBreakDoors(true);
		}).health(200).speed(1.5).size(2));
		Zombie zombie = king.spawn(place);
		Map<String, Object> changes = fake(zombie).changes;
		assertEquals(List.of("dressed Zombie King"), heard);
		assertEquals(Component.text("Zombie King", NamedTextColor.GOLD), changes.get("customName"));
		assertEquals(true, changes.get("setCustomNameVisible"));
		assertEquals("200.0 health, speed 1.5, size 2.0", changes.get("strength"));
		assertTrue(changes.containsKey("setAdult"));
		assertEquals(false, changes.get("setRemoveWhenFarAway"));
		assertEquals(true, changes.get("setCanBreakDoors"));
		assertTrue(king.is(zombie));
		assertFalse(king.is(normal()));
		assertFalse(king.is(steve.player()));
		assertFalse(king.is(null));
		assertEquals(List.of(zombie), king.all());
		fake(zombie).health = 0;
		assertEquals(List.of(), king.all());
	}

	@Test
	void staysItselfWhenTheScriptReloads() throws Throwable {
		startWithKing();
		Zombie zombie = king.spawn(place);
		platform.spawnMob(place, Zombie.class, _ -> {});
		runtime.close();
		assertNull(Script.customMob("king"));
		assertTrue(fake(zombie).there);
		runtime = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(script -> king = script.customMob("king", Zombie.class, "").onDeath(mob -> heard.add("dead")));
		assertSame(king, Script.customMob("King"));
		assertEquals(List.of(zombie), king.all());
		assertTrue(king.is(zombie));
		kill(zombie, null);
		assertEquals(List.of("dead"), heard);
	}

	@Test
	void onlyTheOnesInLoadedChunksAreThere() throws Throwable {
		startWithKing();
		king.every(20, _ -> heard.add("magic"));
		Zombie zombie = king.spawn(place);
		platform.tick(19);
		assertEquals(List.of(), heard);
		platform.tick(1);
		assertEquals(List.of("magic"), heard);
		remove(zombie, EntityRemoveEvent.Cause.UNLOAD);
		assertEquals(List.of(), king.all());
		platform.tick(40);
		assertEquals(1, heard.size());
		fake(zombie).there = true;
		platform.fire(new EntityAddToWorldEvent(zombie, world.world()));
		platform.fire(new EntityAddToWorldEvent(normal(), world.world()));
		assertEquals(List.of(zombie), king.all());
		platform.tick(20);
		assertEquals(2, heard.size());
		// Nothing after it's dead, although it still lies there for a second.
		kill(zombie, null);
		platform.tick(20);
		assertEquals(2, heard.size());
	}

	@Test
	void everyAlsoCountsForTheOnesThatWereThere() throws Throwable {
		startWithKing();
		king.spawn(place);
		runtime.close();
		runtime = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(script -> script.customMob("king", Zombie.class, "").every(10, _ -> heard.add("magic")));
		platform.tick(10);
		assertEquals(List.of("magic"), heard);
	}

	@Test
	void someOfTheNormalOnesAreThis() throws Throwable {
		start(script -> {
			king = script.customMob("king", Zombie.class, "King").naturally(100);
			script.customMob("other", Husk.class, "Other").naturally(0);
		});
		for (SpawnReason reason : List.of(SpawnReason.SPAWNER, SpawnReason.CUSTOM, SpawnReason.NATURAL)) {
			Zombie zombie = normal();
			platform.fire(new CreatureSpawnEvent(zombie, reason));
			assertEquals(reason == SpawnReason.NATURAL, king.is(zombie));
			assertEquals(reason == SpawnReason.NATURAL, fake(zombie).changes.containsKey("customName"));
			// These go away again when nobody is around.
			assertFalse(fake(zombie).changes.containsKey("setRemoveWhenFarAway"));
		}
		// Husks are zombies too, but they're not the same.
		Husk husk = (Husk) new FakeEntity(Husk.class, place).entity();
		platform.fire(new CreatureSpawnEvent(husk, SpawnReason.NATURAL));
		assertFalse(king.is(husk));
	}

	@Test
	void thereCanBeOnlyOne() throws Throwable {
		start(script -> king = script.customMob("king", Zombie.class, "King").onlyOne());
		Zombie first = king.spawn(place);
		Zombie second = king.spawn(place);
		assertFalse(fake(first).there);
		assertEquals(List.of(second), king.all());
		// Nobody is near the second one when the third one comes.
		remove(second, EntityRemoveEvent.Cause.UNLOAD);
		Zombie third = king.spawn(place);
		runtime.close();
		runtime = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(script -> king = script.customMob("king", Zombie.class, "King").onlyOne());
		fake(second).there = true;
		platform.fire(new EntityAddToWorldEvent(second, world.world()));
		assertEquals(List.of(third), king.all());
		platform.tick(1);
		assertFalse(fake(second).there);
		assertTrue(fake(third).there);
		// The ones that appear by themselves wait until it's their turn.
		king.naturally(100);
		for (boolean isFree : new boolean[] {false, true}) {
			Zombie natural = normal();
			if (isFree) remove(third, EntityRemoveEvent.Cause.DEATH);
			platform.fire(new CreatureSpawnEvent(natural, SpawnReason.NATURAL));
			platform.fire(new EntityAddToWorldEvent(natural, world.world()));
			platform.tick(1);
			assertEquals(isFree, king.is(natural));
			assertTrue(fake(natural).there);
		}
	}

	@Test
	void hitsAsHardAsTheScriptSays() throws Throwable {
		startWithKing();
		king.onHit((zombie, target) -> heard.add(zombie + " hit " + target));
		Zombie zombie = king.spawn(place);
		assertEquals(3, hit(zombie, steve.player(), 3, DamageCause.ENTITY_ATTACK).getDamage());
		king.damage(12);
		assertEquals(12, hit(zombie, steve.player(), 3, DamageCause.ENTITY_ATTACK).getDamage());
		assertEquals(12, hit(zombie, normal(), 3, DamageCause.PROJECTILE).getDamage());
		assertEquals(List.of("Zombie hit Steve", "Zombie hit Steve", "Zombie hit Zombie"), heard);
		// It didn't do that itself.
		assertEquals(1, hit(zombie, steve.player(), 1, DamageCause.THORNS).getDamage());
		assertEquals(3, hit(normal(), steve.player(), 3, DamageCause.ENTITY_ATTACK).getDamage());
		assertEquals(3, heard.size());
	}

	/** Otherwise this code would start itself again and again. */
	@Test
	void damageFromCodeIsNoHit() throws Throwable {
		startWithKing();
		king.damage(12).onHit((zombie, target) -> heard.add("more: " + hit(zombie, target, 4, DamageCause.ENTITY_ATTACK).getDamage()));
		Zombie zombie = king.spawn(place);
		assertEquals(12, hit(zombie, steve.player(), 3, DamageCause.ENTITY_ATTACK).getDamage());
		assertEquals(List.of("more: 4.0"), heard);
		runtime.later("later", 1, () -> heard.add("later: " + hit(zombie, steve.player(), 5, DamageCause.ENTITY_ATTACK).getDamage()));
		platform.tick(1);
		assertEquals(List.of("more: 4.0", "later: 5.0"), heard);
		assertEquals(12, hit(zombie, steve.player(), 3, DamageCause.ENTITY_ATTACK).getDamage());
	}

	@Test
	void codeCanSayNoToDamage() throws Throwable {
		startWithKing();
		king.onHurt((zombie, event) -> {
			heard.add("hurt " + event.getDamage());
			event.setCancelled(event.getCause() == DamageCause.PROJECTILE);
		});
		Zombie zombie = king.spawn(place);
		assertTrue(hit(steve.player(), zombie, 5, DamageCause.PROJECTILE).isCancelled());
		assertFalse(hit(steve.player(), zombie, 6, DamageCause.ENTITY_ATTACK).isCancelled());
		assertFalse(hit(steve.player(), normal(), 7, DamageCause.PROJECTILE).isCancelled());
		assertEquals(List.of("hurt 5.0", "hurt 6.0"), heard);
		platform.online.add(steve.player());
		assertEquals(Map.of(steve.player(), 6.0), king.hurtBy(zombie));
	}

	@Test
	void knowsWhoHurtItMost() throws Throwable {
		startWithKing();
		king.health(100);
		platform.online.addAll(List.of(steve.player(), alex.player()));
		Zombie zombie = king.spawn(place);
		assertEquals(Map.of(), king.hurtBy(zombie));
		hit(steve.player(), zombie, 10, DamageCause.ENTITY_ATTACK);
		hit(alex.player(), zombie, 15, DamageCause.PROJECTILE);
		hit(normal(), zombie, 50, DamageCause.ENTITY_ATTACK);
		assertEquals(List.of(alex.player(), steve.player()), List.copyOf(king.hurtBy(zombie).keySet()));
		// Only what was left counts.
		hit(steve.player(), zombie, 1000, DamageCause.ENTITY_ATTACK);
		assertEquals(List.of(steve.player(), alex.player()), List.copyOf(king.hurtBy(zombie).keySet()));
		assertEquals(Map.of(steve.player(), 35.0, alex.player(), 15.0), king.hurtBy(zombie));
		platform.online.remove(alex.player());
		alex.online = false;
		assertEquals(Map.of(steve.player(), 35.0), king.hurtBy(zombie));
		remove(zombie, EntityRemoveEvent.Cause.UNLOAD);
		assertEquals(1, king.hurtBy(zombie).size());
		remove(zombie, EntityRemoveEvent.Cause.DEATH);
		assertEquals(Map.of(), king.hurtBy(zombie));
	}

	@Test
	void codeRunsOnceWhenItsHealthGetsLow() throws Throwable {
		startWithKing();
		king.health(100).onHealthBelow(50, _ -> heard.add("half")).onHealthBelow(20, _ -> heard.add("almost dead"));
		Zombie zombie = king.spawn(place);
		hit(steve.player(), zombie, 50, DamageCause.ENTITY_ATTACK);
		platform.tick(1);
		assertEquals(List.of(), heard);
		hit(steve.player(), zombie, 1, DamageCause.ENTITY_ATTACK);
		// Its health is really lower then, and not only soon.
		assertEquals(List.of(), heard);
		platform.tick(1);
		assertEquals(List.of("half"), heard);
		fake(zombie).health = 100;
		hit(steve.player(), zombie, 60, DamageCause.ENTITY_ATTACK);
		platform.tick(1);
		assertEquals(List.of("half"), heard);
		hit(steve.player(), zombie, 30, DamageCause.ENTITY_ATTACK);
		platform.tick(1);
		assertEquals(List.of("half", "almost dead"), heard);
		// One that's dead at once doesn't do anything any more.
		Zombie other = king.spawn(place);
		hit(steve.player(), other, 100, DamageCause.ENTITY_ATTACK);
		platform.tick(1);
		assertEquals(2, heard.size());
	}

	@Test
	void dropsWhatTheScriptSays() throws Throwable {
		startWithKing();
		EntityDeathEvent usual = kill(king.spawn(place), steve);
		assertEquals("[flesh]", usual.getDrops().toString());
		assertEquals(5, usual.getDroppedExp());
		ItemStack gold = new FakeItem("gold");
		king.drop(gold).drop(new FakeItem("nothing"), 0).drop(new FakeItem("sword"), 100).xp(300);
		EntityDeathEvent event = kill(king.spawn(place), steve);
		assertEquals("[gold, sword]", event.getDrops().toString());
		assertEquals(300, event.getDroppedExp());
		// Without a player, it's like with other mobs.
		assertEquals(5, kill(king.spawn(place), null).getDroppedExp());
		assertEquals("[flesh]", kill(normal(), steve).getDrops().toString());
	}

	@Test
	void codeRunsWhenItDies() throws Throwable {
		startWithKing();
		king.onDeath(zombie -> heard.add(zombie + " died")).onDeath((player, zombie) -> heard.add(player.getName() + " killed " + zombie));
		kill(king.spawn(place), null);
		kill(king.spawn(place), steve);
		kill(normal(), steve);
		assertEquals(List.of("Zombie died", "Zombie died", "Steve killed Zombie"), heard);
	}

	@Test
	void rightClicksRunCode() throws Throwable {
		startWithKing();
		Zombie zombie = king.spawn(place);
		assertFalse(click(zombie, EquipmentSlot.HAND).isCancelled());
		king.onRightClick((player, mob) -> heard.add(player.getName() + " clicked"));
		assertTrue(click(zombie, EquipmentSlot.HAND).isCancelled());
		assertTrue(click(zombie, EquipmentSlot.OFF_HAND).isCancelled());
		assertFalse(click(normal(), EquipmentSlot.HAND).isCancelled());
		// The trades of a villager would open with this one.
		PlayerInteractEntityEvent second = new PlayerInteractEntityEvent(steve.player(), zombie, EquipmentSlot.HAND);
		platform.fire(second);
		assertTrue(second.isCancelled());
		assertEquals(List.of("Steve clicked"), heard);
	}

	private PlayerInteractAtEntityEvent click(Entity entity, EquipmentSlot hand) {
		PlayerInteractAtEntityEvent event = new PlayerInteractAtEntityEvent(steve.player(), entity, new Vector(), hand);
		platform.fire(event);
		return event;
	}

	@Test
	void playersNearbySeeItsHealth() throws Throwable {
		startWithKing();
		king.health(200).bossBar(BossBar.Color.RED);
		steve.place = world.at(30, 64, 0);
		alex.place = world.at(80, 64, 0);
		world.entities.addAll(List.of(steve.player(), alex.player()));
		Zombie zombie = king.spawn(place);
		platform.tick(5);
		BossBar bar = steve.bossBars.getFirst();
		assertEquals(Component.text("Zombie King", NamedTextColor.GOLD), bar.name());
		assertEquals(1, bar.progress());
		assertEquals(BossBar.Color.RED, bar.color());
		assertEquals(List.of(), alex.bossBars);
		hit(steve.player(), zombie, 50, DamageCause.ENTITY_ATTACK);
		steve.place = alex.place;
		alex.place = world.at(0, 64, 0);
		zombie.customName(Component.text("Angry King"));
		platform.tick(5);
		assertEquals(List.of(), steve.bossBars);
		assertEquals(List.of(bar), alex.bossBars);
		assertEquals(0.75f, bar.progress());
		assertEquals(Component.text("Angry King"), bar.name());
		remove(zombie, EntityRemoveEvent.Cause.DEATH);
		assertEquals(List.of(), alex.bossBars);
		king.spawn(place);
		platform.tick(5);
		assertEquals(1, alex.bossBars.size());
		runtime.close();
		assertEquals(List.of(), alex.bossBars);
	}

	@Test
	void doesNotTurnIntoSomethingElse() throws Throwable {
		startWithKing();
		for (TransformReason reason : List.of(TransformReason.DROWNED, TransformReason.SPLIT)) {
			for (Entity mob : List.of(king.spawn(place), normal())) {
				EntityTransformEvent event = new EntityTransformEvent(mob, List.of(normal()), reason);
				platform.fire(event);
				// A slime that dies has small ones, but it's still dead.
				assertEquals(king.is(mob) && reason == TransformReason.DROWNED, event.isCancelled());
			}
		}
	}

	@Test
	void theSunDoesNotBurnIt() throws Throwable {
		startWithKing();
		Zombie zombie = king.spawn(place);
		EntityCombustEvent sun = new EntityCombustEvent(zombie, 8f);
		platform.fire(sun);
		assertTrue(sun.isCancelled());
		EntityCombustEvent lava = new EntityCombustByBlockEvent(null, zombie, 8f);
		platform.fire(lava);
		assertFalse(lava.isCancelled());
		EntityCombustEvent other = new EntityCombustEvent(normal(), 8f);
		platform.fire(other);
		assertFalse(other.isCancelled());
	}

	@Test
	void mistakesAreExplained() throws Throwable {
		start(script -> {
			king = script.customMob("king", Zombie.class, "");
			assertEquals("'my king' can't be the name of a mob. Use one word, like \"king\".",
					message(() -> script.customMob("my king", Zombie.class, "")));
			assertEquals("A player can't be a mob. Mannequin.class looks like one.", message(() -> script.customMob("bob", Player.class, "")));
		});
		assertEquals("The health of a mob has to be more than 0.", message(() -> king.health(0)));
		assertEquals("This place has no world. Is the world's name right?", message(() -> king.spawn(new Location(null, 0, 0, 0))));
	}

	private static String message(org.junit.jupiter.api.function.Executable code) {
		return assertThrows(IllegalArgumentException.class, code).getMessage();
	}

	@Test
	void infoShowsThem() throws Throwable {
		start(script -> Stream.of("king", "guard").forEach(name -> script.customMob(name, Zombie.class, "")));
		assertEquals(Map.of("Mobs", List.of("guard", "king")), runtime.parts());
	}

	@Test
	void afterItIsClosedNothingRuns() throws Throwable {
		TestScript script = start(_ -> {});
		runtime.close();
		ScriptMob<Cow> cow = script.customMob("cow", Cow.class, "").every(1, _ -> heard.add("every")).bossBar(BossBar.Color.BLUE);
		Cow spawned = cow.spawn(place);
		platform.tick(10);
		assertEquals(List.of(), heard);
		assertEquals(List.of(), platform.listeners);
		assertTrue(spawned.isValid());
	}
}
