# messages

Text with colors and links, questions, titles, boss bars, sidebars and sounds.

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

With the plugin [PlaceholderAPI](https://modrinth.com/plugin/placeholderapi) you can use what other plugins know, like `%player_name%` or `%luckperms_prefix%`. `send`, `broadcast`, `title`, `sidebar` and everything else on this page fill them in by themselves, for everyone who sees it their own. For other text there's `placeholders`.

```java
playerCommand("whoami", (player, args) -> {
	send(player, "<gray>You're <white>%player_name%<gray> with %player_ping% ms");
	actionBar(player, "<gray>Level %player_level%");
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

## ask

<!-- search: question answer chat input type wait reply prompt conversation -->

`ask` asks a player something. What they write next in the chat is the answer, and nobody else sees it.

```java
playerCommand("petname", (player, args) -> {
	ask(player, "<yellow>What's your pet called?", answer -> {
		vars.of(player).set("pet", answer);
		send(player, "<green>I like the name " + escape(answer) + "!");
	});
});
```

After a minute without an answer, the player can chat normally again.

In [steps](time.md#steps), `ask` can give the answer back. That's shorter when you want to know more than one thing.

```java
playerCommand("newpet", (player, args) -> steps(player, () -> {
	String animal = ask(player, "<yellow>What animal is it?");
	String name = ask(player, "<yellow>And what's its name?");
	broadcast("<gold>" + player.getName() + " has a new pet: " + escape(name + " the " + animal) + "!");
}));
```

## form

<!-- search: dialog window gui input text box checkbox slider dropdown option choice number settings report fill in -->

`form` makes a window where players can fill something in. Each thing has a name, and with that name `answers` has what they filled in.

```java
playerCommand("bug", (player, args) -> {
	form("<red>Something doesn't work")
			.line("<gray>Only the staff sees this.")
			.text("where", "Where is it?")
			.choice("how", "How bad is it?", "I don't mind", "It's annoying", "I can't play")
			.longText("what", "What happens?")
			.button("<green>Send", (user, answers) -> {
				log(user.getName() + " found something: " + answers);
				send(user, "<green>We'll look at " + escape(answers.text("where")) + ". Thanks!");
			})
			.button("Cancel", user -> {})
			.open(player);
});
```

[`scripts/Report.java`](scripts.md#reportjava) is a bigger one.

There are also checkboxes, and sliders for numbers. The last thing in these is what's filled in already.

```java
playerCommand("settings", (player, args) -> {
	PlayerVariables settings = vars.of(player);
	form("<gold>Settings")
			.checkbox("music", "Play music", settings.getBoolean("music"))
			.slider("volume", "How loud?", 1, 10, settings.getInt("volume", 5))
			.button("<green>Save", (user, answers) -> {
				settings.set("music", answers.checked("music"));
				settings.set("volume", answers.number("volume"));
			})
			.open(player);
});
```

With Escape a player closes the form, and then nothing runs.

## yes or no

<!-- search: confirm confirmation are you sure question delete accept -->

`confirm` shows the question with the buttons "Yes" and "No". The code only runs for yes.

```java
playerCommand("reset", (player, args) -> {
	confirm(player, "<red>Do you want to lose all your coins?", user -> {
		vars.of(user).delete("coins");
		send(user, "<gray>You have nothing now.");
	});
});
```

In [steps](time.md#steps) it can also be in an `if`: `if (confirm(player, "Sure?"))`. There, Escape counts as no.

## title

<!-- search: subtitle big text screen fade seconds stay -->

The big text in the middle of the screen, with a smaller line below it. Either of them can be empty.

```java
playerCommand("levelup", (player, args) -> {
	title(player, "<gold>Level up!", "<gray>You're level 5 now");
});

// It stays for 8 seconds, and it doesn't fade in
playerCommand("warning", (player, args) -> {
	title(player, "<red>Stop!", "", seconds(8));
});
```

Like `send` it also takes a whole world, and `title(Bukkit.getServer(), ...)` is for everyone.

## book

<!-- search: book read pages rules help guide written openbook -->

`book` opens a book that a player can read. Every text is a page. They don't get an item, and clicks on the text work like in the chat.

```java
playerCommand("rulebook", (player, args) -> book(player,
		"<dark_red><bold>Rules</bold><newline><newline><black>1. Be nice<newline>2. Don't steal",
		"<black>More about us:<newline><newline><blue><click:open_url:'https://example.com'>Our website</click>"));
```

About 14 lines fit on a page.

## action bar

<!-- search: hotbar actionbar text above -->

The line above the hotbar. It fades after 2 seconds, so send it again to keep it there.

```java
every(seconds(1), () -> {
	for (Player player : players()) {
		int height = player.getLocation().getBlockY();
		actionBar(player, "<gray>Height: <yellow>" + height);
	}
});
```

## boss bar

<!-- search: bossbar progress bar top timer health color -->

The bar at the top of the screen. How full it is goes from 0 to 1. Use it again when something changed.

```java
playerCommand("storm", (player, args) -> {
	repeat(11, seconds(1), i -> {
		double left = 1 - i / 10.0;
		if (left > 0) bossBar(player, "<red>A storm is coming", left, BossBar.Color.RED);
		else hideBossBar(player);
	});
});
```

Without a color it's white. The others are `BLUE`, `GREEN`, `PINK`, `PURPLE`, `RED` and `YELLOW`. A script has one bar for each player, and it's gone when the script is.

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

Teams and numbers next to names, like the ones from `/team` and `/scoreboard`, stay as they are.

## sound

<!-- search: play music noise volume pitch note anvil ding -->

```java
playerCommand("ding", (player, args) -> {
	// Only this player hears it
	sound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP);
});

