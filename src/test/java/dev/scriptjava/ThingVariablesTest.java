package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.ExplosionResult;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.Test;

/** Items, entities, blocks, chunks and worlds have variables of their own. */
class ThingVariablesTest {
	private final Variables vars = new Variables();
	private final Player steve = FakeSender.player("Steve").player();
	private final FakeWorld world = new FakeWorld("world");
	private final List<Runnable> nextTick = new ArrayList<>();
	private final BlockVariables listener = new BlockVariables(nextTick::add);

	@Test
	void anItemKeepsItsVariables() {
		FakeItem sword = new FakeItem("sword");
		assertEquals(0, vars.of(sword).getInt("kills"));
		assertFalse(vars.of(sword).has("kills"));
		vars.of(sword).delete("kills");
		assertTrue(sword.getPersistentDataContainer().isEmpty(), "looking doesn't change it");

		assertEquals(1, vars.of(sword).add("kills", 1));
		assertEquals(3, vars.of(sword).add("kills", 2));
		assertEquals(3.5, vars.of(sword).add("damage", 3.5));
		vars.of(sword).set("owner", steve);
		vars.of(sword).set("gems.red", 5);
		vars.of(sword).set("gems.blue", "none");
		FakeItem copy = sword.clone();
		vars.of(sword).set("kills", 100);
		assertEquals(3, vars.of(copy).getInt("kills"));
		assertEquals(steve.getUniqueId(), vars.of(copy).get("owner", UUID.class));
		assertEquals(List.of("blue", "red"), vars.of(copy).keys("gems"));
		assertEquals("none", vars.of(copy).get("gems.blue"));
		assertEquals("none", vars.of(copy).getString("gems.blue"));
		assertTrue(vars.of(copy).has("gems"));
		assertFalse(vars.has("kills"), "these aren't the shared ones");

		for (String name : List.of("kills", "damage", "owner", "gems")) vars.of(copy).delete(name);
		assertFalse(vars.of(copy).has("gems.red"));
		assertTrue(copy.getPersistentDataContainer().isEmpty(), "so it stacks again with items that never had any");
	}

	@Test
	void itemsWithTheSameVariablesAreTheSame() {
		FakeItem one = new FakeItem("coin");
		vars.of(one).set("a", 1);
		vars.of(one).set("b", 2);
		FakeItem other = new FakeItem("coin");
		vars.of(other).set("b", 1);
		vars.of(other).set("a", 1L);
		vars.of(other).add("b", 1);
		assertEquals(one.getPersistentDataContainer().toString(), other.getPersistentDataContainer().toString());
	}

	/** The server would save an empty text instead. */
	@Test
	void theresALimit() {
		FakeItem book = new FakeItem("book");
		vars.of(book).set("text", "a".repeat(65_000));
		String message = "'more' doesn't fit any more: all variables of one item, entity, block, chunk or world together can have about 65000 letters."
				+ " Use vars.set(...) for big things.";
		assertEquals(message, assertThrows(IllegalStateException.class, () -> vars.of(book).set("more", "a".repeat(1000))).getMessage());
		assertEquals(message, assertThrows(IllegalStateException.class, () -> vars.of(book).set("more", "é".repeat(400))).getMessage());
		assertFalse(vars.of(book).has("more"));
		vars.of(book).set("more", "a".repeat(400));
		assertTrue(vars.of(book).has("more"));
	}

	@Test
	void anEmptyHandHasNone() {
		FakeItem air = new FakeItem("air") {
			@Override
			public boolean isEmpty() {
				return true;
			}

			@Override
			public boolean editPersistentDataContainer(Consumer<PersistentDataContainer> code) {
				return false;
			}
		};
		assertEquals(0, vars.of(air).getInt("kills"));
		assertNull(vars.of(air).getString("name"));
		assertEquals("Air can't have variables. Look first if there is an item: if (!item.isEmpty()) ...",
				messageOf(() -> vars.of(air).add("kills", 1)));
	}

	@Test
	void theirNamesHaveTheSameRules() {
		FakeItem sword = new FakeItem("sword");
		assertEquals("'a..b' isn't a variable name. Put something before and after every dot.", messageOf(() -> vars.of(sword).set("a..b", 1)));
		assertEquals("An item, entity, block, chunk or world saves all of its variables, so '-owner' can't start with a -.",
				messageOf(() -> vars.of(sword).set("-owner", steve)));
		assertEquals("An item, entity, block, chunk or world saves all of its variables, so '-owner' can't start with a -.",
				messageOf(() -> vars.of(sword).get("-owner")));
	}

