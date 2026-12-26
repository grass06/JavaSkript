package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Test;

/** /script copy, which gives code for what's in the game. */
class CopyCommandTest {
	private final FakePlatform platform = new FakePlatform();
	private final FakeWorld world = new FakeWorld("world");
	private final FakeSender steve = FakeSender.player("Steve");
	private final CopyCommand copy = new CopyCommand(platform);

	/** What clicks on the messages copy. */
	private List<String> copied() {
		List<String> codes = new ArrayList<>();
		for (Component line : steve.received) {
			for (Component part : line.children()) {
				if (part.clickEvent() == null) continue;
				assertEquals(ClickEvent.Action.COPY_TO_CLIPBOARD, part.clickEvent().action());
				codes.add(((ClickEvent.Payload.Text) part.clickEvent().payload()).value());
			}
		}
		steve.received.clear();
		return codes;
	}

	private void run(String what) {
		copy.run(what, steve.sender());
	}

	@Test
	void placesAreShort() {
		steve.place = new Location(world.world(), 10.12345, 64, -3.999, 272.4f, 12.6f);
		run("here");
		assertEquals(List.of("Click on it to copy it:", "  new Location(world(\"world\"), 10.12, 64, -4, -88, 13) - exactly here",
				"  new Location(world(\"world\"), 10.5, 64, -3.5, -90, 0) - the middle of this block, and straight ahead"), steve.messages());
		assertEquals(List.of("new Location(world(\"world\"), 10.12, 64, -4, -88, 13)", "new Location(world(\"world\"), 10.5, 64, -3.5, -90, 0)"), copied());
		// When both are the same, once is enough.
		steve.place = new Location(new FakeWorld("my \"old\" world").world(), 0.5, -60, 0.5, 0, 0);
		run("here");
		assertEquals(List.of("new Location(world(\"my \\\"old\\\" world\"), 0.5, -60, 0.5, 0, 0)"), copied());
	}

	@Test
	void theBlockSomeoneLooksAt() {
		run("block");
		assertEquals(List.of("Look at a block first."), steve.messages());
		steve.lookingAt = world.block(1, 60, -2);
		steve.lookingAt.setType(Material.STONE);
		run("block");
		assertEquals(List.of("world(\"world\").getBlockAt(1, 60, -2)", "Material.STONE"), copied());
		world.blockStates = "[facing=east]";
		run("block");
		assertEquals("Bukkit.createBlockData(\"minecraft:stone[facing=east]\")", copied().getLast());
	}

	/** An item with this amount and these components. */
	private static FakeItem item(Material type, int amount, String components) {
		FakeItem item = new FakeItem(type.name(), amount) {
			@Override
			public boolean hasItemMeta() {
				return components != null;
			}

			@Override
			public ItemMeta getItemMeta() {
				return FakeWorld.proxy(ItemMeta.class, (_, _, _) -> components);
			}
		};
		item.type = type;
		return item;
	}

	@Test
	void whatSomeoneHolds() {
		steve.hand = item(Material.BREAD, 1, null);
		run("hand");
		steve.hand = item(Material.BREAD, 5, "[]");
		run("hand");
		steve.hand = item(Material.DIAMOND_SWORD, 1, "[damage=5]");
		run("hand");
		steve.hand = item(Material.PAPER, 3, "[custom_name=\"a\\\\b\nc\"]");
		run("hand");
		assertEquals(List.of("ItemStack.of(Material.BREAD)", "ItemStack.of(Material.BREAD, 5)", "item(\"diamond_sword[damage=5]\")",
				"item(\"paper[custom_name=\\\"a\\\\\\\\b\\nc\\\"] 3\")"), copied());
	}