playerCommand("anvil", (player, args) -> {
	// It comes from a place, and everyone who's near hears it
	sound(player.getLocation(), Sound.BLOCK_ANVIL_LAND);
});
```

Two numbers say how loud it is, and how high: 0.5 is low, 1 is normal and 2 is high.

```java
playerCommand("scale", (player, args) -> steps(player, () -> {
	for (double pitch = 0.5; pitch <= 2; pitch += 0.1) {
		sound(player, Sound.BLOCK_NOTE_BLOCK_HARP, 1, pitch);
		pause(ticks(3));
	}
}));
```

`players().forEach(player -> sound(player, Sound.ENTITY_ENDER_DRAGON_GROWL))` is for everyone on the server.

It can also be [a sound of your own](textures.md#your-own-sounds).

## tab list

<!-- search: tablist header footer player list name ping -->

The text above and below the list of players. Like with the sidebar, use it again when something changed.

```java
every(seconds(5), () -> {
	for (Player player : players()) {
		tabList(player, "<gold><bold>My server",
				"<gray>Online: <green>" + players().size()
						+ "<newline><gray>Ping: <green>" + player.getPing() + " ms");
	}
});

// The names in the list itself
on(PlayerJoinEvent.class, event -> {
	Player player = event.getPlayer();
	player.playerListName(text("<green>" + player.getName()));
});
```

## name tag

<!-- search: nametag above head prefix suffix rank team color hide name glow scoreboard tab list order -->

What everyone sees above a player's head. `<name>` is where their name goes.

```java
on(PlayerJoinEvent.class, event -> {
	Player player = event.getPlayer();
	if (player.hasPermission("my.staff")) nameTag(player, "<red>[Staff] <white><name>");
	else nameTag(player, "<gray><name>");
});
```

It's in the tab list too, and in what the game says about them, like "[Staff] Steve drowned". For the chat, see [chat](events.md#chat).

The name in the middle always is the real one. It can have one of the 16 colors that the game has names for, and others turn into the closest of those. With `player.setGlowing(true)` they also glow in that color.

Use it again when something changed. An empty text hides the name, and `resetNameTag` gives them the usual one back.

```java
every(seconds(5), () -> {
	for (Player player : players()) {
		nameTag(player, "<aqua><name> <gray>(level " + player.getLevel() + ")");
	}
});

playerCommand("hidename", (player, args) -> {
	nameTag(player, "");
	send(player, "<gray>Nobody sees your name for a minute.");
	later(minutes(1), () -> resetNameTag(player));
});
```

[`scripts/Ranks.java`](scripts.md#ranksjava) uses this for ranks.

A player can only be in one team. If you use the game's own `/team`, whoever has a name tag isn't in their team as long as they have it.
