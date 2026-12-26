package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptClassLoader;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryCloseEvent.Reason;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Chests that players can put things in. */
class StorageTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	private final ItemStack bread = new FakeItem("bread", 5);
	private final ItemStack stick = new FakeItem("stick");

	@BeforeEach
	void setUp() {
		platform.online.addAll(List.of(steve.player(), alex.player()));
	}

	@AfterEach
	void forget() {
		runtime.close();
		Script.vars.delete("bank");
		Script.vars.delete("backpack");
	}

	private void close(FakeSender who, Reason reason) {
		platform.fire(new InventoryCloseEvent(who.player().getOpenInventory(), reason));
		who.player().closeInventory();
	}

	private static String items(FakeSender who) {
		return Arrays.toString(who.open.items).replaceAll("(, null)*]", "]");
	}

	@Test
	void whatPlayersPutInStaysThere() throws Throwable {
		start(script -> script.storage("bank", "<gold>Bank", 3).open(steve.player()));
		assertEquals(Component.text("Bank", NamedTextColor.GOLD), steve.open.title);
		assertEquals(27, steve.open.items.length);
		assertEquals("[null]", items(steve));
		steve.open.items[1] = bread;
		steve.open.items[26] = stick;
		assertFalse(Script.vars.has("bank"));
		close(steve, Reason.PLAYER);
		assertEquals("{1=5 bread, 26=stick}", Script.vars.getMap("bank", Integer.class, ItemStack.class).toString());

		runtime.close();
		ScriptRuntime later = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(later, script -> {
			Storage bank = script.storage("bank", "<gold>Bank", 3);
			assertEquals("[5 bread, stick]", bank.items().toString());
			bank.open(steve.player());
			assertEquals("5 bread", steve.open.items[1].toString());
			assertEquals("stick", steve.open.items[26].toString());
		});
		later.close();
	}

	@Test
	void everyoneSeesTheSameOne() throws Throwable {
		Storage[] bank = new Storage[1];
		start(script -> {
			bank[0] = script.storage("bank", "Bank", 3);
			bank[0].open(steve.player());
			script.storage("bank", "Bank", 3).open(alex.player());
		});
		assertSame(steve.open, alex.open);
		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(other, script -> script.storage("bank", "Bank", 3).open(alex.player()));
		assertSame(steve.open, alex.open);

		alex.open.items[0] = bread;
		assertEquals("[5 bread]", bank[0].items().toString());
		other.close();
		assertNull(alex.open.holder);
		assertEquals("[5 bread]", bank[0].items().toString());
		assertEquals(27, steve.open.items.length);
		steve.open.items[0] = null;
		close(steve, Reason.PLAYER);
		assertEquals("[]", bank[0].items().toString());

		Script.vars.set("bank", Map.of(3, stick));
		bank[0].open(steve.player());
		assertEquals("stick", steve.open.items[3].toString());
	}

	@Test
	void everyoneCanHaveTheirOwn() throws Throwable {
		start(script -> {
			script.storage(steve.player(), "backpack", "Backpack", 1).open(steve.player());
			script.storage(alex.player(), "backpack", "Backpack", 1).open(alex.player());
		});
		assertNotSame(steve.open, alex.open);
		steve.open.items[0] = bread;
		close(steve, Reason.PLAYER);
		close(alex, Reason.PLAYER);
		assertEquals(List.of(steve.player().getUniqueId().toString()), Script.vars.keys("backpack"), "an empty one needs nothing");
		assertTrue(Script.vars.of(steve.player()).has("backpack"));
	}

	@Test
	void anEmptyOneLeavesTheOthersAlone() throws Throwable {
		Script.vars.set("backpack.first", 1);
		start(script -> {
			Storage backpack = script.storage("backpack", "Backpack", 1);
			assertTrue(backpack.add(bread));
			assertEquals("[5 bread]", backpack.items().toString());
			backpack.clear();
			assertEquals("[]", backpack.items().toString());
		});
		assertEquals(1, Script.vars.getInt("backpack.first"));
	}

	@Test
	void codeCanPutThingsIn() throws Throwable {
		Storage[] bank = new Storage[1];
		start(script -> bank[0] = script.storage("bank", "Bank", 1));
		assertTrue(bank[0].add(bread));
		assertEquals("{0=5 bread}", Script.vars.getMap("bank", Integer.class, ItemStack.class).toString());
		bank[0].open(steve.player());
		assertTrue(bank[0].add(stick));
		assertEquals("[5 bread, stick]", items(steve));
		for (int i = 0; i < 7; i++) assertTrue(bank[0].add(stick));
		assertFalse(bank[0].add(stick), "it's full");
		assertEquals(9, bank[0].items().size());

		bank[0].items().getFirst().setAmount(64);
		assertEquals("5 bread", steve.open.items[0].toString(), "it's a copy");
		bread.setAmount(64);
		assertEquals("5 bread", steve.open.items[0].toString());
		bank[0].clear();
		assertEquals("[null]", items(steve));
	}

	/** When someone has fewer rows than before. */
	@Test
	void whatDoesNotFitAnyMoreIsKept() throws Throwable {
		Map<Integer, ItemStack> many = new HashMap<>();
		for (int slot = 1; slot < 9; slot++) many.put(slot, stick);
		many.put(20, bread);
		many.put(21, new FakeItem("apple"));
		Script.vars.set("bank", many);
		Storage[] bank = new Storage[1];
		start(script -> bank[0] = script.storage("bank", "Bank", 1));
		bank[0].open(steve.player());
		assertEquals("5 bread", steve.open.items[0].toString(), "there was room for one");
		assertEquals(10, bank[0].items().size());
		steve.open.items[0] = null;
		close(steve, Reason.PLAYER);
		assertEquals("apple", Script.vars.getMap("bank", Integer.class, ItemStack.class).get(21).toString());
		bank[0].open(steve.player());
		assertEquals("apple", steve.open.items[0].toString());
		assertEquals(9, bank[0].items().size());
		close(steve, Reason.PLAYER);
		assertEquals(9, Script.vars.getMap("bank", Integer.class, ItemStack.class).size());
		bank[0].clear();
		assertEquals("[]", bank[0].items().toString());
	}

	@Test
	void itsAlsoSavedWhileItsOpen() throws Throwable {
		start(script -> script.storage("bank", "Bank", 1).open(steve.player()));
		steve.open.items[0] = bread;
		platform.tick(1200);
		assertEquals("{0=5 bread}", Script.vars.getMap("bank", Integer.class, ItemStack.class).toString());
		steve.open.items[0] = null;
		steve.open.items[2] = stick;
		runtime.close();
		assertNull(steve.open.holder);
		assertEquals("{2=stick}", Script.vars.getMap("bank", Integer.class, ItemStack.class).toString());
	}

	private boolean canClick(FakeSender who, int slot, ClickType type, InventoryAction action, int key) {
		InventoryClickEvent event = new InventoryClickEvent(who.player().getOpenInventory(), InventoryType.SlotType.CONTAINER, slot, type, action, key);
		platform.fire(event);
		return !event.isCancelled();
	}

	private boolean canClick(int slot, ClickType type) {
		return canClick(steve, slot, type, InventoryAction.UNKNOWN, -1);
	}

	private boolean canDrag(int... slots) {
		Map<Integer, ItemStack> places = new HashMap<>();
		for (int slot : slots) places.put(slot, steve.cursor);
		InventoryDragEvent event = new InventoryDragEvent(steve.player().getOpenInventory(), null, steve.cursor, false, places);
		platform.fire(event);
		return !event.isCancelled();
	}

	@Test
	void canRefuseThings() throws Throwable {
		start(script -> script.storage("bank", "Bank", 1).accepts(item -> !item.toString().contains("stick")).open(steve.player()));
		int inside = 0;
		int below = 9;
		steve.cursor = stick;
		for (ClickType type : List.of(ClickType.LEFT, ClickType.RIGHT)) {
			assertFalse(canClick(inside, type));
			assertTrue(canClick(below, type));
			assertTrue(canClick(-999, type), "throwing it away");
		}
		assertFalse(canDrag(0, 1));
		assertFalse(canDrag(8, 9));
		assertTrue(canDrag(9, 10));
		assertTrue(canClick(inside, ClickType.DOUBLE_CLICK));

		steve.cursor = null;
		steve.hotbar[0] = stick;
		assertFalse(canClick(below, ClickType.SHIFT_LEFT));
		assertFalse(canClick(below, ClickType.SHIFT_RIGHT));
		assertFalse(canClick(steve, inside, ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 0));
		assertTrue(canClick(steve, inside, ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 1));
		assertTrue(canClick(steve, below + 1, ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 0));
		steve.otherHand = stick;
		assertFalse(canClick(inside, ClickType.SWAP_OFFHAND));

		// What's in there already can be taken out.
		steve.open.items[0] = stick;
		for (ClickType type : List.of(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_LEFT, ClickType.DROP)) assertTrue(canClick(inside, type));

		steve.cursor = steve.otherHand = steve.hotbar[0] = bread;
		for (ClickType type : List.of(ClickType.LEFT, ClickType.RIGHT, ClickType.SWAP_OFFHAND)) assertTrue(canClick(inside, type));
		assertTrue(canClick(below, ClickType.SHIFT_LEFT));
		assertTrue(canClick(steve, inside, ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 0));
		assertTrue(canDrag(0, 1));
	}

	@Test
	void looksInBundlesToo() throws Throwable {
		start(script -> script.storage("bank", "Bank", 1).accepts(item -> !item.toString().contains("stick")).open(steve.player()));
		FakeItem bundle = new FakeItem("bundle");
		steve.cursor = bundle;
		assertTrue(canClick(0, ClickType.LEFT));
		FakeItem box = new FakeItem("box");
		box.inside = List.of(bread, stick);
		bundle.inside = List.of(bread, box);
		assertFalse(canClick(0, ClickType.LEFT));
	}

	/** Better to refuse too much than to lose things. */
	@Test
	void aMistakeInTheRuleRefusesEverything() throws Throwable {
		start(script -> script.storage("bank", "Bank", 1).accepts(item -> Integer.parseInt("x") > 0).open(steve.player()));
		steve.cursor = bread;
		assertFalse(canClick(0, ClickType.LEFT));
		assertTrue(platform.logs.getFirst().message().contains("NumberFormatException"), platform.logs.toString());
	}

	@Test
	void otherInventoriesAreLeftAlone() throws Throwable {
		start(script -> script.storage("bank", "Bank", 1).accepts(_ -> false).open(steve.player()));
		alex.cursor = stick;
		assertTrue(canClick(alex, 0, ClickType.LEFT, InventoryAction.PLACE_ALL, -1));
		close(steve, Reason.PLAYER);
		steve.cursor = stick;
		assertTrue(canClick(0, ClickType.LEFT));
	}

	@Test
	void tellsWhenItCloses() throws Throwable {
		Storage[] bank = new Storage[1];
		start(script -> bank[0] = script.storage("bank", "Bank", 1).onClose(player -> heard.add(player.getName() + " " + bank[0].items())));
		bank[0].open(steve.player());
		steve.open.items[0] = bread;
		close(steve, Reason.PLAYER);
		assertEquals(List.of(), heard, "in the next tick they can open something again");
		platform.tick(1);
		assertEquals(List.of("Steve [5 bread]"), heard);

		bank[0].open(steve.player());
		close(steve, Reason.DISCONNECT);
		assertEquals(2, heard.size(), "right away, because they're gone in the next tick");
		platform.tick(1);
		assertEquals(2, heard.size());
		platform.fire(new InventoryCloseEvent(steve.player().getOpenInventory(), Reason.PLAYER));
		platform.tick(1);
		assertEquals(2, heard.size());
	}

	@Test
	void hasOneToSixRows() throws Throwable {
		start(script -> {
			assertThrows(IllegalArgumentException.class, () -> script.storage("bank", "Bank", 0));
			assertEquals("There can be 1 to 6 rows, not 7.",
					assertThrows(IllegalArgumentException.class, () -> script.storage("bank", "Bank", 7)).getMessage());
			assertThrows(IllegalArgumentException.class, () -> script.storage("", "Bank", 1));
			assertThrows(IllegalArgumentException.class, () -> script.askForItems(steve.player(), "Sell", 7, _ -> {}));
		});
	}

	@Test
	void aStoppedScriptOpensNothing() throws Throwable {
		Storage[] bank = new Storage[1];
		TestScript script = start(it -> bank[0] = it.storage("bank", "Bank", 1));
		runtime.close();
		bank[0].open(steve.player());
		script.askForItems(steve.player(), "Sell", 1, _ -> heard.add("no"));
		assertNull(steve.open.holder);
	}

	@Test
	void asksForItems() throws Throwable {
		TestScript script = start(_ -> {});
		script.askForItems(steve.player(), "<red>Sell", 2, items -> heard.add(items.toString()));
		assertEquals(Component.text("Sell", NamedTextColor.RED), steve.open.title);
		assertEquals(18, steve.open.items.length);
		steve.open.items[3] = bread;
		steve.open.items[17] = stick;
		close(steve, Reason.PLAYER);
		platform.tick(1);
		assertEquals(List.of("[5 bread, stick]"), heard);
		platform.tick(5);
		assertEquals(1, heard.size());

		script.askForItems(steve.player(), "Sell", 2, items -> heard.add(items.toString()));
		assertEquals("[null]", items(steve));
		script.askForItems(steve.player(), "Again", 2, items -> heard.add("again " + items));
		assertEquals(List.of(), steve.shown);
	}

	@Test
	void whoLeavesGetsThingsBack() throws Throwable {
		TestScript script = start(_ -> {});
		script.askForItems(steve.player(), "Sell", 1, items -> heard.add(items.toString()));
		steve.open.items[3] = bread;
		close(steve, Reason.DISCONNECT);
		platform.tick(1);
		assertEquals(List.of(), heard);
		assertEquals(List.of("got 5 bread"), steve.shown);

		script.askForItems(alex.player(), "Sell", 1, items -> heard.add(items.toString()));
		alex.open.items[0] = stick;
		runtime.close();
		assertNull(alex.open.holder);
		assertEquals(List.of("got stick"), alex.shown);
		assertEquals(List.of(), heard);
	}

	@Test
	void stepsWaitForItems() throws Throwable {
		TestScript script = start(_ -> {});
		Task steps = script.steps(steve.player(), () -> {
			heard.add(script.askForItems(steve.player(), "Sell", 1).toString());
			heard.add(script.askForItems(steve.player(), "Sell more", 1).toString());
		});
		steve.open.items[0] = bread;
		platform.tick(200);
		close(steve, Reason.PLAYER);
		platform.tick(1);
		assertEquals(List.of("[5 bread]"), heard);
		assertEquals(Component.text("Sell more"), steve.open.title);
		steve.open.items[0] = stick;
		steps.cancel();
		close(steve, Reason.PLAYER);
		platform.tick(1);
		assertEquals(1, heard.size());
		assertEquals(List.of("got stick"), steve.shown, "nobody wants it any more");
		assertEquals("askForItems without items -> only works in steps(() -> { ... }).",
				assertThrows(IllegalStateException.class, () -> script.askForItems(steve.player(), "Sell", 1)).getMessage());
	}

	@Test
	void nothingWhenItCannotOpen() throws Throwable {
		TestScript script = start(_ -> {});
		steve.canOpen = false;
		script.askForItems(steve.player(), "Sell", 1, items -> heard.add(items.toString()));
		script.storage("bank", "Bank", 1).open(steve.player());
		platform.tick(1);
		assertEquals(List.of("[]"), heard);
		steve.cursor = stick;
		assertTrue(canClick(0, ClickType.LEFT));
	}
}
