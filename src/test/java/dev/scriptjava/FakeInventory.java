package dev.scriptjava;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

/** An inventory without a server. */
final class FakeInventory implements InvocationHandler {
	final InventoryHolder holder;
	final Component title;
	final ItemStack[] items;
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
			case "hashCode" -> System.identityHashCode(proxy);
			case "equals" -> proxy == args[0];
			default -> throw new UnsupportedOperationException(method.toString());
		};
	}

	/** What a player sees while this one is open: below it is their own inventory. */
	InventoryView openedBy(Player player) {
		return proxy(InventoryView.class, (_, method, args) -> switch (method.getName()) {
			case "getTopInventory" -> inventory;
			case "getPlayer" -> player;
			case "convertSlot" -> (int) args[0] < items.length ? args[0] : (int) args[0] - items.length;
			default -> throw new UnsupportedOperationException(method.toString());
		});
	}

	private static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(FakeInventory.class.getClassLoader(), new Class<?>[] {type}, handler));
	}
}
