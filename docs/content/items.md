# items

Give items, change them, and make menus out of them.

## give and take

<!-- search: inventory item stack give remove check has contains hand trade -->

`give` drops what doesn't fit on the ground.

```java
// 5 diamonds for a netherite ingot
playerCommand("trade", (player, args) -> {
	ItemStack diamonds = ItemStack.of(Material.DIAMOND, 5);
	if (!player.getInventory().containsAtLeast(diamonds, 5)) {
		send(player, "<red>You need 5 diamonds.");
		return;
	}
	player.getInventory().removeItem(diamonds);
	player.give(ItemStack.of(Material.NETHERITE_INGOT));
});
```

## name and enchantments

<!-- search: lore display name enchant unbreakable custom sword attribute speed glow meta -->

`editMeta` changes what's special about an item. Names and lore are italic by themselves, and `<!italic>` turns that off.

```java
playerCommand("excalibur", (player, args) -> {
	ItemStack sword = ItemStack.of(Material.DIAMOND_SWORD);
	sword.editMeta(meta -> {
		meta.displayName(text("<!italic><gold>Excalibur"));
		meta.lore(List.of(
				text("<!italic><gray>Pulled out of a stone"),
				text("<!italic><gray>by a king")));
		meta.addEnchant(Enchantment.SHARPNESS, 10, true); // true: above normal is fine
		meta.setUnbreakable(true);
	});
	player.give(sword);
}).permission("my.excalibur");

// Boots that make you 50% faster
playerCommand("boots", (player, args) -> {
	ItemStack boots = ItemStack.of(Material.LEATHER_BOOTS);
	boots.editMeta(LeatherArmorMeta.class, meta -> {
		meta.setColor(Color.AQUA);
		meta.addAttributeModifier(Attribute.MOVEMENT_SPEED, new AttributeModifier(
				new NamespacedKey(plugin(), "boots"), 0.5,
				AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.FEET));
	});
	player.give(boots);
}).permission("my.boots");
```

## your own item

<!-- search: custom item wand magic persistent data tag nbt recognize namespacedkey pdc -->

Put your own mark on an item to find it again. Players can't fake that, unlike a name.

```java
public class Wand extends Script {
	private final NamespacedKey mark = new NamespacedKey(plugin(), "wand");

	@Override
	public void load() {
		playerCommand("wand", (player, args) -> {
			ItemStack wand = ItemStack.of(Material.STICK);
			wand.editMeta(meta -> {
				meta.displayName(text("<!italic><light_purple>Magic wand"));
				meta.setEnchantmentGlintOverride(true);
				meta.getPersistentDataContainer().set(mark, PersistentDataType.BOOLEAN, true);
			});
			player.give(wand);
		}).permission("my.wand");

		on(PlayerInteractEvent.class, event -> {
			ItemStack item = event.getItem();
			if (item == null || !event.getAction().isRightClick()) return;
			if (item.getPersistentDataContainer().has(mark)) {
				event.getPlayer().launchProjectile(Snowball.class);
			}
		});
	}
}
```

## recipes

<!-- search: craft crafting recipe shaped table golden apple -->

Each letter stands for an ingredient, and a space is an empty place. Remove the recipe in `unload()`, because script.java doesn't do that by itself.

```java
public class Recipes extends Script {
	private final NamespacedKey key = new NamespacedKey(plugin(), "golden_apple");

	@Override
	public void load() {
		ItemStack result = ItemStack.of(Material.ENCHANTED_GOLDEN_APPLE);
		ShapedRecipe recipe = new ShapedRecipe(key, result);
		recipe.shape("GGG", "GAG", "GGG");
		recipe.setIngredient('G', Material.GOLD_BLOCK);
		recipe.setIngredient('A', Material.APPLE);
		Bukkit.addRecipe(recipe, true);
	}

	@Override
	public void unload() {
		Bukkit.removeRecipe(key, true);
	}
}
```

## chest menu

<!-- search: gui inventory menu chest click slot icon button open -->

The slots count from 0 at the top left, with 9 in a row. [`scripts/Shop.java`](scripts.md#shopjava) is a bigger one.

```java
public class Menu extends Script {
	private final Inventory menu = Bukkit.createInventory(null, 27, text("<dark_aqua>Menu"));

	@Override
	public void load() {
		menu.setItem(11, icon(Material.COMPASS, "<green>To the spawn"));
		menu.setItem(15, icon(Material.BARRIER, "<red>Close"));

		playerCommand("menu", (player, args) -> player.openInventory(menu));

		on(InventoryClickEvent.class, event -> {
			if (!event.getInventory().equals(menu)) return;
			event.setCancelled(true); // Or they could take the icons
			Player player = (Player) event.getWhoClicked();
			Location spawn = player.getWorld().getSpawnLocation();

			// Inventories can't open or close during a click, so do that a tick later
			switch (event.getRawSlot()) {
				case 11 -> later(ticks(1), () -> player.teleport(spawn));
				case 15 -> later(ticks(1), () -> player.closeInventory());
				default -> {}
			}
		});
		on(InventoryDragEvent.class, event -> {
			if (event.getInventory().equals(menu)) event.setCancelled(true);
		});
	}

	@Override
	public void unload() {
		menu.close();
	}

	private ItemStack icon(Material material, String name) {
		ItemStack icon = ItemStack.of(material);
		icon.editMeta(meta -> meta.displayName(text("<!italic>" + name)));
		return icon;
	}
}
```
