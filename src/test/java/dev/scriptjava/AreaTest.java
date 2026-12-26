package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.ExplosionResult;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTargetEvent.TargetReason;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;

/** Boxes of blocks that know who's in there. */
class AreaTest extends RunningScriptTest {
	private final FakeWorld world = new FakeWorld("world");
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex", "my.build");
	private Area area;

	private void startWithArea() throws Throwable {
		start(script -> area = script.area(world.at(10.7, 60, -3), world.at(8, 62.5, 1)));
	}

	@Test
	void aWholeWorldIsAnAreaToo() throws Throwable {
		start(script -> area = script.area(world.world()));
		assertEquals("all of world", area.toString());
		for (Location in : List.of(world.at(8, 60, -3), world.at(20_000_000, 5000, -20_000_000), world.at(0, -500, 0))) assertTrue(area.contains(in));
		assertFalse(area.contains(new FakeWorld("nether").at(8, 60, -3)));
		assertTrue(area.contains(world.block(10, 62, 1)));
		for (Runnable tooMuch : List.<Runnable>of(area::blocks, () -> area.fill(Material.AIR), area::randomSpot, () -> area.save("world"))) {
			String message = assertThrows(IllegalStateException.class, tooMuch::run).getMessage();
			assertEquals("A whole world is too big for that. Take an area in it: area(corner, otherCorner).", message);
		}
	}

	private static void put(FakeSender who, Location place) {
		who.place = place;
	}

	@Test
	void theCornersAreInIt() throws Throwable {
		startWithArea();
		assertEquals("8 60 -3 to 10 62 1 in world", area.toString());
		for (Location in : List.of(world.at(8, 60, -3), world.at(10.99, 62.99, 1.99))) assertTrue(area.contains(in), in.toString());
		for (Location out : List.of(world.at(7.99, 60, 0), world.at(11, 60, 0), world.at(9, 59.9, 0), world.at(9, 63, 0), world.at(9, 60, -3.01),
				world.at(9, 60, 2), new FakeWorld("nether").at(9, 60, 0), new Location(null, 9, 60, 0))) {
			assertFalse(area.contains(out), out.toString());
		}
		assertTrue(area.contains(world.block(10, 62, 1)));
		assertFalse(area.contains(world.block(11, 62, 1)));
		assertEquals(world.at(9.5, 61.5, -0.5), area.center());
		area.fullHeight();
		assertTrue(area.contains(world.at(9, -64, 0)));
		assertTrue(area.contains(world.at(9, 319.9, 0)));
		assertFalse(area.contains(world.at(9, 320, 0)));
	}

	@Test
	void aPlaceHasAnAreaAroundIt() throws Throwable {
		start(script -> area = script.area(world.at(10.7, 60, -3.2), 2));
		assertEquals("8 58 -6 to 12 62 -2 in world", area.toString());
	}

	@Test
	void saysWhatIsWrongWithTheCorners() throws Throwable {
		start(script -> {
			assertMistake("One of the corners isn't there (null).", () -> script.area(world.at(0, 0, 0), null));
			assertMistake("The middle isn't there (null).", () -> script.area((Location) null, 5));
			assertMistake("The corners are in different worlds.", () -> script.area(world.at(0, 0, 0), new FakeWorld("nether").at(0, 0, 0)));
			assertMistake("This world isn't there. Is its name right?", () -> script.area(null, 0, 0, 0, 1, 1, 1));
		});
	}

	private static void assertMistake(String message, org.junit.jupiter.api.function.Executable code) {
		assertEquals(message, assertThrows(IllegalArgumentException.class, code).getMessage());
	}

