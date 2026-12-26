# commands

Your own commands, with arguments, permissions and suggestions.

## make one

<!-- search: command slash heal ping console playercommand -->

`command` makes one for players and the console. `playerCommand` makes one that only players can use, and gives you the player.

```java
command("ping", (sender, args) -> send(sender, "<green>Pong!"));

playerCommand("heal", (player, args) -> {
	player.heal(20);
	player.setFoodLevel(20);
	send(player, "<green>You feel a lot better.");
});
```

## arguments

<!-- search: args number integer parse text word input dice type player amount item world range choice optional check wrong pattern brigadier -->

Write what has to follow in its own quotes behind the name. Your code only runs when that's right, and `args` has everything by its name.

```java
playerCommand("reward", "<player> <item> [amount:1..64]", (player, args) -> {
	Player winner = args.player("player");
	winner.give(ItemStack.of(args.item("item"), args.number("amount", 1)));
	send(player, "<green>You gave " + winner.getName() + " a reward.");
}).permission("my.reward");

// "/dice" rolls 1 to 6, "/dice 20" rolls 1 to 20
command("dice", "[sides:2..1000]", (sender, args) -> {
	int rolled = ThreadLocalRandom.current().nextInt(1, args.number("sides", 6) + 1);
	send(sender, "<yellow>You rolled " + rolled + ".");
});

// Everything behind the command is one text
command("echo", "<message...>", (sender, args) -> {
	send(sender, escape(args.text("message")));
});
```

While they type, players see what fits. When something's wrong, they hear why:

```chat
<red>Stev isn't online.
<red>99 is too high, the highest is 64.
<red>Use /reward <player> <item> [amount].
```

What's in `< >` has to be there. What's in `[ ]` can be left out. Then say what to use instead, like the 6 in `args.number("sides", 6)`, or ask with `args.has("sides")` if it's there.

| You write | What fits | You get it with |
|---|---|---|
| `<player>` | Someone who's online | `args.player("player")` |
| `<amount>` | A whole number, 1 or higher | `args.number("amount")` |
| `<number>` | Any whole number | `args.number("number")` |
| `<decimal>` | A number like 2.5 | `args.decimal("decimal")` |
| `<item>` | An item like bread | `args.item("item")` |
| `<world>` | A world | `args.world("world")` |
| `<players>` | One or more players, like Steve or `@a` | `args.players("players")` |
| `<offlineplayer>` | Someone who was here before, also when they're gone now | `args.offlinePlayer("offlineplayer")` |
| `<entity>` | One player, animal or anything else, like `@n[type=cow]` | `args.entity("entity")` |
| `<targets>` | One or more of them, like `@e[type=cow]` | `args.entities("targets")` |
| `<location>` | A place like `10 64 10` or `~ ~5 ~` | `args.location("location")` |
| `<vector>` | A direction like `0,1,0` | `args.vector("vector")` |
| `<time>` | A time like `30s`, `5m` or `1h30m` | `args.time("time")`, in ticks |
| `<name>` | One word. Every name that isn't in this list means that. | `args.text("name")` |
| `<message...>` | All that's left of the line. Only the last one can be like that. | `args.text("message")` |

Put a name and a `:` in front to call it something else. `<price:amount>` is an amount that you get with `args.number("price")`. Two more only work like that:

| You write | What fits | You get it with |
|---|---|---|
| `<mode:on\|off>` | One of these words. There can be more than two. | `args.text("mode")` |
| `<price:1..64>` | A whole number from 1 to 64. The first or the last number can be left out. | `args.number("price")` |
| `<speed:0.5..2.0>` | A number like 1.5 | `args.decimal("speed")` |

## targets and places

<!-- search: selector @a @e @p @n @s entity entities targets launch velocity vector location coordinates world time duration all players mobs -->

Minecraft finds the players and entities for you, so everything that works in its own commands works here too. Only operators can use selectors like `@e[type=cow]`. Others can write a name.

```java
// "/launch @e[type=cow] 0,2,0" makes every cow fly
command("launch", "<targets> <speed:vector>", (sender, args) -> {
	for (Entity target : args.entities("targets")) {
		target.setVelocity(args.vector("speed"));
	}
}).permission("my.launch");

// "/bring @a" gets everyone to you, and "/bring @a 0 100 0" to that place
playerCommand("bring", "<players> [to:location]", (player, args) -> {
	Location to = args.location("to", player.getLocation());
	for (Player target : args.players("players")) target.teleportAsync(to);
}).permission("my.bring");

// "/ride @n[type=horse]"
playerCommand("ride", "<entity>", (player, args) -> {
	args.entity("entity").addPassenger(player);
}).permission("my.ride");

// "/goto world_nether"
playerCommand("goto", "<world>", (player, args) -> {
	player.teleportAsync(args.world("world").getSpawnLocation());
}).permission("my.goto");

// "/size Steve 0.5"
command("size", "<player> <size:0.1..10.0>", (sender, args) -> {
	Player player = args.player("player");
	player.getAttribute(Attribute.SCALE).setBaseValue(args.decimal("size"));
}).permission("my.size");

// "/remind 1h30m Look at the furnace"
playerCommand("remind", "<time> <what...>", (player, args) -> {
	String what = args.text("what");
	later(args.time("time"), () -> send(player, "<yellow>Reminder: <white>" + escape(what)));
	send(player, "<green>I'll tell you.");
});
```

## subcommands

<!-- search: sub command switch start stop event same name several -->

What isn't in `< >` or `[ ]` has to be typed like that. So `"set <name>"` makes `/home set <name>`. Use the same name as often as you want: every subcommand has its own code, and its own permission and cooldown.

