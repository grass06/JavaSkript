# messages

Text with colors and links, titles, boss bars, sidebars and sounds.

## send

<!-- search: message tell broadcast chat everyone console world -->

`send` is for one player, or whoever used a command. `broadcast` is for everyone.

```java
playerCommand("rules", (player, args) -> {
	send(player, "<gold>The rules");
	send(player, "<gray>1. Be nice");
	send(player, "<gray>2. Don't cheat");
});

command("news", "<message...>", (sender, args) -> {
	broadcast("<gold>[News] <white>" + escape(args.text("message")));
}).permission("my.news");
```

`send` also takes a whole world, or the console.

```java
send(world("world_nether"), "<red>It's getting hot in here.");
send(Bukkit.getConsoleSender(), "<yellow>Only the console sees this.");
```

## colors

<!-- search: color code bold italic underline hex rgb gradient rainbow minimessage format & -->

Colors and styles are tags like `<green>`. A tag counts until the end, or until it's closed with a `/`. Codes like `&a` don't work.

```java
playerCommand("colors", (player, args) -> {
	send(player, "<green>Green, <bold>green and bold</bold>, just green");
	send(player, "<gray>It was <strikethrough>100</strikethrough>, now it's <gold>50");
	send(player, "<#4DCDA4>Any color you like");
	send(player, "<gradient:#4DCDA4:#7AA2F7>From one color to another</gradient>");
	send(player, "<rainbow>All of them</rainbow>");
});
```

```chat
<green>Green, <bold>green and bold</bold>, just green
<gray>It was <strikethrough>100</strikethrough>, now it's <gold>50
<#4DCDA4>Any color you like
<gradient:#4DCDA4:#7AA2F7>From one color to another</gradient>
<rainbow>All of them</rainbow>
```

These are the names, next to the codes you may know:

- `&0` `<black>`
- `&1` `<dark_blue>`
- `&2` `<dark_green>`
- `&3` `<dark_aqua>`
- `&4` `<dark_red>`
- `&5` `<dark_purple>`
- `&6` `<gold>`
- `&7` `<gray>`
- `&8` `<dark_gray>`
- `&9` `<blue>`
- `&a` `<green>`
- `&b` `<aqua>`
- `&c` `<red>`
- `&d` `<light_purple>`
- `&e` `<yellow>`
- `&f` `<white>`
- `&l` `<bold>`
- `&o` `<italic>`
- `&n` `<underlined>`
- `&m` `<strikethrough>`
- `&k` `<obfuscated>`
- `&r` `<reset>`

There's more, like `<newline>` and `<key:key.jump>`. The [MiniMessage docs](https://docs.papermc.io/adventure/minimessage/format/) have all tags. `text("<gold>Hi")` turns the same kind of text into what Paper's own methods want, for example for an item's name.

## click and hover

<!-- search: button link url tooltip run_command suggest_command open_url copy -->

Text can do something when a player clicks on it or points at it.

```java
playerCommand("links", (player, args) -> {
	send(player, "<aqua><click:run_command:'/spawn'>[Go to the spawn]");
	send(player, "<green><click:suggest_command:'/msg '>[Write to someone]");
	send(player, "<gold><click:open_url:'https://papermc.io'>[Open a website]");
	send(player, "<yellow><click:copy_to_clipboard:'play.example.com'>[Copy the address]");
	send(player, "<gray><hover:show_text:'<red>Boo!'>Point at this");

	// Both
	send(player, "<aqua><click:run_command:'/kit'><hover:show_text:'Once a day'>[Get kit]");
});
```

```chat
<aqua><click:run_command:'/spawn'>[Go to the spawn]
<green><click:suggest_command:'/msg '>[Write to someone]
<gold><click:open_url:'https://papermc.io'>[Open a website]
<yellow><click:copy_to_clipboard:'play.example.com'>[Copy the address]
<gray><hover:show_text:'<red>Boo!'>Point at this
<aqua><click:run_command:'/kit'><hover:show_text:'Once a day'>[Get kit]
```

## what players wrote

<!-- search: escape input safe tags inject -->

