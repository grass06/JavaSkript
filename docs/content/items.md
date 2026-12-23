# items

Give items, change them, and make menus with them.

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

`item` makes an item with a name. What comes after the name are the lines below it, and you can leave them out. `editMeta` changes everything else that's special about an item.

```java
playerCommand("excalibur", (player, args) -> {
	ItemStack sword = item(Material.DIAMOND_SWORD, "<gold>Excalibur",
			"<gray>Pulled out of a stone", "<gray>by a king");
	sword.editMeta(meta -> {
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
			ItemStack wand = item(Material.STICK, "<light_purple>Magic wand");
			wand.editMeta(meta -> {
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

<!-- search: gui inventory menu chest click slot icon button open rows shop right click -->

`menu` makes a chest with buttons in it. Nobody can take something out of it. The slots count from 0 at the top left, with 9 in a row, and there can be 1 to 6 rows.

```java
Menu menu = menu("<dark_aqua>Menu", 3)
		.button(11, Material.COMPASS, "<green>To the spawn", player -> {
			player.teleport(player.getWorld().getSpawnLocation());
		})
		.item(13, item(Material.BOOK, "<yellow>Rules", "<gray>Be nice", "<gray>Don't cheat"))
		.button(15, Material.BARRIER, "<red>Close", player -> player.closeInventory())
		.fill(Material.GRAY_STAINED_GLASS_PANE); // What's still empty

playerCommand("menu", (player, args) -> menu.open(player));
```

A button can also be an item with more than a name, and its code can ask how someone clicked. Menus can change while they're open. This one is new for everyone who opens it, so everyone has their own.

```java
playerCommand("bread", (player, args) -> {
	Menu menu = menu("<gold>Free bread", 1);
	menu.button(4, item(Material.BREAD, "<gold>Take one", "<gray>Shift: take 16"), (user, click) -> {
		user.give(ItemStack.of(Material.BREAD, click.isShiftClick() ? 16 : 1));
		menu.item(4, item(Material.BARRIER, "<red>That's all"));
	});
	menu.open(player);
});
```

[`scripts/Shop.java`](scripts.md#shopjava) is a bigger one.
