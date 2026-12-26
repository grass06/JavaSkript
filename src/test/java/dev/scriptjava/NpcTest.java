package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

/** NPCs and holograms: what a script puts in the world, and takes away again. */
class NpcTest extends RunningScriptTest {
	private final FakeWorld world = new FakeWorld("world");
	private final FakeSender steve = FakeSender.player("Steve");
	private Npc bob;
	private Hologram board;

	private void startWithBob() throws Throwable {
		start(script -> bob = script.npc(world.at(0, 64, 0), "<gold>Bob").onClick(player -> heard.add("clicked by " + player.getName())));
	}

	private FakeEntity last() {
		return platform.spawned.getLast();
	}

	@Test
	void standsThereWithoutBeingSaved() throws Throwable {
		startWithBob();
		assertEquals("Mannequin", last().entity().toString());
		assertEquals(world.at(0, 64, 0), last().place);
		assertEquals(false, last().changes.get("setPersistent"));
		assertEquals(true, last().changes.get("setInvulnerable"));
		assertEquals(Component.text("Bob", NamedTextColor.GOLD), last().changes.get("customName"));
		assertNull(last().changes.get("skin"));
		bob.skin("Notch").name("Rob");
		assertEquals("Notch", last().changes.get("skin"));
		assertEquals(Component.text("Rob"), last().changes.get("customName"));
		assertEquals(1, platform.spawned.size());
		runtime.close();
		assertFalse(last().there);
	}

	@Test
	void comesBackWhenItIsGone() throws Throwable {
		startWithBob();
		bob.skin("Notch");
		Entity first = bob.entity();
		last().there = false;
		assertNull(bob.entity());
		platform.isLoaded = false;
		platform.tick(30);
		assertEquals(1, platform.spawned.size());
		platform.isLoaded = true;
		platform.tick(10);
		assertEquals(2, platform.spawned.size());
		assertNotSame(first, bob.entity());
		assertEquals("Notch", last().changes.get("skin"));
		bob.remove();
		platform.tick(30);
		assertEquals(2, platform.spawned.size());
		assertFalse(last().there);
	}

	@Test
	void waitsUntilItsPlaceIsLoaded() throws Throwable {
		platform.isLoaded = false;
		startWithBob();
		assertNull(bob.entity());
		bob.move(world.at(100, 64, 0));
		assertEquals(0, platform.spawned.size());
		platform.isLoaded = true;
		platform.tick(10);
		assertEquals(world.at(100, 64, 0), last().place);
		bob.move(world.at(200, 64, 0));
		assertEquals(world.at(200, 64, 0), last().place);
		assertEquals(1, platform.spawned.size());
		// A place that isn't loaded yet.
		platform.isLoaded = false;
		bob.move(world.at(300, 64, 0));
		assertNull(bob.entity());
		platform.isLoaded = true;
		platform.tick(10);
		assertEquals(world.at(300, 64, 0), last().place);
	}

	@Test
	void bothButtonsAreAClick() throws Throwable {
		startWithBob();
		Entity cow = new FakeEntity(Cow.class, world.at(0, 64, 0)).entity();
		for (Entity target : List.of(bob.entity(), cow)) {
			boolean isBob = target != cow;
			for (EquipmentSlot hand : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
				PlayerInteractAtEntityEvent right = new PlayerInteractAtEntityEvent(steve.player(), target, new Vector(), hand);
				platform.fire(right);
				assertEquals(isBob, right.isCancelled());
			}
			PrePlayerAttackEntityEvent left = new PrePlayerAttackEntityEvent(steve.player(), target, true);
			platform.fire(left);
			assertEquals(isBob, left.isCancelled());
			EntityCombustEvent sun = new EntityCombustEvent(target, 8f);
			platform.fire(sun);
			assertEquals(isBob, sun.isCancelled());
		}
		assertEquals(List.of("clicked by Steve", "clicked by Steve"), heard);
	}

