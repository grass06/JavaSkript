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

<!-- search: args number integer parse text word input dice -->

`args` has the words after the command. `args[0]` is the first one, and `args.length` is how many there are. Always check that there are enough of them.

```java
// "/dice" rolls 1 to 6, "/dice 20" rolls 1 to 20
command("dice", (sender, args) -> {
	int sides = 6;
	if (args.length > 0) {
		if (!args[0].matches("\\d{1,4}") || args[0].matches("0+")) {
			send(sender, "<red>" + escape(args[0]) + " isn't a number of sides.");
			return;
		}
		sides = Integer.parseInt(args[0]);
	}
	int rolled = ThreadLocalRandom.current().nextInt(1, sides + 1);
	send(sender, "<yellow>You rolled " + rolled + ".");
});

// All words together
command("echo", (sender, args) -> send(sender, escape(String.join(" ", args))));
```

## find a player

<!-- search: target other online name exact offline null -->

`player(name)` is the online player with exactly that name. When there's nobody, it's `null`, which means nothing.

```java
playerCommand("hug", (player, args) -> {
	if (args.length == 0) {
		send(player, "<red>Use /hug <player>.");
		return;
	}
	Player other = player(args[0]);
	if (other == null) {
		send(player, "<red>" + escape(args[0]) + " isn't online.");
		return;
	}
	send(player, "<light_purple>You hugged " + other.getName() + ".");
	send(other, "<light_purple>" + player.getName() + " hugged you!");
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

## suggestions

<!-- search: tab complete completion tabcomplete autocomplete options gamemode -->

Without `tabComplete`, the names of online players are suggested. With it, you say what fits. `args.length` is 1 while someone types the first word. Words that don't start with what was typed are left out for you.

```java
playerCommand("gm", (player, args) -> {
	switch (args.length == 1 ? args[0].toLowerCase() : "") {
		case "survival" -> player.setGameMode(GameMode.SURVIVAL);
		case "creative" -> player.setGameMode(GameMode.CREATIVE);
		case "spectator" -> player.setGameMode(GameMode.SPECTATOR);
		default -> send(player, "<red>Use /gm survival, creative or spectator.");
	}
}).permission("my.gm").tabComplete((sender, args) -> {
	return args.length == 1 ? List.of("survival", "creative", "spectator") : List.of();
});
```

## subcommands

<!-- search: sub command switch start stop event -->

One command that does different things, depending on the first word.

```java
public class ServerEvent extends Script {
	private boolean running;

	@Override
	public void load() {
		command("event", (sender, args) -> {
			switch (args.length == 0 ? "info" : args[0].toLowerCase()) {
				case "start" -> {
					running = true;
					broadcast("<gold>The event has started!");
				}
				case "stop" -> {
					running = false;
					broadcast("<gold>The event is over.");
				}
				case "info" -> send(sender, running ? "<green>It's on." : "<gray>It's off.");
				default -> send(sender, "<red>Use /event start, stop or info.");
			}
		}).tabComplete((sender, args) -> {
			return args.length == 1 ? List.of("start", "stop", "info") : List.of();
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
