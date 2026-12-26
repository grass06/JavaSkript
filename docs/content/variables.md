# variables

Keep numbers, text, places, items and more, also after a restart.

## set and get

<!-- search: save store global variable database remember persist data -->

`vars` has the variables. They're still there after a reload or a restart, and all scripts share them.

```java
command("motto", "[motto...]", (sender, args) -> {
	if (args.has("motto")) vars.set("motto", args.text("motto"));
	send(sender, "<gray>Our motto: <white>" + escape(vars.getString("motto", "Have fun!")));
});
```

## for each player

<!-- search: player own uuid personal per nick coins offline -->

`vars.of(player)` has the variables of one player. Everyone has their own, also when they change their name. It can do the same things as `vars`.

```java
playerCommand("nick", "[name]", (player, args) -> {
	if (args.has("name")) vars.of(player).set("nick", args.text("name"));
	String nick = vars.of(player).getString("nick", "not set");
	send(player, "<gray>Your nickname: " + escape(nick));
});
```

They're saved with the player's id behind the name. So `vars.of(player).get("nick")` is the same as `vars.get("nick." + player.getUniqueId())`, and `vars.delete("nick")` takes everyone's nickname away. If the name has [dots](#levels), the id goes behind the first part: `notes.shopping` is saved as `notes.<id>.shopping`.

## numbers

<!-- search: add subtract remove increase counter kills coins money score -->

`add` changes a number and gives you the new one. A number that isn't set counts as 0. Use a negative number to take something away.

```java
on(EntityDeathEvent.class, event -> {
	Player killer = event.getEntity().getKiller();
	if (killer == null) return;
	long kills = vars.of(killer).add("kills", 1);
	if (kills % 100 == 0) broadcast("<gold>" + killer.getName() + " has " + kills + " kills!");
});

command("price", (sender, args) -> {
	double price = vars.add("price", -0.5);
	send(sender, "<gray>It's down to " + price + " now.");
});
```

## all getters

<!-- search: getint getlong getdouble getboolean getstring getlocation getitemstack getlist getmap default fallback type class -->

Every type has its own way to read it. The second value is what you get when the variable isn't set.

```java
command("settings", (sender, args) -> {
	int lives = vars.getInt("lives", 3);
	long time = vars.getLong("time");             // 0 when it isn't set
	double speed = vars.getDouble("speed", 0.2);
	boolean open = vars.getBoolean("open", true);
	String motto = vars.getString("motto", "Have fun!");
	List<String> staff = vars.getList("staff");   // empty when it isn't set
	Location spawn = vars.getLocation("spawn");   // null when it isn't set
	ItemStack prize = vars.getItemStack("prize", ItemStack.of(Material.CAKE));

	// Anything else that fits in a variable
	Sound music = vars.get("music", Sound.class, Sound.MUSIC_CREATIVE);
	BoundingBox arena = vars.get("arena", BoundingBox.class); // null when it isn't set
	Object something = vars.get("something");
	log(Arrays.asList(lives, time, speed, open, motto, staff, spawn, prize, music, arena, something));
});
```

## levels

<!-- search: keys index loop list :: dots tree all delete everything -->

A dot makes a level, like `::` in Skript. `keys` gives the names on the next level, and `delete` takes everything below along.

```java
playerCommand("note", "write <name> <text...>", (player, args) -> {
	// A typed dot would make a level too, so only keep letters and numbers
	String name = args.text("name").replaceAll("\\W", "_");
	vars.of(player).set("notes." + name, args.text("text"));
});

playerCommand("note", "list", (player, args) -> {
	for (String name : vars.of(player).keys("notes")) {
		String note = vars.of(player).getString("notes." + name);
		send(player, "<yellow>" + name + ": <white>" + escape(note));
	}
});

playerCommand("note", "clear", (player, args) -> {
	vars.of(player).delete("notes");
});
```

## top list

<!-- search: leaderboard best sort ranking baltop highest order place position -->

`vars.top` gives the players with the highest numbers, also when they aren't online.

```java
command("top", (sender, args) -> {
	send(sender, "<gold>Most kills:");
	for (TopPlayer top : vars.top("kills", 10)) {
		send(sender, "<yellow>" + top.place() + ". <white>" + top.name() + " <gray>" + top.value());
	}
});
```

## has and delete

<!-- search: exists isset is set remove once gift reset null -->

`has` says if a variable is set, or something below it.

```java
playerCommand("gift", (player, args) -> {
	if (vars.of(player).has("gift")) {
		send(player, "<red>You already had yours.");
		return;
	}
	vars.of(player).set("gift", true);
	player.give(ItemStack.of(Material.CAKE));
});

command("resetgifts", (sender, args) -> {
	vars.delete("gift");
	send(sender, "<green>Everyone can get a gift again.");
}).permission("my.gifts");
```

