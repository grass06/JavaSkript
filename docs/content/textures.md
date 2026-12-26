# textures

Your own pictures, armor, 3D models and sounds. Players get them by themselves, in a resource pack.

## pictures on items

<!-- search: texture resource pack resourcepack custom item look icon png jpg image custommodeldata model skin animated animation gif ruby -->

Save a picture in the folder `plugins/script.java/pack`, for example one with 16 x 16 pixels as `ruby.png`. `texture` gives an item that look.

```java
playerCommand("ruby", (player, args) -> {
	player.give(texture(item(Material.EMERALD, "<red>Ruby"), "ruby.png"));
}).permission("my.ruby");

// It's still a sword, it only looks different
customItem("fireblade", item(Material.DIAMOND_SWORD, "<gold>Fireblade"))
		.texture("fireblade.png")
		.onHit((player, target) -> target.setFireTicks(60));
```

You don't have to make a resource pack. script.java puts all files of that folder in one, and [players get it](#how-players-get-it) when they join. After you save a file, everyone who's online gets the new one.

| File | What you can do with it |
|---|---|
| PNG, or another picture | Put it on items, [in texts](#icons-in-texts), [behind menus](#menu-background) or [on armor](#armor-and-hats) |
| OGG | Play it as [a sound](#your-own-sounds) |
| JSON from Blockbench | Give items [a 3D model](#3d-models) |

Files can also be in folders, like `texture(item, "gems/ruby.png")`. When Minecraft can't use one of them, the console says why.

A picture can move, like lava does. Put several pictures of the same size below each other in one file for that: 16 x 64 pixels are 4 pictures.

## icons in texts

<!-- search: icon emoji symbol picture chat message font glyph rank badge logo title sidebar tab list unicode character coin heart -->

`icon` puts a picture from the folder `pack` in a text. That works in the chat, on the sidebar, in the names of items and everywhere else where text can have colors.

```java
playerCommand("purse", (player, args) -> {
	send(player, icon("coin.png") + " <gold>" + vars.of(player).getInt("coins"));
});

// As big as the picture is
playerCommand("logo", (player, args) -> title(player, bigIcon("logo.png"), "<gray>Have fun!"));
```

An `icon` is as high as the text, and that's 9 pixels at most. The file can have 256 x 256 pixels at most.

## menu background

<!-- search: gui background custom menu texture picture chest inventory design window rows pixels size -->

`background` puts a picture behind a whole [menu](items.md#chest-menu). It goes in front of the title.

```java
playerCommand("magicshop", (player, args) -> {
	menu(background("shop.png") + "<white>Magic shop", 3)
			.button(13, Material.ENDER_PEARL, "<light_purple>Take one", user -> {
				user.give(ItemStack.of(Material.ENDER_PEARL));
			})
			.open(player);
});
```

The picture starts at the top left corner of the window. A menu with 3 rows is 176 x 168 pixels with the inventory of the player below it. Each row more or less is 18 pixels: with 1 row it's 176 x 132, and with 6 rows 176 x 222.

Players see Minecraft's own window through the transparent parts. A picture that's less high leaves the inventory as it is.

## armor and hats

<!-- search: custom armor texture hat helmet crown wear wearable space suit chestplate equip cosmetic wings elytra equipment -->

`wearable` lets players wear something that isn't armor. On the head they wear the item itself, so that's how you make a hat. `armor` changes what someone looks like who wears it.

```java
customItem("crown", item(Material.GOLD_INGOT, "<gold>Crown")).texture("crown.png").wearable(EquipmentSlot.HEAD);

// It has one look in the hand, and another one when someone wears it
ScriptItem suit = customItem("spacesuit", item(Material.IRON_CHESTPLATE, "<white>Space suit"))
		.texture("suit.png")
		.armor("suit_worn.png");

playerCommand("suitup", (player, args) -> player.getInventory().setChestplate(suit.item()));
```

The picture for `armor` has 64 x 32 pixels and is painted like Minecraft's own. The easiest way is to change one of those. They're in the jar file of the game, in `assets/minecraft/textures/entity/equipment/humanoid`, and the ones for leggings in `humanoid_leggings`. More pixels work too: 128 x 64, 256 x 128 and so on.

## 3d models

<!-- search: blockbench bbmodel model json custom item block furniture statue item display cosmetic hat gun weapon -->

Make them with [Blockbench](https://www.blockbench.net), as a "Java Block/Item". Then choose File > Export > Export Block/Item Model there, and save the file in the folder `pack`. The pictures of the model go next to it, with the names that they have in Blockbench.

```java
customItem("lantern", item(Material.TORCH, "<yellow>Old lantern")).texture("lantern.json");

// It can also stand in the world
playerCommand("statue", (player, args) -> {
	player.getWorld().spawn(player.getLocation(), ItemDisplay.class, statue -> {
		statue.setItemStack(texture(item(Material.STICK, "Dragon"), "dragon.json"));
	});
}).permission("my.statue");
```

How big it is in the hand, on the head and in the world is what you choose in Blockbench under "Display".

## your own sounds

<!-- search: custom sound music ogg mp3 wav song jingle voice audio file play stop convert audacity -->

Save it as an OGG file in the folder `pack`. Then `sound` plays it, just like [the ones of Minecraft](messages.md#sound).

```java
playerCommand("tada", (player, args) -> {
	sound(player, "tada.ogg");
	// It comes from a place, and they hear it from farther away
	sound(player.getWorld().getSpawnLocation(), "horn.ogg", 4, 1);
});

playerCommand("silence", (player, args) -> player.stopAllSounds());
```

Minecraft only plays OGG files. [Audacity](https://www.audacityteam.org) turns an MP3 or WAV file into one, as "Ogg Vorbis". Make it mono when it should come from a place, because Minecraft plays stereo sounds equally loud for everyone.

## a whole resource pack

<!-- search: own resource pack existing zip assets mcmeta namespace other plugin font block textures change vanilla minecraft -->

Do you have a resource pack already? Unzip it in the folder `pack`, so that its folder `assets` is in there. All of it stays as it is, and goes to players together with your other files.

What's in a resource pack has names like `mypack:sword`. Use them in the same places. That also works when players get the resource pack from another plugin or from `server.properties`.

```java
playerCommand("oldsword", (player, args) -> {
	// This one is in assets/mypack/items/sword.json
	player.give(texture(item(Material.IRON_SWORD, "Old sword"), "mypack:sword"));
	// And this one in assets/mypack/sounds.json
	sound(player, "mypack:sword.draw");
});
```

You can change what Minecraft's own things look like too: `assets/minecraft/textures/item/apple.png` is for all apples.

## how players get it

<!-- search: resource pack download prompt required force decline port address proxy velocity bungeecord url host failed config.yml web-port web-address pack-required -->

While a player joins, their game downloads the resource pack. It comes from your server, on the same port that they play on. So you don't need a website for it, and they only download it again when something changed.

The first time, their game asks whether they want it. They can say no and play without it, but then items with your pictures are purple and black cubes. A script can see that:

```java
on(PlayerJoinEvent.class, event -> {
	Player player = event.getPlayer();
	if (!player.hasResourcePack()) {
		send(player, "<yellow>Things look strange without our resource pack. Turn it on in your list of servers: click on Edit.");
	}
});
```

These are in [`config.yml`](start.md#settings):

| Setting | What it does |
|---|---|
| `pack-required` | With `true`, nobody can play without the resource pack. |
| `web-port` | With `0`, it comes from the port of the game. With another number it comes from that port, and your host has to open it. |
| `web-address` | Where the server can be reached, like `play.example.com:25565`. You only need it when players join somewhere else, for example with a proxy like Velocity. |

What the game asks is `pack.question` in [`texts.yml`](start.md#your-own-language). When a download doesn't work, the console says what to change.
