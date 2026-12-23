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
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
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
