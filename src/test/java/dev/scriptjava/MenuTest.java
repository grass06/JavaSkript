package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptClassLoader;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MenuTest extends RunningScriptTest {
	private static final int OUTSIDE = -999;

	private final ItemStack icon = new ItemStack() {};
	private final FakeSender steve = FakeSender.player("Steve");
	private Menu menu;

	/** A menu with 2 rows and a button in slot 4, and Steve is looking at it. */
	@BeforeEach
	void open() throws Throwable {
		platform.online.add(steve.player());
		start(script -> menu = script.menu("<green>Shop", 2).button(4, icon, player -> heard.add("clicked by " + player.getName())));
		menu.open(steve.player());
	}

	private InventoryClickEvent click(int slot, ClickType type) {
		InventoryClickEvent event = new InventoryClickEvent(steve.player().getOpenInventory(), InventoryType.SlotType.CONTAINER, slot,
				type, InventoryAction.UNKNOWN);
		platform.fire(event);
		return event;
	}

	@Test
	void itLooksLikeTheScriptSays() {
		assertEquals(Component.text("Shop", NamedTextColor.GREEN), steve.open.title);
		assertEquals(18, steve.open.items.length);
		assertSame(icon, steve.open.items[4]);
	}

	@Test
	void aClickRunsTheCodeOneTickLater() {
		assertTrue(click(4, ClickType.LEFT).isCancelled());
		assertEquals(List.of(), heard);
		platform.tick(1);
		assertEquals(List.of("clicked by Steve"), heard);
	}

	@Test
	void nobodyCanMoveItemsWhileAMenuIsOpen() {
		for (int slot : List.of(0, 4, 17, 18, 40, OUTSIDE)) {
			for (ClickType type : ClickType.values()) assertTrue(click(slot, type).isCancelled(), slot + " " + type);
		}
		InventoryDragEvent drag = new InventoryDragEvent(steve.player().getOpenInventory(), null, icon, false, Map.of(20, icon));
		platform.fire(drag);
		assertTrue(drag.isCancelled());
	}

	@Test
	void otherInventoriesAreLeftAlone() throws Throwable {
		steve.player().closeInventory();
		assertFalse(click(4, ClickType.LEFT).isCancelled());

		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(other, script -> script.menu("Other", 2).button(4, icon, player -> heard.add("other")).open(steve.player()));
		assertTrue(click(4, ClickType.LEFT).isCancelled());
		platform.tick(1);
		assertEquals(List.of("other"), heard);
		other.close();
	}

	@Test
	void onlyRealClicksCount() {
		menu.button(5, icon, (player, click) -> heard.add(click.name()));
		for (ClickType type : ClickType.values()) {
			click(5, type);
			platform.tick(1);
		}
		assertEquals(List.of("LEFT", "SHIFT_LEFT", "RIGHT", "SHIFT_RIGHT"), heard);
	}

	@Test
	void aClickOnlyCountsWhileTheMenuIsOpen() {
		menu.button(5, icon, player -> {
			heard.add("closed by " + player.getName());
			player.closeInventory();
		});
		click(5, ClickType.LEFT);
		click(5, ClickType.LEFT);
		platform.tick(1);
		assertEquals(List.of("closed by Steve"), heard);
	}

	@Test
	void menusCanChangeWhileTheyreOpen() {
		ItemStack other = new ItemStack() {};
		menu.item(4, other).button(0, icon, player -> heard.add("new"));
		assertSame(other, steve.open.items[4]);
		click(4, ClickType.LEFT);
		click(0, ClickType.LEFT);
		platform.tick(1);
		assertEquals(List.of("new"), heard);
		menu.item(0, null);
		click(0, ClickType.LEFT);
		platform.tick(1);
		assertNull(steve.open.items[0]);
		assertEquals(1, heard.size());
	}

	@Test
	void theyCloseWhenTheScriptGoes() {
		FakeSender alex = FakeSender.player("Alex");
		FakeInventory chest = new FakeInventory(null, 27, null);
		alex.player().openInventory(chest.inventory());
		platform.online.add(alex.player());
		click(4, ClickType.LEFT);
		assertNotNull(steve.open.holder);

		runtime.close();
		assertNull(steve.open.holder);
		assertSame(chest, alex.open);
		platform.tick(1);
		assertEquals(List.of(), heard);

		// Nobody would stop them from taking the icons out of this one.
		menu.open(steve.player());
		assertNull(steve.open.holder);
	}

	private List<String> shown() {
		return Stream.of(steve.open.items).map(String::valueOf).toList();
	}

	/** Who sees this menu has 2 rows, with a close button at the bottom left. */
	private Menu listOf(int amount) {
		return runtime.menu("List", 2).button(9, new FakeItem("close"), player -> player.closeInventory())
				.list(IntStream.range(0, amount).boxed().toList(), number -> new FakeItem("" + number), (player, number) -> heard.add("chose " + number));
	}

	@Test
	void aListTakesTheEmptySlots() {
		listOf(12).fill(Material.GLASS).open(steve.player());
		assertEquals(List.of("0", "1", "2", "3", "4", "5", "6", "7", "8", "close", "9", "10", "11"), shown().subList(0, 13));
		assertEquals("GLASS", shown().get(13));
		click(10, ClickType.LEFT);
		click(14, ClickType.LEFT);
		platform.tick(1);
		assertEquals(List.of("chose 9"), heard);
	}

	@Test
	void aLongListHasPages() {
		listOf(20).fill(Material.GLASS).open(steve.player());
		String next = "ARROW <white><lang:spectatorMenu.next_page> <gray>";
		String previous = "ARROW <white><lang:spectatorMenu.previous_page> <gray>";
		String glass = "GLASS";
		assertEquals(List.of("0", "1", "2", "3", "4", "5", "6", "7", "8", "close", glass, glass, glass, glass, glass, glass, glass, next + "2 / 3"), shown());
		click(17, ClickType.LEFT);
		platform.tick(1);
		assertEquals(List.of("9", "10", "11", "12", "13", "14", "15", "16", "17", "close", previous + "1 / 3"), shown().subList(0, 11));
		assertEquals(next + "3 / 3", shown().getLast());
		click(17, ClickType.LEFT);
		// A second fast click is still on the old page.
		click(17, ClickType.LEFT);
		platform.tick(1);
		assertEquals(List.of("18", "19", glass, glass), shown().subList(0, 4));
		assertEquals(glass, shown().getLast());
		click(1, ClickType.LEFT);
		platform.tick(1);
		click(10, ClickType.LEFT);
		platform.tick(1);
		click(0, ClickType.LEFT);
		platform.tick(1);
		assertEquals(List.of("chose 19", "chose 9"), heard);
		assertTrue(click(17, ClickType.LEFT).isCancelled());
	}

	@Test
	void aMenuWithOneRowCanHavePagesToo() {
		runtime.menu("Small", 1).list(List.of("a", "b", "c", "d", "e", "f", "g", "h", "i", "j"), FakeItem::new, (player, letter, click) -> heard.add(letter + click))
				.open(steve.player());
		assertEquals(List.of("null", "a", "b", "c", "d", "e", "f", "g"), shown().subList(0, 8));
		click(8, ClickType.LEFT);
		platform.tick(1);
		assertEquals(List.of("h", "i", "j", "null"), shown().subList(1, 5));
		click(3, ClickType.RIGHT);
		platform.tick(1);
		assertEquals(List.of("jRIGHT"), heard);
	}

	private void closes(InventoryCloseEvent.Reason reason) {
		platform.fire(new InventoryCloseEvent(steve.player().getOpenInventory(), reason));
	}

	@Test
	void closingRunsCode() {
		menu.onClose(player -> heard.add("closed by " + player.getName()));
		closes(InventoryCloseEvent.Reason.OPEN_NEW);
		platform.tick(1);
		assertEquals(List.of(), heard);
		closes(InventoryCloseEvent.Reason.PLAYER);
		assertEquals(List.of(), heard);
		platform.tick(1);
		assertEquals(List.of("closed by Steve"), heard);
		// There's no next tick for them.
		closes(InventoryCloseEvent.Reason.DISCONNECT);
		assertEquals(2, heard.size());
		runtime.close();
		closes(InventoryCloseEvent.Reason.PLUGIN);
		platform.tick(1);
		assertEquals(2, heard.size());
	}

	@Test
	void listsThatCantWorkAreExplained() {
		List<String> many = IntStream.range(0, 30).mapToObj(String::valueOf).toList();
		assertEquals("There's a list in this menu already. When something changed, make a new menu and open that.",
				assertThrows(IllegalStateException.class, () -> listOf(1).list(List.of("x"), FakeItem::new, (player, thing) -> {})).getMessage());
		Menu full = runtime.menu("Full", 2);
		for (int slot = 9; slot < 17; slot++) full.item(slot, icon);
		assertEquals("The list has 30 things and doesn't fit in this menu. For more pages it needs two empty slots for arrows in the last row,"
				+ " and at least one for the list.", assertThrows(IllegalStateException.class, () -> full.list(many, FakeItem::new, (player, thing) -> {})).getMessage());
	}

	@Test
	void mistakesAreExplained() {
		assertEquals("There's no slot 18 in this menu. It has 0 to 17.", message(() -> menu.item(18, icon)));
		assertEquals("There's no slot -1 in this menu. It has 0 to 17.", message(() -> menu.button(-1, icon, player -> {})));
		assertEquals("A menu can have 1 to 6 rows, not 7.", message(() -> runtime.menu("Big", 7)));
		assertEquals("A menu can have 1 to 6 rows, not 0.", message(() -> runtime.menu("Small", 0)));
		menu.button(5, icon, player -> Integer.parseInt("x"));
		click(5, ClickType.LEFT);
		platform.tick(1);
		assertTrue(platform.logged().getFirst().startsWith("Error in Test.java (menu): NumberFormatException"), platform.logged().toString());
	}

	private static String message(Runnable wrong) {
		return assertThrows(IllegalArgumentException.class, wrong::run).getMessage();
	}
}
