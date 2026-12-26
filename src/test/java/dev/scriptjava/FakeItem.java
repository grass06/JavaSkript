package dev.scriptjava;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.serialization.ConfigurationSerialization;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;

/** An item without a server. It's public because Bukkit reads it back. */
public class FakeItem extends ItemStack {
	static {
		ConfigurationSerialization.registerClass(FakeItem.class);
	}

	final String name;
	private int amount = 1;
	/** When it's a bundle or a box. */
	List<ItemStack> inside = List.of();
	Material type = Material.STONE;
	private List<Component> lore;
	/** With a resource pack. */
	NamespacedKey look;
	EquipmentSlot slot;
	NamespacedKey armor;
	private FakeData data = new FakeData();

	FakeItem(String name) {
		this.name = name;
	}

	FakeItem(String name, int amount) {
		this(name);
		this.amount = amount;
	}

	@Override
	public boolean isEmpty() {
		return false;
	}

	@Override
	public Material getType() {
		return type;
	}

	@Override
	public List<Component> lore() {
		return lore;
	}

	@Override
	public void lore(List<? extends Component> lore) {
		this.lore = lore == null ? null : List.copyOf(lore);
	}

	@Override
	public int getAmount() {
		return amount;
	}

	@Override
	public void setAmount(int amount) {
		this.amount = amount;
	}

	@Override
	public PersistentDataContainer getPersistentDataContainer() {
		return data.container();
	}

	@Override
	public boolean editPersistentDataContainer(Consumer<PersistentDataContainer> code) {
		code.accept(data.container());
		return true;
	}

	/** Most of what's in there needs a server. */
	@Override
	public boolean editMeta(Consumer<? super ItemMeta> code) {
		try {
			code.accept((ItemMeta) Proxy.newProxyInstance(FakeItem.class.getClassLoader(), new Class<?>[] {ItemMeta.class}, (_, method, args) -> {
				if (!method.getName().equals("setItemModel")) throw new UnsupportedOperationException(method.getName());
				look = (NamespacedKey) args[0];
				return null;
			}));
			return true;
		} catch (UnsupportedOperationException e) {
			return false;
		}
	}

	@Override
	public FakeItem clone() {
		FakeItem copy = new FakeItem(name, amount);
		copy.data = data.copy();
		copy.inside = inside;
		copy.type = type;
		copy.lore = lore;
		copy.look = look;
		copy.slot = slot;
		copy.armor = armor;
		return copy;
	}

	@Override
	public Map<String, Object> serialize() {
		return Map.of("name", name, "amount", amount);
	}

	public static FakeItem deserialize(Map<String, Object> saved) {
		return new FakeItem((String) saved.get("name"), (int) saved.get("amount"));
	}

	@Override
	public String toString() {
		return amount == 1 ? name : amount + " " + name;
	}
}
