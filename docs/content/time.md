# time

Wait, repeat, count down, and do slow things next to the server.

## later

<!-- search: wait delay after schedule once ticks seconds minutes -->

Only the code inside waits. What comes after `later` runs right away. If you want `wait` like in Skript, use [steps](#steps).

```java
playerCommand("wait", (player, args) -> {
	send(player, "This is first");
	later(seconds(2), () -> {
		send(player, "This is third, 2 seconds later");
	});
	send(player, "This is second");
});
```

Times are in ticks, and there are 20 in a second. These make them for you: `ticks(5)`, `seconds(1.5)`, `minutes(10)` and `hours(24)`.

## every

<!-- search: repeat loop timer periodical interval announce tips -->

The first time is after one period. It stops when the script is gone.

```java
List<String> tips = List.of("Use /spawn to get back.", "Read the /rules.", "Vote daily!");

every(minutes(5), () -> {
	broadcast("<gold>Tip: <yellow>" + random(tips));
});
```

## repeat

<!-- search: loop times wait in loop pause between count number step animation -->

Runs code a number of times, with a pause in between. `i` counts along, and it's 0 the first time.

```java
// Builds a tower, one block at a time
playerCommand("tower", (player, args) -> {
	Block bottom = player.getLocation().getBlock().getRelative(3, 0, 0);
	repeat(20, ticks(2), i -> bottom.getRelative(0, i, 0).setType(Material.GLASS));
});

// Leaves a trail for 10 seconds, or until they leave
playerCommand("trail", (player, args) -> repeat(100, ticks(2), (i, timer) -> {
	if (player.isOnline()) {
		particles(Particle.FLAME, player.getLocation());
	} else {
		timer.cancel();
	}
}));
```

## steps

<!-- search: wait pause delay sequence one after the other cutscene story quest dialog talk until answer loop while -->

In `steps`, everything below a `pause` waits, like with `wait` in Skript.

```java
// A little tour for new players
playerCommand("tour", (player, args) -> steps(player, () -> {
	send(player, "<gold>Guide: <white>Welcome! Sneak when you're ready.");
	pauseUntil(() -> player.isSneaking());
	send(player, "<gold>Guide: <white>Good. Here's something to eat.");
	player.give(ItemStack.of(Material.BREAD, 3));
	pause(seconds(3));

	String name = ask(player, "<gold>Guide: <white>What should I call you?");
	send(player, "<gold>Guide: <white>Nice to meet you, " + escape(name) + "!");
	if (confirm(player, "Do you want to see the spawn?")) {
		player.teleport(player.getWorld().getSpawnLocation());
	}
}));
```

- `pauseUntil` waits until something is true. It looks every tick.
- `ask` and `confirm` give the answer back when there's no `->` in them. When a player doesn't answer in a minute, the steps stop there. For `confirm` they have all the time they want.
- With `steps(player, () -> ...)` they stop when that player leaves. With only `steps(() -> ...)` they go on.
- What's below the steps doesn't wait for them. It runs at the first `pause`. To cancel an event, do that before the first `pause`.

`steps` gives you a [task](#stop), like `later`, so you can stop them. They also stop when the script reloads. What's in `finally` runs in any case, so that's the place to clean up:

```java
playerCommand("levitate", (player, args) -> steps(player, () -> {
	player.setGravity(false);
	player.setVelocity(new Vector(0, 0.3, 0));
	try {
		pause(seconds(5));
	} finally {
		// Also when they leave, or when the script reloads
		player.setGravity(true);
	}
}));
```

Every one that waits needs a bit of memory, so there can be 500 at the same time. For something that happens every tick, `every` is faster.

## stop

<!-- search: cancel task iscancelled end timer toggle -->

From the inside, a timer gets itself, so it can stop itself. From the outside, keep what `later`, `every` or `repeat` gives you.

```java
public class Hearts extends Script {
	private Task hearts;

	@Override
	public void load() {
		// Stops by itself when they leave
		playerCommand("music", (player, args) -> every(ticks(10), timer -> {
			if (!player.isOnline()) {
				timer.cancel();
				return;
			}
			particles(Particle.NOTE, player.getEyeLocation());
		}));

		// The first time it starts, the second time it stops
		playerCommand("hearts", (player, args) -> {
			if (hearts != null && !hearts.isCancelled()) {
				hearts.cancel();
				return;
			}
			hearts = every(ticks(5), () -> {
				Location head = player.getEyeLocation();
				head.getWorld().spawnParticle(Particle.HEART, head, 3, 0.5, 0.5, 0.5);
			});
		});
	}
}
```

## countdown

<!-- search: 3 2 1 go start game timer -->

These are [steps](#steps), so the code can wait in the middle.

```java
command("start", (sender, args) -> steps(() -> {
	for (int i = 5; i > 0; i--) {
		broadcast("<yellow>" + i + "...");
		pause(seconds(1));
	}
	broadcast("<green><bold>Go!");
})).permission("my.start");
```

## every day

<!-- search: daily clock hour date time of day schedule midnight reset -->

By the clock of the server's computer. When the server is off at that time, it runs as soon as the server is back.

```java
everyDay("20:00", () -> broadcast("<gold>It's 8 o'clock. Happy hour!"));

// Everyone can open a chest again
everyDay("0:00", () -> vars.delete("chestopened"));
```

## cooldown

<!-- search: wait again delay limit spam dash ability timer left -->

`onCooldown` is true while a player still has to wait. When they don't, it's false and their time starts. For commands there's [a shorter way](commands.md#cooldown).

```java
// Sneak to jump forward, but only every 5 seconds
on(PlayerToggleSneakEvent.class, event -> {
	Player player = event.getPlayer();
	if (!event.isSneaking()) return;
	if (onCooldown("dash", player, seconds(5))) {
		String left = timeText(cooldownLeft("dash", player));
		actionBar(player, "<red>Wait " + left + ".");
		return;
	}
	player.setVelocity(player.getLocation().getDirection().multiply(1.5));
});
```

`cooldownLeft` is in ticks, and `timeText` turns that into something like "4 seconds". `resetCooldown("dash", player)` lets them go again right away. A restart doesn't change any of it.

## async

<!-- search: website http download url api file database slow lag thread sync -->

Slow code, like looking through a lot of files, would stop the whole server until it's done. `async` runs it next to the server. Players, blocks and most other things only work on the server's own thread, so go back with `sync` for those.

```java
import java.nio.file.Files;
import java.nio.file.Path;

public class WorldSize extends Script {
	@Override
	public void load() {
		playerCommand("worldsize", (player, args) -> {
			Path folder = player.getWorld().getWorldPath();
			async(() -> {
				long bytes = 0;
				try (Stream<Path> files = Files.walk(folder)) {
					for (Path file : files.toList()) bytes += Files.size(file);
				}
				long megabytes = bytes / 1_000_000;
				sync(() -> send(player, "<gray>This world has " + megabytes + " MB."));
			});
		});
	}
}
```

To get something from a website, there's [`fetch`](server.md#websites). It does all of this for you.
