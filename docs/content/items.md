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

## heads

<!-- search: skull player head texture custom globe minecraft-heads value base64 skin owner icon decoration trophy -->

`head` makes the head of a player. It can also look like something else, for example a globe, a cake or an arrow for a menu. There are thousands of those on [minecraft-heads.com](https://minecraft-heads.com). Take the long text at "Value" on the page of a head, or the shorter one at "Minecraft-URL".

```java
playerCommand("globe", (player, args) -> {
	player.give(head("b1dd4fe4a429abd665dfdb3e21321d6efa6a6b5e7b956db9c5d59c9efab25", "<aqua>Globe", "<gray>It's round!"));
});

// Whoever kills a player gets their head
on(PlayerDeathEvent.class, event -> {
	Player player = event.getPlayer();
	Player killer = player.getKiller();
	if (killer != null) killer.give(head(player, "<yellow>" + player.getName()));
});
```

## item from text

<!-- search: give command nbt components string generator copy hand trident firework banner shield book head skull -->

`item` can also read the text that Minecraft's own `/give` uses. A number behind it says how many.

```java
playerCommand("trident", (player, args) -> {
	player.give(item("trident[enchantments={loyalty:3,channeling:1},unbreakable={}]"));
	player.give(item("firework_rocket[fireworks={flight_duration:3}] 16"));
}).permission("my.trident");
```

You don't have to write that yourself. Make the item in the game, hold it, and use [`/script copy hand`](start.md#copy-from-the-game). You get the code for it.

## random items

<!-- search: random loot chance percent weight weighted rare drop table lottery crate prize -->

`random` takes one of several things. With a map, the ones with a higher number come more often.

```java
// Zombies drop bread more often than diamonds
on(EntityDeathEvent.class, event -> {
	if (!(event.getEntity() instanceof Zombie)) return;
	String drop = random(Map.of("bread 2", 60, "iron_ingot", 30, "diamond", 10));
	event.getDrops().add(item(drop));
});

playerCommand("surprise", (player, args) -> {
	player.give(ItemStack.of(random(Material.CAKE, Material.COOKIE, Material.APPLE)));
	if (chance(5)) player.give(ItemStack.of(Material.NETHER_STAR)); // 5 percent
});
```

The numbers of the map don't have to be 100 together. `random(1, 6)` is a number, and `random(players())` is one from a list.

[`scripts/Crate.java`](scripts.md#cratejava) is a box with random prizes.

## your own item

<!-- search: custom item wand magic right click left use cooldown persistent data tag nbt recognize tool ability -->

`customItem` makes an item that does something. The word in front is how scripts recognize it. Players don't see that, and they can't fake it with a name.

```java
public class Wand extends Script {
	@Override
	public void load() {
		ItemStack stick = item(Material.STICK, "<light_purple>Magic wand",
				"<gray>Right click: a snowball", "<gray>Left click: a jump");
		ScriptItem wand = customItem("wand", stick)
				.onRightClick(player -> player.launchProjectile(Snowball.class))
				.onLeftClick(player -> player.setVelocity(player.getLocation().getDirection()))
				.cooldown(seconds(2));

		playerCommand("wand", (player, args) -> player.give(wand.item())).permission("my.wand");
	}
}
```

Players see the cooldown on the item, like with an ender pearl. You can also get the item with `/script item wand`, and [give it a picture of your own](textures.md#pictures-on-items).

A click that has code doesn't do the normal thing, so nobody eats, places or throws the item. It also can't be used in normal recipes, only in [your own](#recipes). The ones that players have already keep working after a reload or a restart, but they keep the name they had.

`is` tells whether an item is one of them. Without an item behind the word, `customItem` finds one, also from another script. It's `null` when there's none.

```java
every(seconds(1), () -> {
	ScriptItem wand = customItem("wand");
	if (wand == null) return;
	for (Player player : players()) {
		if (wand.is(player.getInventory().getItemInMainHand())) {
			actionBar(player, "<light_purple>You feel the magic");
		}
	}
});
```

## hit, dig, shoot and eat

<!-- search: custom item weapon sword axe pickaxe hammer bow arrow projectile food drink damage explosion lightning onhit onbreak -->

Items can also do something at other moments.

```java
customItem("thunder", item(Material.GOLDEN_AXE, "<yellow>Thunder axe"))
		.onHit((player, target) -> target.getWorld().strikeLightning(target.getLocation()))
		.cooldown(seconds(5));

// Digs 3 blocks at once
customItem("hammer", item(Material.IRON_PICKAXE, "<aqua>Hammer")).onBreak((player, block) -> {
	player.breakBlock(block.getRelative(BlockFace.UP));
	player.breakBlock(block.getRelative(BlockFace.DOWN));
});

// Bows, and also what you can throw, like snowballs
customItem("boom", item(Material.BOW, "<red>Boom bow"))
		.onShoot((player, arrow) -> arrow.setGlowing(true))
		.onLand((player, arrow) -> arrow.getWorld().createExplosion(arrow.getLocation(), 2));

customItem("coffee", item(Material.HONEY_BOTTLE, "<gold>Coffee")).onEat(player -> {
	effect(player, PotionEffectType.SPEED, seconds(30), 2);
});
```

The code can take the event as one more thing. `resetCooldown` lets a player use the item again right away.

```java
ScriptItem dagger = customItem("dagger", item(Material.WOODEN_SWORD, "<red>Dagger"));
dagger.cooldown(seconds(10)).onHit((player, target, event) -> {
	boolean behind = player.getLocation().getDirection().angle(target.getLocation().getDirection()) < 1;
	if (behind) event.setDamage(15);
	else dagger.resetCooldown(player); // This time didn't count
});
```

## your own enchantment

<!-- search: custom enchant enchanted book anvil enchanting table grindstone lightning level lore glow sword armor bow add put -->

`customEnchant` makes an enchantment that does something. This one has 3 levels, and the code gets the level of the item.

```java
public class Lightning extends Script {
	@Override
	public void load() {
		ScriptEnchant lightning = customEnchant("lightning", "Lightning", 3)
				.onlyFor(Tag.ITEMS_SWORDS, Tag.ITEMS_AXES)
				.inTable(10)
				.onHit((player, target, level) -> {
					if (chance(10 * level)) target.getWorld().strikeLightning(target.getLocation());
				});

		playerCommand("lightning", (player, args) -> player.give(lightning.book(1))).permission("my.lightning");
	}
}
```

Players see "Lightning II" on the item, like with the normal ones, and it's still there after a restart. This is how they get it:

| Where | How |
|---|---|
| Anvil | With `lightning.book(1)`. Two of the same level make a higher one. |
| Enchanting table | With `inTable(10)`, one of ten items gets it too. The lowest button gives the highest levels. |
| `/script enchant lightning 2` | Puts it on the item that you hold |
| Your code | `lightning.add(item, 2)`, and `lightning.remove(item)` takes it off |

A grindstone takes it off too. `onlyFor` says which items can have it in an anvil and a table. Without that, all of them can.

## what enchantments do

<!-- search: custom enchant armor boots helmet speed night vision dodge lifesteal vampire telepathy magnet autosmelt teleport bow arrow drops kill wear hold every onhurt onkill -->

These run when a player does something with the item: `onHit`, `onKill`, `onBreak`, `onRightClick` and `onLand`. For `onHurt` and `every` it also counts when they wear it. When they have it more than once, they get the highest level.

```java
customEnchant("swift", "<aqua>Swift", 2).onlyFor(Tag.ITEMS_FOOT_ARMOR).every(seconds(1), (player, level) -> {
	effect(player, PotionEffectType.SPEED, seconds(2), level);
});

customEnchant("dodge", "Dodge", 3).onHurt((player, level, event) -> {
	if (chance(5 * level)) event.setCancelled(true);
});

customEnchant("vampire", "<dark_red>Vampire", 3).onKill((player, target, level) -> player.heal(2 * level));

// What you dig goes right into your inventory
customEnchant("magnet", "Magnet", 1).onlyFor(Tag.ITEMS_PICKAXES).onBreak((player, block, level, event) -> {
	event.setDropItems(false);
	player.give(block.getDrops(player.getInventory().getItemInMainHand(), player));
});

// You go where the arrow goes
customEnchant("ender", "<light_purple>Ender", 1).onlyFor(Material.BOW).onLand((player, arrow, level) -> {
	player.teleport(arrow.getLocation().setRotation(player.getLocation().getRotation()));
	arrow.remove();
});

customEnchant("leap", "Leap", 3).onRightClick((player, level) -> {
	if (!onCooldown("leap", player, seconds(3))) player.setVelocity(new Vector(0, 0.4 + 0.2 * level, 0));
});
```

Most of them can take the event as one more thing, to change the damage or the drops. `level` tells which level an item or a player has, and 0 means none. From another script, `customEnchant("lightning")` finds the enchantment.

```java
playerCommand("enchantments", (player, args) -> {
	ScriptEnchant lightning = customEnchant("lightning");
	if (lightning == null) return;
	int inHand = lightning.level(player.getInventory().getItemInMainHand());
	send(player, "Lightning in your hand: " + inHand + ", on everything you have on: " + lightning.level(player));
});
```

## recipes

<!-- search: craft crafting recipe shaped shapeless table furnace smelt golden apple -->

Each letter stands for an ingredient, and a space is an empty place. Players see the recipe in their recipe book, and it goes away with the script.

```java
ItemStack apple = ItemStack.of(Material.ENCHANTED_GOLDEN_APPLE);
recipe(apple, "GGG", "GAG", "GGG")
		.with('G', Material.GOLD_BLOCK)
		.with('A', Material.APPLE);

// Any kind of planks, and only this stick
ItemStack magicStick = item(Material.STICK, "<light_purple>Magic stick");
recipe(magicStick, "P", "P").with('P', Tag.PLANKS);
recipe(ItemStack.of(Material.TRIDENT), " D", "S ")
		.with('D', Material.DIAMOND)
		.with('S', magicStick);
```

With only the ingredients, it doesn't matter where they lie. There's also one for the furnace.

```java
recipe(ItemStack.of(Material.SADDLE), Material.LEATHER, Material.LEATHER, Material.STRING);
furnaceRecipe(ItemStack.of(Material.LEATHER), Material.ROTTEN_FLESH);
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

[`scripts/Shop.java`](scripts.md#shopjava) is a bigger one. A menu can also have [a picture behind it](textures.md#menu-background).

## menu with a list

<!-- search: gui pages page long next previous arrow scroll players heads skull head close paginated -->

`list` puts a button for each thing in the slots that are still empty. When there are too many, players get arrows to go to the next page.

```java
// Everyone's head. Click on one to go there
playerCommand("online", (player, args) -> {
	menu("<gold>Who's online", 6)
			.list(players(), each -> head(each, "<yellow>" + each.getName(), "<gray>Click to go there"),
					(user, each) -> user.teleport(each))
			.onClose(user -> send(user, "<gray>Bye!"))
			.open(player);
});
```

What you put in the menu before the list shows on every page. `onClose` runs when a player closes the menu or leaves the server.

## chest to store things

<!-- search: storage backpack vault bank ender chest save items shared team private inventory gui pv playervault put in mailbox letter -->

`storage` makes a chest that players can put things in. It isn't anywhere in the world. What's in there is saved in the variables under its name, so it's still there after a restart. The number is how many rows it has, 1 to 6.

```java
// Everyone has their own
playerCommand("backpack", (player, args) -> {
	storage(player, "backpack", "<gold>Backpack", 3).open(player);
});

// One for the whole server. Everyone who has it open sees what the others do
playerCommand("donate", (player, args) -> {
	storage("donations", "<green>Take what you need", 6).open(player);
});
```

`accepts` says what players can put in. Your code can use what's in there too, also while nobody has it open.

```java
Storage chest = storage("party", "<aqua>64 diamonds for a party", 1)
		.accepts(item -> item.getType() == Material.DIAMOND);

chest.onClose(player -> {
	int diamonds = 0;
	for (ItemStack item : chest.items()) diamonds += item.getAmount();
	if (diamonds < 64) return;
	chest.clear();
	broadcast("<aqua>We have 64 diamonds, so it's party time!");
});

playerCommand("party", (player, args) -> chest.open(player));
```

With `add` your code puts something in. It's false when there isn't enough room. Here players send each other books:

```java
playerCommand("letter", "<who:offlineplayer>", (player, args) -> {
	ItemStack letter = player.getInventory().getItemInMainHand();
	if (letter.getType() != Material.WRITTEN_BOOK) {
		send(player, "<red>Hold the book that you want to send.");
	} else if (storage(args.offlinePlayer("who"), "letters", "Letters", 2).add(letter)) {
		player.getInventory().setItemInMainHand(null);
		send(player, "<green>It's on its way.");
	} else {
		send(player, "<red>Their letterbox is full.");
	}
});

// They can only take something out of it
playerCommand("letters", (player, args) -> {
	storage(player, "letters", "<yellow>Letters", 2).accepts(item -> false).open(player);
});
```

[`scripts/Backpack.java`](scripts.md#backpackjava) is a backpack to craft and carry around.

## ask for items

<!-- search: sell trash bin dispose chest give hand in trade in gui take items askforitems disposal -->

`askForItems` opens an empty chest. When the player closes it, your code gets what they put in there. The items are gone then, so give back what you don't want.

```java
Map<Material, Integer> prices = Map.of(
		Material.WHEAT, 1,
		Material.IRON_INGOT, 10,
		Material.DIAMOND, 100);

playerCommand("sell", (player, args) -> {
	askForItems(player, "<gold>What do you want to sell?", 3, items -> {
		int total = 0;
		for (ItemStack item : items) {
			Integer price = prices.get(item.getType());
			if (price == null) player.give(item);
			else total += price * item.getAmount();
		}
		money(player).add(total);
		send(player, "<green>You got " + money(total) + ".");
	});
});

playerCommand("trash", (player, args) -> {
	askForItems(player, "<red>What's in here is gone when you close it", 4, items -> {});
});
```

When a player leaves the server while it's open, they get everything back. In [`steps`](time.md#steps) you get the items right there: `List<ItemStack> items = askForItems(player, "Sell", 3);`.

## trades

<!-- search: villager trade merchant shop npc wandering trader emerald buy sell currency coin token recipe -->

`trades` opens the window that villagers have, with your own trades in it. First comes what the player pays, then what they get.

```java
// Money that nobody can make in another way
ScriptItem coin = customItem("coin", item(Material.GOLD_NUGGET, "<gold>Coin"));

Trades shop = trades("<gold>Bob's shop")
		.trade(ItemStack.of(Material.WHEAT, 20), coin.item())
		.trade(coin.item(3), ItemStack.of(Material.COOKED_BEEF, 16))
		// It can cost two things
		.trade(coin.item(10), ItemStack.of(Material.IRON_SWORD), item(Material.DIAMOND_SWORD, "<aqua>Bob's sword"))
		// Code that runs every time someone buys it
		.trade(coin.item(5), ItemStack.of(Material.EXPERIENCE_BOTTLE), player -> player.giveExpLevels(1));

playerCommand("bobshop", (player, args) -> shop.open(player));
```

An [npc](world.md#npcs) can open it too, with `.onClick(player -> shop.open(player))`. The trades of a real villager are `villager.setRecipes(...)`.

## other inventories

<!-- search: invsee see look into other player ender chest enderchest endersee openinventory open far away -->

You can open every inventory for a player, also one that isn't theirs. What they change is changed right away.

```java
playerCommand("invsee", "<who:player>", (player, args) -> {
	player.openInventory(args.player("who").getInventory());
}).permission("my.invsee");

playerCommand("enderchest", "[who:player]", (player, args) -> {
	Player who = args.player("who", player);
	player.openInventory(who.getEnderChest());
}).permission("my.enderchest");

// A chest that's somewhere else
playerCommand("lostandfound", (player, args) -> {
	Block block = world("world").getBlockAt(10, 64, -3);
	if (block.getState(false) instanceof Container chest) player.openInventory(chest.getInventory());
	else send(player, "<red>Someone took the chest away.");
});
```
