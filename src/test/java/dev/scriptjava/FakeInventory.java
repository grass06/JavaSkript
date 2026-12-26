package dev.scriptjava;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

/** An inventory without a server. */
final class FakeInventory implements InvocationHandler {
	final InventoryHolder holder;
	final Component title;
	final ItemStack[] items;
	final List<HumanEntity> viewers = new ArrayList<>();
	private final Inventory inventory = proxy(Inventory.class, this);

	FakeInventory(InventoryHolder holder, int size, Component title) {
		this.holder = holder;
		this.title = title;
		items = new ItemStack[size];
	}

	Inventory inventory() {
		return inventory;
	}

	@Override
	public Object invoke(Object proxy, Method method, Object[] args) {
		return switch (method.getName()) {
			case "getHolder" -> holder;
			case "getSize" -> items.length;
			case "getItem" -> items[(int) args[0]];
			case "setItem" -> items[(int) args[0]] = (ItemStack) args[1];
			case "firstEmpty" -> Arrays.asList(items).indexOf(null);
			case "clear" -> {
				Arrays.fill(items, null);
				yield null;
			}
			case "getViewers" -> List.copyOf(viewers);
			case "addItem" -> add((ItemStack[]) args[0]);
			case "hashCode" -> System.identityHashCode(proxy);
			case "equals" -> proxy == args[0];
			default -> throw new UnsupportedOperationException(method.toString());
		};
	}

	/** Everything needs a slot of its own. */
	private Map<Integer, ItemStack> add(ItemStack[] added) {
		Map<Integer, ItemStack> left = new HashMap<>();
		for (int i = 0; i < added.length; i++) {
			int slot = 0;
			while (slot < items.length && items[slot] != null) slot++;
			if (slot < items.length) items[slot] = added[i];
			else left.put(i, added[i]);
		}
		return left;
	}

	/** What a player sees while this one is open: below it is their own inventory. */
	InventoryView openedBy(FakeSender player) {
		return proxy(InventoryView.class, (_, method, args) -> switch (method.getName()) {
			case "getTopInventory" -> inventory;
			case "getPlayer" -> player.player();
			case "getCursor" -> player.cursor;
			case "getItem" -> (int) args[0] < items.length ? items[(int) args[0]] : player.hotbar[(int) args[0] - items.length];
			case "convertSlot" -> (int) args[0] < items.length ? args[0] : (int) args[0] - items.length;
			default -> throw new UnsupportedOperationException(method.toString());
		});
	}

	private static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(FakeInventory.class.getClassLoader(), new Class<?>[] {type}, handler));
	}
}