	@Test
	void noticesWhoComesAndGoes() throws Throwable {
		start(script -> script.area(world.world(), 0, 0, 0, 9, 9, 9)
				.onEnter(player -> heard.add("in " + player.getName())).onLeave(player -> heard.add("out " + player.getName())));
		put(steve, world.at(5, 5, 5));
		put(alex, world.at(20, 5, 5));
		platform.online.addAll(List.of(steve.player(), alex.player()));
		platform.tick(3);
		assertEquals(List.of("in Steve"), heard);
		put(steve, world.at(-1, 5, 5));
		put(alex, world.at(9.5, 9.5, 9.5));
		platform.tick(1);
		assertEquals(List.of("in Steve", "out Steve", "in Alex"), heard);
		platform.fire(new PlayerQuitEvent(alex.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		platform.online.remove(alex.player());
		platform.tick(3);
		assertEquals("out Alex", heard.getLast());
		assertEquals(4, heard.size());
	}

	@Test
	void leavingOneAreaComesBeforeEnteringTheNext() throws Throwable {
		start(script -> {
			for (int x : List.of(0, 10)) {
				script.area(world.world(), x, 0, 0, x + 9, 9, 9).onEnter(_ -> heard.add("in " + x)).onLeave(_ -> heard.add("out " + x));
			}
		});
		platform.online.add(steve.player());
		put(steve, world.at(15, 5, 5));
		platform.tick(1);
		put(steve, world.at(5, 5, 5));
		platform.tick(1);
		assertEquals(List.of("in 10", "out 10", "in 0"), heard);
	}

	@Test
	void aRemovedAreaDoesNothing() throws Throwable {
		startWithArea();
		area.onEnter(player -> heard.add(player.getName())).protect("my.build");
		area.remove();
		put(steve, world.at(9, 61, 0));
		platform.online.add(steve.player());
		platform.tick(3);
		assertEquals(List.of(), heard);
		assertFalse(fire(new BlockBreakEvent(world.block(9, 61, 0), steve.player())));
	}

	@Test
	void anErrorOnlyStopsItsOwnCode() throws Throwable {
		start(script -> {
			script.area(world.world(), 0, 0, 0, 9, 9, 9).onEnter(_ -> {
				throw new IllegalStateException("oops");
			});
			script.area(world.world(), 0, 0, 0, 9, 9, 9).onEnter(_ -> heard.add("second"));
		});
		platform.online.add(steve.player());
		put(steve, world.at(5, 5, 5));
		platform.tick(5);
		assertEquals(List.of("second"), heard);
		assertEquals(1, platform.logged().size());
		assertTrue(platform.logged().getFirst().contains("(area): IllegalStateException: oops"), platform.logged().toString());
	}

	@Test
	void knowsWhoAndWhatIsInThere() throws Throwable {
		startWithArea();
		Entity cow = new FakeEntity(Cow.class, world.at(9, 60, 0)).entity();
		put(steve, world.at(9, 61, 0));
		put(alex, world.at(9, 70, 0));
		world.entities.addAll(List.of(steve.player(), alex.player(), cow));
		assertEquals(List.of(steve.player()), area.players());
		assertEquals(List.of(steve.player(), cow), area.entities());
	}

	@Test
	void goesThroughAllBlocksFromTheBottomToTheTop() throws Throwable {
		startWithArea();
		List<Block> blocks = area.blocks();
		assertEquals(3 * 3 * 5, blocks.size());
		assertEquals("8 60 -3", blocks.getFirst().toString());
		assertEquals("9 60 -3", blocks.get(1).toString());
		assertEquals("8 60 -2", blocks.get(3).toString());
		assertEquals("10 62 1", blocks.getLast().toString());
		Set<String> places = new HashSet<>();
		for (Block block : blocks) places.add(block.toString());
		assertEquals(45, places.size());
		area.fill(Material.STONE);
		assertEquals(45, world.blocks.size());
		assertTrue(blocks.contains(Script.random(blocks)));
	}

	@Test
	void findsAPlaceToStand() throws Throwable {
		startWithArea();
		assertNull(area.randomSpot());
		// Lava below, water, no room for the head, fire, and one that's fine: the ground can be just below the area.
		world.block(8, 59, -3).setType(Material.MAGMA_BLOCK);
		world.block(9, 59, 0).setType(Material.STONE);
		world.block(9, 60, 0).setType(Material.WATER);
		world.block(10, 60, 0).setType(Material.STONE);
		world.block(10, 62, 0).setType(Material.STONE);
		world.block(10, 63, 0).setType(Material.STONE);
		world.block(8, 59, 1).setType(Material.STONE);
		world.block(8, 60, 1).setType(Material.FIRE);
		world.block(10, 59, 1).setType(Material.STONE);
		assertEquals(world.at(10.5, 60, 1.5), area.randomSpot());
	}

	@Test
	void showsItsEdges() throws Throwable {
		startWithArea();
		put(steve, world.at(9, 61, 0));
		area.outline(steve.player(), 25);
		platform.tick(1);
		// 4 edges in each direction, of 3, 3 and 5 blocks with 2 dots each, and one more at the end.
		assertEquals(4 * (7 + 7 + 11), steve.particles.size());
		assertTrue(steve.particles.containsAll(List.of(world.at(8, 60, -3), world.at(11, 63, 2), world.at(9.5, 63, 2), world.at(8, 61.5, 2))));
		assertFalse(steve.particles.contains(world.at(9.5, 61.5, 2)));
		platform.tick(100);
		assertEquals(3 * 100, steve.particles.size());

		// Someone in another world, and an area that's bigger than anyone can see.
		steve.particles.clear();
		put(steve, new FakeWorld("nether").at(9, 61, 0));
		area.outline(steve.player(), 25);
		platform.tick(100);
		assertEquals(0, steve.particles.size());
		put(steve, world.at(9, 61, 0));
		area.fullHeight().outline(steve.player(), 1);
		platform.tick(1);
		assertEquals(4 * 129, steve.particles.size());
		area.outline(steve.player(), Long.MAX_VALUE);
		steve.online = false;
		platform.tick(2);
		assertEquals(List.of(), platform.tasks);
	}

	@Test
	void savesItsBlocks() throws Throwable {
		startWithArea();
		area.save("arena");
		area.restore("arena");
		assertEquals(List.of("arena 8 60 -3 3x3x5", "back arena 8 60 -3"), platform.savedBlocks);
	}

	@Test
	void onlySomeCanChangeWhatIsProtected() throws Throwable {
		start(script -> {
			area = script.area(world.world(), 0, 0, 0, 9, 9, 9).protect("my.build");
			script.on(BlockBreakEvent.class, event -> heard.add(event.getPlayer().getName() + " " + event.isCancelled()));
			script.on(BlockBreakEvent.class, EventPriority.HIGH, event -> event.setCancelled(event.isCancelled() && event.getBlock().getX() != 5));
		});
		Block in = world.block(9, 9, 9);
		Block out = world.block(10, 9, 9);
		assertTrue(fire(new BlockBreakEvent(in, steve.player())));
		assertFalse(fire(new BlockBreakEvent(in, alex.player())));
		assertFalse(fire(new BlockBreakEvent(out, steve.player())));
		assertEquals(List.of("Steve true", "Alex false", "Steve false"), heard);
		// A script can still allow it.
		assertFalse(fire(new BlockBreakEvent(world.block(5, 5, 5), steve.player())));
	}

	@Test
	void nothingElseChangesWhatIsProtected() throws Throwable {
		start(script -> script.area(world.world(), 0, 0, 0, 9, 9, 9).protect("my.build"));
		Block in = world.block(9, 9, 9);
		Block out = world.block(10, 9, 9);
		Block farm = world.block(1, 1, 1);
		farm.setType(Material.FARMLAND);
		assertTrue(fire(new PlayerInteractEvent(steve.player(), Action.PHYSICAL, null, farm, BlockFace.SELF)));
		assertFalse(fire(new PlayerInteractEvent(steve.player(), Action.PHYSICAL, null, in, BlockFace.SELF)));
		assertFalse(fire(new PlayerInteractEvent(steve.player(), Action.RIGHT_CLICK_BLOCK, null, farm, BlockFace.UP)));

		assertTrue(fire(new EntityChangeBlockEvent(new FakeEntity(Sheep.class, world.at(1, 1, 1)).entity(), in, null)));
		assertFalse(fire(new EntityChangeBlockEvent(new FakeEntity(FallingBlock.class, world.at(1, 1, 1)).entity(), in, null)));
		assertTrue(fire(new EntityChangeBlockEvent(steve.player(), in, null)));
		assertFalse(fire(new EntityChangeBlockEvent(alex.player(), in, null)));

		assertTrue(fire(new BlockFromToEvent(out, in)));
		assertFalse(fire(new BlockFromToEvent(in, world.block(9, 8, 9))));
		assertFalse(fire(new BlockFromToEvent(in, out)));

		EntityExplodeEvent explosion = new EntityExplodeEvent(new FakeEntity(TNTPrimed.class, world.at(10, 9, 9)).entity(), world.at(10, 9, 9),
				new ArrayList<>(List.of(in, out)), 1, ExplosionResult.DESTROY);
		assertFalse(fire(explosion));
		assertEquals(List.of(out), explosion.blockList());

		// From outside it can't push something in, or only its head.
		Block piston = world.block(12, 9, 9);
		assertTrue(fire(new BlockPistonExtendEvent(piston, List.of(world.block(11, 9, 9), out), BlockFace.WEST)));
		assertTrue(fire(new BlockPistonExtendEvent(out, List.of(), BlockFace.WEST)));
		assertFalse(fire(new BlockPistonExtendEvent(piston, List.of(world.block(11, 9, 9)), BlockFace.WEST)));
		assertFalse(fire(new BlockPistonExtendEvent(in, List.of(world.block(8, 9, 9)), BlockFace.WEST)));
	}

	private static EntityDamageEvent hurt(Entity who, DamageCause cause) {
		return new EntityDamageEvent(who, cause, null, new HashMap<>(Map.of(DamageModifier.BASE, 1.0)),
				new HashMap<>(Map.of(DamageModifier.BASE, damage -> -0.0)));
	}

	private static EntityDamageEvent hit(Entity attacker, Entity who) {
		return new EntityDamageByEntityEvent(attacker, who, DamageCause.ENTITY_ATTACK, null, new HashMap<>(Map.of(DamageModifier.BASE, 1.0)),
				new HashMap<>(Map.of(DamageModifier.BASE, damage -> -0.0)), false);
	}

	@Test
	void nobodyGetsHurtWhereItsPeaceful() throws Throwable {
		start(script -> script.area(world.world(), 0, 0, 0, 9, 9, 9).peaceful());
		put(steve, world.at(5, 5, 5));
		put(alex, world.at(20, 5, 5));
		assertTrue(fire(hurt(steve.player(), DamageCause.FALL)));
		assertFalse(fire(hurt(alex.player(), DamageCause.FALL)));
		assertFalse(fire(hurt(steve.player(), DamageCause.VOID)), "nobody should fall forever");
		assertFalse(fire(hurt(steve.player(), DamageCause.KILL)));
		assertFalse(fire(hurt(new FakeEntity(Cow.class, world.at(5, 5, 5)).entity(), DamageCause.FALL)));

		assertTrue(fire(hit(alex.player(), steve.player())));
		assertTrue(fire(hit(steve.player(), alex.player())), "also not from in there");
		FakeEntity arrow = new FakeEntity(Arrow.class, world.at(15, 5, 5));
		arrow.shooter = steve.player();
		assertTrue(fire(hit(arrow.entity(), alex.player())));
		arrow.shooter = null;
		assertFalse(fire(hit(arrow.entity(), alex.player())));
		assertFalse(fire(hit(steve.player(), new FakeEntity(Cow.class, world.at(5, 5, 5)).entity())));
	}

	@Test
	void nobodyGetsHungryWhereItsPeaceful() throws Throwable {
		start(script -> script.area(world.world(), 0, 0, 0, 9, 9, 9).peaceful());
		put(steve, world.at(5, 5, 5));
		put(alex, world.at(20, 5, 5));
		assertTrue(fire(new FoodLevelChangeEvent(steve.player(), 19)));
		assertFalse(fire(new FoodLevelChangeEvent(alex.player(), 19)));
		steve.food = 10;
		assertFalse(fire(new FoodLevelChangeEvent(steve.player(), 15)), "eating still works");
	}

	@Test
	void monstersStayAwayWhereItsPeaceful() throws Throwable {
		start(script -> script.area(world.world(), 0, 0, 0, 9, 9, 9).peaceful());
		LivingEntity zombie = (LivingEntity) new FakeEntity(Zombie.class, world.at(5, 5, 5)).entity();
		LivingEntity cow = (LivingEntity) new FakeEntity(Cow.class, world.at(5, 5, 5)).entity();
		LivingEntity outside = (LivingEntity) new FakeEntity(Zombie.class, world.at(20, 5, 5)).entity();
		assertTrue(fire(new CreatureSpawnEvent(zombie, SpawnReason.NATURAL)));
		assertTrue(fire(new CreatureSpawnEvent(zombie, SpawnReason.SPAWNER)));
		for (SpawnReason asked : List.of(SpawnReason.COMMAND, SpawnReason.CUSTOM, SpawnReason.SPAWNER_EGG)) {
			assertFalse(fire(new CreatureSpawnEvent(zombie, asked)), asked + "");
		}
		assertFalse(fire(new CreatureSpawnEvent(cow, SpawnReason.NATURAL)));
		assertFalse(fire(new CreatureSpawnEvent(outside, SpawnReason.NATURAL)));

		put(steve, world.at(5, 5, 5));
		put(alex, world.at(20, 5, 5));
		assertTrue(fire(new EntityTargetEvent(outside, steve.player(), TargetReason.CLOSEST_PLAYER)));
		assertFalse(fire(new EntityTargetEvent(outside, alex.player(), TargetReason.CLOSEST_PLAYER)));
		assertFalse(fire(new EntityTargetEvent(zombie, null, TargetReason.FORGOT_TARGET)));
	}

	@Test
	void onlySomeCanGoIn() throws Throwable {
		start(script -> script.area(world.world(), 0, 0, 0, 9, 9, 9).onlyFor("my.build", "<red>No!")
				.onEnter(player -> heard.add("in " + player.getName())));
		platform.online.addAll(List.of(steve.player(), alex.player()));
		put(steve, world.at(-2, 5, 5));
		put(alex, world.at(-2, 5, 5));
		platform.tick(1);
		Location edge = world.at(-0.5, 5, 5);
		put(steve, edge);
		platform.tick(1);
		assertEquals(edge, steve.place);
		assertEquals(List.of(), steve.shown);

		Location in = world.at(0.5, 5, 5);
		in.setYaw(90);
		put(steve, in);
		put(alex, in);
		platform.tick(1);
		assertEquals(-0.5, steve.place.getX(), "back to where it was still fine");
		assertEquals(90, steve.place.getYaw(), "but it looks where it looked");
		assertEquals(List.of("action bar No!"), steve.shown);
		assertEquals(0.5, alex.place.getX());
		assertEquals(List.of(), alex.shown);
		assertEquals(List.of("in Alex"), heard);
	}

	/** They may have logged out in there before it was only for others. */
	@Test
	void whoIsInTheWrongPlaceGoesToTheSpawn() throws Throwable {
		start(script -> script.area(world.world(), 0, 0, 0, 9, 9, 9).onlyFor("my.build", ""));
		platform.online.add(steve.player());
		put(steve, world.at(5, 5, 5));
		world.spawn = world.at(100, 64, 100);
		platform.tick(1);
		assertEquals(world.at(100, 64, 100), steve.place);
		assertEquals(List.of(), steve.shown, "nothing to say");

		put(steve, world.at(5, 5, 5));
		platform.tick(1);
		assertEquals(world.at(100, 64, 100), steve.place);
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));

		// Nowhere to go
		world.spawn = world.at(6, 5, 5);
		put(steve, world.at(5, 5, 5));
		platform.tick(3);
		assertEquals(world.at(5, 5, 5), steve.place);
	}

	@Test
	void putsSavedBlocksSomewhereElse() throws Throwable {
		start(script -> {
			script.area(world.world(), 0, 0, 0, 9, 4, 6).save("house");
			area = script.paste("house", world.at(100.5, 64, -20.5));
		});
		assertEquals(List.of("house 0 0 0 10x5x7", "back house 100 64 -21"), platform.savedBlocks);
		assertEquals("100 64 -21 to 109 68 -15 in world", area.toString());
	}

	/** @return whether it's cancelled now */
	private <E extends Event & Cancellable> boolean fire(E event) {
		platform.fire(event);
		return event.isCancelled();
	}
}