## lists

<!-- search: list array map add remove size contains copy inventory contents kit prices -->

Reading a list gives you a copy. Set it again after you changed it. The same goes for maps, locations and items.

```java
command("todo", "[what...]", (sender, args) -> {
	List<String> todo = vars.getList("todo");
	if (args.has("what")) {
		todo.add(args.text("what"));
		vars.set("todo", todo);
	}
	for (String line : todo) send(sender, "<gray>- " + escape(line));
});
```

A list or map can have anything in it that [fits](#what-fits). If that isn't text or numbers, say what it is when you read it. A list of players only gives you the ones who are online.

```java
playerCommand("jointeam", (player, args) -> {
	List<UUID> team = vars.getList("team", UUID.class);
	if (!team.contains(player.getUniqueId())) team.add(player.getUniqueId());
	vars.set("team", team);
	for (Player member : vars.getList("team", Player.class)) {
		send(member, "<green>" + player.getName() + " is in your team.");
	}
});

command("setprice", "<item> <price:0.01..1000.0>", (sender, args) -> {
	Map<Material, Double> prices = vars.getMap("prices", Material.class, Double.class);
	prices.put(args.item("item"), args.decimal("price"));
	vars.set("prices", prices);
}).permission("my.setprice");
```

A whole inventory is an array, and that works too:

```java
playerCommand("kit", "save", (player, args) -> {
	vars.set("kit", player.getInventory().getContents());
}).permission("my.savekit");

playerCommand("kit", (player, args) -> {
	if (!vars.has("kit")) return;
	player.getInventory().setContents(vars.get("kit", ItemStack[].class));
});
```

## locations and items

<!-- search: location item save place position hand kit back death -->

You can save them like anything else. They're `null` when they aren't set. A location is also `null` when its world isn't loaded.

```java
// Goes back to where you died
on(PlayerDeathEvent.class, event -> {
	Player player = event.getPlayer();
	vars.of(player).set("back", player.getLocation());
});
playerCommand("back", (player, args) -> {
	Location back = vars.of(player).getLocation("back");
	if (back == null) send(player, "<red>You haven't died yet.");
	else player.teleport(back);
});

// Remembers the item in your hand, and gives you a copy
playerCommand("keep", (player, args) -> {
	ItemStack hand = player.getInventory().getItemInMainHand();
	if (hand.isEmpty()) send(player, "<red>Hold an item first.");
	else vars.of(player).set("kept", hand);
});
playerCommand("kept", (player, args) -> {
	ItemStack item = vars.of(player).getItemStack("kept");
	if (item != null) player.give(item);
});
```

## items, mobs and blocks

<!-- search: nbt pdc persistent data container metadata tag custom item entity mob block chest chunk world claim lock owner stattrak -->

Not only players have their own variables. `vars.of(...)` also takes an item, a mob, a block, a chunk or a world. They stay with it: an item keeps them in a chest, on the ground and after a restart.

```java
// A weapon that counts its kills
on(EntityDeathEvent.class, event -> {
	Player killer = event.getEntity().getKiller();
	if (killer == null) return;
	ItemStack weapon = killer.getInventory().getItemInMainHand();
	if (weapon.isEmpty()) return;
	long kills = vars.of(weapon).add("kills", 1);
	weapon.lore(List.of(text("<red>" + kills + " kills")));
});

// Only the one who put down a chest can open it
on(BlockPlaceEvent.class, event -> {
	if (event.getBlock().getType() != Material.CHEST) return;
	vars.of(event.getBlock()).set("owner", event.getPlayer());
});
on(PlayerInteractEvent.class, event -> {
	if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
	UUID owner = vars.of(event.getClickedBlock()).get("owner", UUID.class);
	if (owner == null || owner.equals(event.getPlayer().getUniqueId())) return;
	event.setCancelled(true);
	send(event.getPlayer(), "<red>This isn't your chest.");
});

// A name for a piece of land of 16 by 16 blocks
playerCommand("nameland", "<name...>", (player, args) -> {
	vars.of(player.getChunk()).set("name", args.text("name"));
});
playerCommand("whereami", (player, args) -> {
	String name = vars.of(player.getChunk()).getString("name", "nowhere");
	send(player, "<gray>This is " + escape(name) + ".");
});
```

[`scripts/Claims.java`](scripts.md#claimsjava) uses this for land that's yours.

- Two items only stack when their variables are the same.
- A block loses them when it breaks, or when it becomes another block. A piston takes them along.
- When a mob dies or a world is deleted, they're gone too.
- These are always saved, so their names can't start with a `-`.
- For a player it's always [the player's own](#for-each-player), also in `vars.of(event.getEntity())`.

## only in memory

<!-- search: memory temporary ram minus dash not saved share scripts player entity object -->

A name that starts with `-` isn't saved, so it's gone after a restart. It's still there after a reload, and other scripts can use it too. It can hold anything, also what [can't be saved](#what-fits).

```java
on(PlayerJoinEvent.class, event -> {
	vars.of(event.getPlayer()).set("-joined", Instant.now());
});

playerCommand("session", (player, args) -> {
	Instant joined = vars.of(player).get("-joined", Instant.class);
	if (joined == null) return;
	long minutes = Duration.between(joined, Instant.now()).toMinutes();
	send(player, "<gray>You've been here for " + minutes + " minutes.");
});
```

- Someone who leaves and comes back is a new `Player`. The old one in memory doesn't work any more, so leave the `-` out for players.
- Don't keep objects of [your own classes](script.md#own-classes) in there. A reload makes new classes, and the old objects don't fit those. Only records and enums do.

## what fits

<!-- search: uuid enum type save error can't save serialize convert player offline time date instant duration world block sound enchantment -->

Numbers, text, true and false, [lists and maps](#lists) and [records](#records) can be saved, and also these. Say what you want to have when you read them:

| What | You get it with |
|---|---|
| A player | `vars.get("winner", Player.class)`, and that's `null` when they're offline. `OfflinePlayer.class` and `UUID.class` always work. |
| A mob | `vars.get("pet", Wolf.class)`, `null` when it's dead or far away from everyone |
| A `Location`, `ItemStack`, `Vector`, `BoundingBox`, `PotionEffect`, `Color` | `vars.get("effect", PotionEffect.class)` |
| A block or a world | `vars.get("chest", Block.class)` |
| An enum, like `Material`, `GameMode` or your own | `vars.get("mode", GameMode.class)` |
| A sound, enchantment, biome and other things of Minecraft | `vars.get("sound", Sound.class)` |
| A moment, date or time, like `Instant`, `LocalDate` and `Duration` | `vars.get("until", Instant.class)` |

```java
command("freeze", "<player> <time>", (sender, args) -> {
	Instant until = Instant.now().plusSeconds(args.time("time") / 20);
	vars.of(args.player("player")).set("frozen", until);
	send(sender, "<aqua>That's cold.");
}).permission("my.freeze");

on(PlayerMoveEvent.class, event -> {
	Instant until = vars.of(event.getPlayer()).get("frozen", Instant.class);
	if (until == null || Instant.now().isAfter(until)) return;
	event.setCancelled(true);
	actionBar(event.getPlayer(), "<aqua>You can't move now.");
});
```

If something can't be saved, script.java says it:

```java wrong
playerCommand("save", (player, args) -> vars.set("bag", player.getInventory()));
```

```text
Error in Hello.java line 4 (/save): IllegalArgumentException: Can't save a CraftInventoryPlayer in variable 'bag'. Save numbers, text, true/false, lists, maps, records, enums, ids, players, times or Bukkit types like Location and ItemStack, or start the name with - to keep it in memory only.
```

There, `player.getInventory().getContents()` is what you want.

## backups

<!-- search: backup restore lost go back variables.yml yesterday copy safe -->

script.java saves the variables in `plugins/script.java/variables.yml`. Once a day it puts a copy in the folder `backups` next to it, and it keeps the last 7. You can change how many in the [settings](start.md#settings).

To go back to one of them, stop the server first. Then copy it over `variables.yml`, and start the server again.

## records

<!-- search: record class object struct own type save several values together shop arena -->

A [record](script.md#own-classes) keeps things together, and it can go in a variable too. Its parts can be anything that [fits](#what-fits), also lists and other records.

```java
public class Notes extends Script {
	private record Note(String text, Location place, OfflinePlayer writer, Instant written) {}

	@Override
	public void load() {
		playerCommand("leavenote", "<name> <text...>", (player, args) -> {
			String name = args.text("name").replaceAll("\\W", "_");
			vars.set("notes." + name, new Note(args.text("text"), player.getLocation(), player, Instant.now()));
		});

		command("notes", (sender, args) -> {
			for (String name : vars.keys("notes")) {
				Note note = vars.get("notes." + name, Note.class);
				long days = Duration.between(note.written(), Instant.now()).toDays();
				send(sender, "<yellow>" + escape(note.text()) + " <gray>- " + note.writer().getName()
						+ ", " + days + " days ago");
			}
		});
	}
}
```

You can add a part to the record later. In what was saved before, that part is `null`, `0` or `false`. If you give a part another name, its old value is gone.
