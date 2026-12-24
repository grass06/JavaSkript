# variables

Keep numbers, text, places and items, also after a restart.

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

<!-- search: getint getlong getdouble getboolean getstring getlocation getitemstack getlist default fallback type class -->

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
	ItemStack prize = vars.getItemStack("prize"); // null too

	// Anything else
	BoundingBox arena = vars.get("arena", BoundingBox.class);
	Object something = vars.get("something");
	log(Arrays.asList(lives, time, speed, open, motto, staff, spawn, prize, arena, something));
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

<!-- search: list array add remove size contains map copy -->

Reading a list gives you a copy. Set it again after you changed it. The same goes for locations and items.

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

## only in memory

<!-- search: memory temporary ram minus dash not saved share scripts player entity object -->

A name that starts with `-` isn't saved, so it's gone after a restart. It's still there after a reload, and other scripts can use it too. It can hold anything, also what [can't be saved](#what-fits), like a moment.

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

Don't keep objects of [your own classes](script.md#own-classes) in there. A reload makes new classes, and the old objects don't fit those.

## what fits

<!-- search: uuid enum type save error can't save serialize convert -->

Numbers, text, true and false, lists and maps can be saved, and Bukkit's own types that a config file can hold: `Location`, `ItemStack`, `Vector`, `BoundingBox`, `PotionEffect`, `Color` and a few more.

Turn anything else into text first, and back when you read it.

```java
command("winner", (sender, args) -> {
	if (sender instanceof Player player) {
		vars.set("winner", player.getUniqueId().toString());
		vars.set("winnermode", player.getGameMode().name());
	}
	if (!vars.has("winner")) return;
	UUID winner = UUID.fromString(vars.getString("winner"));
	GameMode mode = GameMode.valueOf(vars.getString("winnermode"));
	send(sender, "<gray>" + Bukkit.getOfflinePlayer(winner).getName() + " won in " + mode);
});
```

If you forget that, script.java says it:

```java wrong
command("winner", (sender, args) -> vars.set("winner", UUID.randomUUID()));
```

```text
Error in Hello.java line 4 (/winner): IllegalArgumentException: Can't save a UUID in variable 'winner'. Save numbers, text, true/false, lists, maps or Bukkit types like Location and ItemStack, or start the name with - to keep it in memory only.
```