```java
public class ServerEvent extends Script {
	private boolean running;

	@Override
	public void load() {
		command("event", "start <prize:item>", (sender, args) -> {
			running = true;
			broadcast("<gold>The event has started! You can win: " + args.text("prize"));
		}).permission("my.event");

		command("event", "stop", (sender, args) -> {
			running = false;
			broadcast("<gold>The event is over.");
		}).permission("my.event");

		// Only "/event"
		command("event", "", (sender, args) -> {
			send(sender, running ? "<green>It's on." : "<gray>It's off.");
		});
	}
}
```

When someone gets it wrong, they see what there is:

```chat
<red>Use /event start <prize>, /event stop or /event.
```

## find a player

<!-- search: target other online name exact offline offlineplayer seen null uuid last -->

With `<player>` in a command there's always someone who's online. `<offlineplayer>` also finds people who were here before.

```java
command("seen", "<who:offlineplayer>", (sender, args) -> {
	OfflinePlayer who = args.offlinePlayer("who");
	if (who.isOnline()) {
		send(sender, "<green>" + who.getName() + " is here now.");
		return;
	}
	long ticks = (System.currentTimeMillis() - who.getLastSeen()) / 50; // A tick has 50 milliseconds
	send(sender, "<gray>" + who.getName() + " was here " + timeText(ticks) + " ago.");
});

// Their variables are there too
command("setcoins", "<who:offlineplayer> <amount>", (sender, args) -> {
	vars.of(args.offlinePlayer("who")).set("coins", args.number("amount"));
	send(sender, "<green>Done.");
}).permission("my.coins");
```

For a name from somewhere else there's `player(name)`: the online player with exactly that name. It's `null` when there's nobody.

```java
command("admin", (sender, args) -> {
	Player admin = player("Notch");
	if (admin == null) send(sender, "<red>The admin isn't online.");
	else send(sender, "<green>The admin is in " + admin.getWorld().getName() + ".");
});
```

## options

<!-- search: aliases permission description usage help op operator fly -->

Options go behind the command. For players without the permission it's as if the command doesn't exist: it isn't suggested, and they get "Unknown or incomplete command". Operators have every permission.

```java
playerCommand("fly", (player, args) -> {
	boolean on = !player.getAllowFlight();
	player.setAllowFlight(on);
	send(player, on ? "<green>You can fly now." : "<red>You can't fly anymore.");
}).permission("my.fly")
		.aliases("flight", "wings")
		.description("Turns flying on or off")
		.usage("/fly");
```

## cooldown

<!-- search: wait again spam limit feed last used reset time left once per day -->

Makes players wait until they can use the command again. The time is saved, so a restart doesn't change it. The console never has to wait.

```java
playerCommand("feed", (player, args) -> {
	if (player.getFoodLevel() == 20) {
		send(player, "<gray>You aren't hungry.");
		resetCooldown("feed", player); // This time doesn't count
		return;
	}
	player.setFoodLevel(20);
	send(player, "<green>That was good.");
}).cooldown(minutes(5));
```

```chat
<red>You can use /feed again in 4 minutes and 12 seconds.
```

`resetCooldown` works from everywhere, so an admin command can use it too. For a subcommand it's `resetCooldown("kit daily", player)`.

## suggestions

<!-- search: tab complete completion tabcomplete autocomplete options gamemode -->

Players, items, worlds, choices and subcommands are suggested by themselves. For other names you say with `tabComplete` what fits. Words that don't start with what was typed are left out for you.

```java
playerCommand("gm", "<mode:survival|creative|spectator>", (player, args) -> {
	player.setGameMode(GameMode.valueOf(args.text("mode").toUpperCase()));
}).permission("my.gm");

playerCommand("place", "save <name>", (player, args) -> {
	vars.set("places." + args.text("name"), player.getLocation());
	send(player, "<green>Saved.");
});

playerCommand("place", "visit <name>", (player, args) -> {
	Location place = vars.getLocation("places." + args.text("name"));
	if (place == null) send(player, "<red>There's no place with that name.");
	else player.teleportAsync(place);
}).tabComplete((sender, args) -> vars.keys("places"));
```

In `tabComplete`, `args` has the words that were typed so far. A command without arguments asks it about every word, and `args.length` says which one it is. Without `tabComplete`, everyone who's online is suggested there.

## all in one text

<!-- search: args[0] array old words split string without arguments -->

The arguments can also go in the same quotes as the name. Then `args` has the words: `args[0]` is the first one, and numbers and items are still text. Entities, places, vectors and times don't work like this.

```java
command("sum <first:number> <second:number>", (sender, args) -> {
	int sum = Integer.parseInt(args[0]) + Integer.parseInt(args[1]);
	send(sender, "<yellow>That's " + sum + ".");
});

playerCommand("hug <player>", (player, args) -> {
	Player other = player(args[0]);
	send(other, "<light_purple>" + player.getName() + " hugged you!");
});

// Without arguments you get everything that was typed, and check it yourself
command("words", (sender, args) -> {
	send(sender, "<gray>That's " + args.length + " words.");
});
```

## replace

<!-- search: override vanilla minecraft existing block disable list -->

A command of a script goes before one with the same name from the server or a plugin. When the script is gone, the old one is back. Until then you can still reach it with its plugin's name in front, like `/minecraft:list`.

```java
command("list", (sender, args) -> {
	String names = players().stream().map(Player::getName).collect(Collectors.joining(", "));
	send(sender, "<gray>Online (" + players().size() + "): <white>" + names);
});

// Turns a command off
command("me", (sender, args) -> send(sender, "<red>That's off on this server."));
```