	@Test
	void longItemsAreCopiedButNotShown() {
		steve.hand = item(Material.PAPER, 1, "[" + "x".repeat(1000) + "]");
		run("hand");
		assertTrue(steve.messages().getLast().length() < 250, steve.messages().getLast());
		assertTrue(steve.messages().getLast().endsWith("xxx... - what you hold"), steve.messages().getLast());
		assertEquals(1000 + "item(\"paper[]\")".length(), copied().getFirst().length());
		steve.hand = item(Material.CHEST, 1, "[" + "x".repeat(30_000) + "]");
		run("hand");
		assertEquals(List.of("There's too much in it to write it as code. Keep it in a variable instead, with vars.set(\"name\", item)."), steve.messages());
	}

	private boolean click(Action action, Block block, EquipmentSlot hand) {
		PlayerInteractEvent event = new PlayerInteractEvent(steve.player(), action, null, block, BlockFace.UP, hand);
		platform.fire(event);
		return event.isCancelled();
	}

	private boolean click(Block block) {
		return click(Action.LEFT_CLICK_BLOCK, block, EquipmentSlot.HAND);
	}

	@Test
	void anAreaHasTwoCorners() {
		steve.place = world.at(5, 60, 5);
		assertTrue(platform.listeners.isEmpty());
		run("area");
		assertEquals(List.of("Click on two blocks: the corners of the area."), steve.messages());
		assertTrue(click(world.block(9, 70, -3)));
		// Holding the button, and the other hand of a right click.
		assertTrue(click(world.block(9, 70, -3)));
		assertTrue(click(Action.RIGHT_CLICK_BLOCK, world.block(5, 5, 5), EquipmentSlot.OFF_HAND));
		assertEquals("One corner is at 9 70 -3. Now the other one.", steve.messages().getLast());
		assertEquals(2, steve.messages().size());
		assertTrue(click(Action.RIGHT_CLICK_BLOCK, world.block(0, 60, 1), EquipmentSlot.HAND));
		assertTrue(click(Action.RIGHT_CLICK_BLOCK, world.block(0, 60, 1), EquipmentSlot.OFF_HAND));
		assertEquals("  area(world(\"world\"), 0, 60, -3, 9, 70, 1) - 10 x 11 x 5 blocks", steve.messages().getLast());
		assertEquals(List.of("area(world(\"world\"), 0, 60, -3, 9, 70, 1)"), copied());

		platform.tick(1);
		assertFalse(click(world.block(0, 60, 1)));
		int first = steve.particles.size();
		assertTrue(first > 0);
		assertTrue(steve.particles.contains(world.at(0, 60, -3)) && steve.particles.contains(world.at(10, 71, 2)));
		platform.tick(300);
		assertEquals(20 * first, steve.particles.size());
		assertEquals(List.of(), platform.tasks);
	}

	@Test
	void aCornerInAnotherWorldStartsAgain() {
		run("area");
		click(world.block(1, 2, 3));
		click(new FakeWorld("nether").block(4, 5, 6));
		assertEquals("One corner is at 4 5 6. Now the other one.", steve.messages().getLast());
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		assertFalse(click(world.block(1, 2, 3)));
	}

	@Test
	void saysWhatCanBeCopied() {
		run("");
		run("everything");
		String help = "Copy what? Use /script copy here, hand, block or area.";
		assertEquals(List.of(help, help), steve.messages());
		FakeSender console = FakeSender.console();
		copy.run("here", console.sender());
		assertEquals(List.of("Only players can copy something from the game."), console.messages());
	}

	/** The rest of it needs a server. */
	@Test
	void wrongItemsAreExplained() {
		assertEquals("'diamond sword' isn't an item. Write it like in /give, for example diamond_sword[damage=5].",
				assertThrows(IllegalArgumentException.class, () -> Script.item("diamond sword")).getMessage());
		String message = assertThrows(IllegalArgumentException.class, () -> Script.item("paper[" + "x".repeat(100))).getMessage();
		assertTrue(message.startsWith("'paper[" + "x".repeat(54) + "...' isn't an item. "), message);
	}
}