	@Test
	void looksAtTheClosestPlayer() throws Throwable {
		start(script -> bob = script.npc(new Location(world.world(), 0, 64, 0, 45, 0), "Bob").lookAtPlayers());
		FakeSender alex = FakeSender.player("Alex");
		FakeSender ghost = FakeSender.player("Ghost");
		steve.place = world.at(0, 64, 5);
		alex.place = world.at(3, 64, 0);
		ghost.place = world.at(1, 64, 0);
		ghost.mode = GameMode.SPECTATOR;
		platform.tick(2);
		assertEquals(45, last().place.getYaw());
		world.entities.addAll(List.of(steve.player(), alex.player(), ghost.player()));
		platform.tick(2);
		// East is -90, and 0 is south.
		assertEquals(-90, last().place.getYaw(), 0.001);
		alex.place = world.at(11, 64, 0);
		platform.tick(2);
		assertEquals(0, last().place.getYaw(), 0.001);
		steve.place = world.at(0, 69, 5);
		platform.tick(2);
		assertEquals(-45, last().place.getPitch(), 0.001);
		steve.place = world.at(0, 64, 50);
		platform.tick(2);
		assertEquals(45, last().place.getYaw());
		assertEquals(0, last().place.getPitch());
	}

	@Test
	void canBeSomethingElseThanAPlayer() throws Throwable {
		start(script -> {
			Npc cow = script.npc(world.at(0, 64, 0), "", Cow.class, each -> {
				heard.add("spawned");
				each.setAge(-1);
			});
			assertEquals("Only an NPC that looks like a player can have a skin.",
					assertThrows(IllegalStateException.class, () -> cow.skin("Notch")).getMessage());
		});
		assertEquals("Cow", last().entity().toString());
		assertEquals(-1, last().changes.get("setAge"));
		assertFalse(last().changes.containsKey("customName"));
		last().there = false;
		platform.tick(10);
		assertEquals(List.of("spawned", "spawned"), heard);
	}

	@Test
	void aHologramHasLines() throws Throwable {
		start(script -> board = script.hologram(world.at(0, 66, 0), "<gold>Top coins", "1. Steve"));
		assertEquals("TextDisplay", last().entity().toString());
		assertEquals("Top coins\n1. Steve", text());
		// The color of the first line doesn't go on.
		Component text = (Component) last().changes.get("text");
		assertEquals(Component.text("1. Steve"), text.children().getLast());
		board.lines("<gold>Top coins");
		assertEquals("Top coins", text());
		board.lines(List.of("a", "", "b"));
		assertEquals("a\n\nb", text());
		runtime.close();
		assertFalse(last().there);
	}

	private String text() {
		return FakeSender.plain((Component) last().changes.get("text"));
	}

	@Test
	void aHologramCanBeAnItem() throws Throwable {
		start(script -> board = script.hologram(world.at(0, 66, 0), new FakeItem("sword")));
		assertEquals("ItemDisplay", last().entity().toString());
		assertEquals("sword", last().changes.get("setItemStack").toString());
		assertThrows(IllegalStateException.class, () -> board.lines("text"));
	}

	@Test
	void needsAWorld() throws Throwable {
		start(script -> assertEquals("This place has no world. Is the world's name right?", assertThrows(IllegalArgumentException.class,
				() -> script.npc(new Location(null, 0, 0, 0), "Bob")).getMessage()));
		assertTrue(platform.spawned.isEmpty());
	}

	@Test
	void afterItIsClosedNothingSpawns() throws Throwable {
		TestScript script = start(_ -> {});
		runtime.close();
		script.npc(world.at(0, 0, 0), "Bob").lookAtPlayers();
		script.hologram(world.at(0, 0, 0), "Hi").lines("Ho");
		assertTrue(platform.spawned.isEmpty());
		assertSame(0, platform.tasks.size());
	}
}
