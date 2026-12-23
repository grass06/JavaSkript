# time

Wait, repeat, count down, and do slow things next to the server.

## later

<!-- search: wait delay after schedule once ticks seconds minutes -->

Only the code inside waits. What comes after `later` runs right away, unlike after `wait` in Skript.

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
	String tip = tips.get(ThreadLocalRandom.current().nextInt(tips.size()));
	broadcast("<gold>Tip: <yellow>" + tip);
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
		player.getWorld().spawnParticle(Particle.FLAME, player.getLocation(), 1, 0, 0, 0, 0);
	} else {
		timer.cancel();
	}
}));
```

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
			player.getWorld().spawnParticle(Particle.NOTE, player.getEyeLocation(), 1);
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

It runs 6 times: 5 numbers, and then the start.

```java
command("start", (sender, args) -> {
	repeat(6, seconds(1), i -> {
		if (i < 5) broadcast("<yellow>" + (5 - i) + "...");
		else broadcast("<green><bold>Go!");
	});
}).permission("my.start");
```

## every day

<!-- search: daily clock hour date time of day schedule midnight -->

Checks the clock of the server's computer. The variable keeps it to once a day, also after a restart.

```java
every(seconds(20), () -> {
	LocalDateTime now = LocalDateTime.now();
	String today = now.toLocalDate().toString();
	if (now.getHour() >= 20 && !today.equals(vars.getString("happyhour.last"))) {
		vars.set("happyhour.last", today);
		broadcast("<gold>It's 8 o'clock. Happy hour!");
	}
});
```

## async

<!-- search: website http download url api file slow lag thread sync json -->

Slow code, like getting something from a website, would stop the whole server until it's done. `async` runs it next to the server. Players, blocks and most other things only work on the server's own thread, so go back with `sync` for those.

```java
import java.io.InputStream;
import java.net.URI;
import java.net.URL;

public class Wisdom extends Script {
	@Override
	public void load() {
		playerCommand("wisdom", (player, args) -> async(() -> {
			URL website = URI.create("https://api.github.com/zen").toURL();
			try (InputStream page = website.openStream()) {
				String text = new String(page.readAllBytes());
				sync(() -> send(player, "<gray>" + escape(text)));
			}
		}));
	}
}
```