	@Test
	void entitiesChunksAndWorldsHaveThemToo() {
		Entity cow = new FakeEntity(Cow.class, world.at(0, 0, 0)).entity();
		vars.of(cow).set("name", "Bella");
		vars.of(world.world()).set("name", "Home");
		vars.of(world.block(20, 0, -20).getChunk()).set("name", "Claim");
		assertEquals("Bella", vars.of(cow).getString("name"));
		assertEquals("Home", vars.of(world.world()).getString("name"));
		assertEquals("Claim", vars.of(world.block(31, 60, -32).getChunk()).getString("name"));
		assertFalse(vars.of(world.block(32, 60, -32).getChunk()).has("name"));
	}

	@Test
	void aPlayerIsNotJustAnEntity() {
		Entity hit = steve;
		vars.of(hit).add("coins", 5);
		vars.of(hit).set("-target", steve);
		assertEquals(5, vars.of(steve).getInt("coins"));
		assertEquals(steve, vars.of(steve).get("-target"));
	}

	@Test
	void aBlockHasThemUntilItBecomesAnother() {
		Block chest = world.block(-5, 60, 5);
		chest.setType(Material.CHEST);
		vars.of(chest).set("owner", steve);
		vars.of(world.block(-5, 61, 5)).set("owner", "nobody");
		assertEquals(steve.getUniqueId(), vars.of(world.block(-5, 60, 5)).get("owner", UUID.class));
		assertEquals(List.of("owner"), List.of("owner", "name").stream().filter(vars.of(chest)::has).toList());

		chest.setType(Material.STONE);
		assertFalse(vars.of(chest).has("owner"));
		vars.of(chest).set("name", "Rock");
		chest.setType(Material.CHEST);
		assertFalse(vars.of(chest).has("owner") || vars.of(chest).has("name"));

		vars.of(world.block(-5, 61, 5)).delete("owner");
		chest.setType(Material.STONE);
		vars.of(chest).delete("name");
		assertTrue(chest.getChunk().getPersistentDataContainer().isEmpty());
	}

	@Test
	void aNewBlockInTheSamePlaceStartsWithout() {
		Block chest = world.block(1, 2, 3);
		chest.setType(Material.CHEST);
		vars.of(chest).set("owner", steve);

		BlockBreakEvent broken = new BlockBreakEvent(chest, steve);
		listener.onBreak(broken);
		assertTrue(vars.of(chest).has("owner"), "scripts can still look in the event");
		// Someone cancelled it.
		tick();
		assertTrue(vars.of(chest).has("owner"));
		listener.onBreak(broken);
		chest.setType(Material.AIR);
		tick();
		assertTrue(chest.getChunk().getPersistentDataContainer().isEmpty());

		chest.setType(Material.CHEST);
		vars.of(chest).set("owner", steve);
		// Nobody saw how it went away.
		chest.setType(Material.AIR);
		chest.setType(Material.CHEST);
		listener.onPlace(new BlockPlaceEvent(chest, null, chest, new FakeItem("chest"), steve, true, EquipmentSlot.HAND));
		assertFalse(vars.of(chest).has("owner"));
	}

	@Test
	void anExplosionTakesThemToo() {
		Block chest = world.block(1, 2, 3);
		chest.setType(Material.CHEST);
		vars.of(chest).set("owner", steve);
		Entity creeper = new FakeEntity(Cow.class, world.at(0, 0, 0)).entity();
		listener.onExplode(new EntityExplodeEvent(creeper, new Location(world.world(), 0, 0, 0),
				new ArrayList<>(List.of(chest, world.block(0, 0, 0))), 1, ExplosionResult.DESTROY));
		chest.setType(Material.AIR);
		tick();
		assertTrue(chest.getChunk().getPersistentDataContainer().isEmpty());
	}

	@Test
	void pistonsTakeThemAlong() {
		// Two in a row, and the second one goes to another chunk.
		Block first = world.block(14, 0, 0);
		Block second = world.block(15, 0, 0);
		first.setType(Material.STONE);
		second.setType(Material.DIRT);
		vars.of(first).set("name", "first");
		vars.of(second).set("name", "second");
		Block piston = world.block(13, 0, 0);
		listener.onPush(new BlockPistonExtendEvent(piston, List.of(first, second), BlockFace.EAST));
		first.setType(Material.PISTON_HEAD);
		second.setType(Material.STONE);
		world.block(16, 0, 0).setType(Material.DIRT);
		assertFalse(vars.of(first).has("name"));
		assertEquals("first", vars.of(second).getString("name"));
		assertEquals("second", vars.of(world.block(16, 0, 0)).getString("name"));

		listener.onPull(new BlockPistonRetractEvent(piston, List.of(second), BlockFace.WEST));
		first.setType(Material.STONE);
		second.setType(Material.AIR);
		assertEquals("first", vars.of(first).getString("name"));
		assertFalse(vars.of(second).has("name"));
	}

	private void tick() {
		List.copyOf(nextTick).forEach(Runnable::run);
		nextTick.clear();
	}

	private static String messageOf(org.junit.jupiter.api.function.Executable code) {
		return assertThrows(RuntimeException.class, code).getMessage();
	}
}