Put `escape` around text that a player wrote. Without it they could use tags and [placeholders](#placeholders) too, and send clickable links in your messages.

```java
playerCommand("shout", "<message...>", (player, args) -> {
	broadcast("<red>" + player.getName() + " shouts: <white>" + escape(args.text("message")));
});
```

## placeholders

<!-- search: placeholderapi papi percent %player_name% luckperms prefix vault tab own expansion other plugins -->

With the plugin [PlaceholderAPI](https://modrinth.com/plugin/placeholderapi) you can use what other plugins know, like `%player_name%` or `%luckperms_prefix%`. `send`, `broadcast` and `sidebar` fill them in by themselves, for everyone who sees it their own. For other text there's `placeholders`.

```java
playerCommand("whoami", (player, args) -> {
	send(player, "<gray>You're <white>%player_name%<gray> with %player_ping% ms");
	player.sendActionBar(text(placeholders(player, "<gray>Level %player_level%")));
});

// Everyone sees the prefix of the player who joined, not their own
on(PlayerJoinEvent.class, event -> {
	broadcast(placeholders(event.getPlayer(), "%luckperms_prefix%%player_name% <gray>joined"));
});
```

Most of them have to be downloaded once, for example with `/papi ecloud download Player` and then `/papi reload`. One that nobody knows stays as you typed it.

`placeholder` makes your own. This one is `%script_coins%`, and other plugins can use it too, like in a tab list or a hologram. In scripts your own ones also work without PlaceholderAPI.

```java
placeholder("coins", player -> vars.of(player).getInt("coins"));
placeholder("online", () -> players().size());

every(seconds(1), () -> {
	for (Player player : players()) {
		sidebar(player, "<gold>My server", "Coins: %script_coins%", "Online: %script_online%");
	}
});
```

## title

<!-- search: subtitle big text screen fade -->

The big text in the middle of the screen, with a smaller line below it.

```java
playerCommand("levelup", (player, args) -> {
	player.showTitle(Title.title(text("<gold>Level up!"), text("<gray>You're level 5 now")));
});

playerCommand("warning", (player, args) -> {
	// How long it fades in, stays and fades out
	Title.Times times = Title.Times.times(
			Duration.ZERO, Duration.ofSeconds(8), Duration.ofSeconds(1));
	player.showTitle(Title.title(text("<red>Stop!"), text(""), times));
});
```

## action bar

<!-- search: hotbar actionbar text above -->

The line above the hotbar. It fades after 2 seconds, so send it again to keep it there.

```java
every(seconds(1), () -> {
	for (Player player : players()) {
		int height = player.getLocation().getBlockY();
		player.sendActionBar(text("<gray>Height: <yellow>" + height));
	}
});
```

## boss bar

<!-- search: bossbar progress bar top timer -->

The bar at the top of the screen. How full it is goes from 0 to 1.

```java
playerCommand("storm", (player, args) -> {
	BossBar bar = BossBar.bossBar(text("<red>A storm is coming"), 1,
			BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
	player.showBossBar(bar);

	every(seconds(1), timer -> {
		if (bar.progress() > 0.1) {
			bar.progress(bar.progress() - 0.1f);
		} else {
			player.hideBossBar(bar);
			timer.cancel();
		}
	});
});
```

## sidebar

<!-- search: scoreboard board lines right side kills ping score objective list -->

Lines on the right side of the screen, up to 15. Use it again when something changed. Only what's different is sent, so once a second is fine.

```java
every(seconds(1), () -> {
	for (Player player : players()) {
		sidebar(player, "<gold><bold>My server",
				"<gray>Online: <green>" + players().size(),
				"",
				"<gray>Ping: <green>" + player.getPing() + " ms");
	}
});
```

The lines can also be a `List<String>`. `hideSidebar(player)` takes it away again, like in [`scripts/Sidebar.java`](scripts.md#sidebarjava).

A player only sees one scoreboard at a time. While the sidebar is there, the server's own one isn't, so the colors of its teams don't show.

## sound

<!-- search: play music noise volume pitch -->

The numbers are how loud it is, and how high: 0.5 is low, 1 is normal and 2 is high.

```java
playerCommand("ding", (player, args) -> {
	// Only this player hears it
	player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1, 1.5f);
});

playerCommand("anvil", (player, args) -> {
	// Everyone close by hears it
	player.getWorld().playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 1, 1);
});
```

## tab list

<!-- search: tablist header footer player list -->

The text above and below the list of players.

```java
on(PlayerJoinEvent.class, event -> {
	Player player = event.getPlayer();
	player.sendPlayerListHeader(text("<gold>My server"));
	player.sendPlayerListFooter(text("<gray>Hi " + player.getName()));
	player.playerListName(text("<green>" + player.getName()));
});
```
