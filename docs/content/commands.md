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

<!-- search: args number integer parse text word input dice type player amount item world range choice optional check wrong pattern -->

Write behind the name what has to follow. Your code only runs when that's right, and `args` has what was typed. `args[0]` is the first one.

```java
playerCommand("reward <player> <item> [amount:1..64]", (player, args) -> {
	Material item = Material.valueOf(args[1]);
	int amount = args.length > 2 ? Integer.parseInt(args[2]) : 1;
	player(args[0]).give(ItemStack.of(item, amount));
	send(player, "<green>You gave " + args[0] + " a reward.");
}).permission("my.reward");

// "/dice" rolls 1 to 6, "/dice 20" rolls 1 to 20
command("dice [sides:2..1000]", (sender, args) -> {
	int sides = args.length > 0 ? Integer.parseInt(args[0]) : 6;
	int rolled = ThreadLocalRandom.current().nextInt(1, sides + 1);
	send(sender, "<yellow>You rolled " + rolled + ".");
});

// Everything behind the command is one text
command("echo <message...>", (sender, args) -> send(sender, escape(args[0])));
```

When something's wrong, they see what:

```chat
<red>Stev isn't online. Use /reward <player> <item> [amount].
<red>99 is too high, the highest is 64. Use /reward <player> <item> [amount].
```

What's in `< >` has to be there. What's in `[ ]` can be left out, and then `args` is shorter.

| You write | What fits |
|---|---|
| `<player>` | Someone who's online. Get them with `player(args[0])`. |
| `<amount>` | A whole number, 1 or higher. Get it with `Integer.parseInt(args[0])`. |
| `<number>` | Any whole number |
| `<decimal>` | A number like 2.5. Get it with `Double.parseDouble(args[0])`. |
| `<item>` | An item like bread. Get it with `Material.valueOf(args[0])`. |
| `<world>` | A world. Get it with `world(args[0])`. |
| `<on\|off>` | One of these words. There can be more than two. |
| `<price:1..64>` | A whole number from 1 to 64. The first or the last number can be left out, and `0.5..2.0` is for numbers like 1.5. |
| `<name>` | One word. Every name that isn't in this list means that. |
| `<message...>` | All that's left of the line. Only the last one can be like that. |

`<price:amount>` is an amount that's called price. Players see that name when they get it wrong.

Without anything behind the name, `args` has all words that were typed, and you check them yourself.

## find a player

<!-- search: target other online name exact offline seen null -->

`player(name)` is the online player with exactly that name. After `<player>` there always is one. With a name from somewhere else it can be `null`, which means that there's nobody.

```java
playerCommand("hug <player>", (player, args) -> {
	Player other = player(args[0]);
	send(player, "<light_purple>You hugged " + other.getName() + ".");
	send(other, "<light_purple>" + player.getName() + " hugged you!");
});

// This one also finds players who aren't online
command("seen <name>", (sender, args) -> {
	OfflinePlayer other = Bukkit.getOfflinePlayerIfCached(args[0]);
	if (other == null) {
		send(sender, "<red>Nobody knows " + escape(args[0]) + ".");
		return;
	}
	Instant last = Instant.ofEpochMilli(other.getLastSeen());
	long hours = Duration.between(last, Instant.now()).toHours();
	send(sender, "<gray>" + other.getName() + " was here " + hours + " hours ago.");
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

`resetCooldown` works from everywhere, so an admin command can use it too.

## suggestions

<!-- search: tab complete completion tabcomplete autocomplete options gamemode -->

Players, items, worlds and choices are suggested by themselves. For other names you say with `tabComplete` what fits. Words that don't start with what was typed are left out for you.

```java
playerCommand("gm <survival|creative|spectator>", (player, args) -> {
	player.setGameMode(GameMode.valueOf(args[0].toUpperCase()));
}).permission("my.gm");

playerCommand("saveplace <name>", (player, args) -> {
	vars.set("places." + args[0], player.getLocation());
	send(player, "<green>Saved.");
});

playerCommand("visit <place>", (player, args) -> {
	Location place = vars.getLocation("places." + args[0]);
	if (place == null) send(player, "<red>There's no place with that name.");
	else player.teleportAsync(place);
}).tabComplete((sender, args) -> vars.keys("places"));
```

When there's nothing behind the name of the command, `tabComplete` is asked about every word, and `args.length` says which one it is. Without `tabComplete`, everyone who's online is suggested.

## subcommands

<!-- search: sub command switch start stop event -->

One command that does different things, depending on the first word.

```java
public class ServerEvent extends Script {
	private boolean running;

	@Override
	public void load() {
		command("event <start|stop|info>", (sender, args) -> {
			switch (args[0]) {
				case "start" -> {
					running = true;
					broadcast("<gold>The event has started!");
				}
				case "stop" -> {
					running = false;
					broadcast("<gold>The event is over.");
				}
				case "info" -> send(sender, running ? "<green>It's on." : "<gray>It's off.");
			}
		});
	}
}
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
