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

Times are in ticks, and there are 20 in a second. These make them for you: `ticks(5)`, `seconds(1.5)` and `minutes(10)`.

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

## stop

<!-- search: cancel task iscancelled end timer toggle -->

From the inside, a timer gets itself, so it can stop itself. From the outside, keep what `later` or `every` gives you.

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

A method that calls itself one second later, with one less.

```java
public class Countdown extends Script {
	@Override
	public void load() {
		command("start", (sender, args) -> countdown(5)).permission("my.start");
	}

	private void countdown(int left) {
		if (left == 0) {
			broadcast("<green><bold>Go!");
			return;
		}
		broadcast("<yellow>" + left + "...");
		later(seconds(1), () -> countdown(left - 1));
	}
}
```

## cooldown

<!-- search: wait again spam limit feed last used -->

Keep when someone last used it, and check how long ago that was. For a cooldown that has to stay after a restart, see [`scripts/Kit.java`](scripts.md#kitjava).

```java
public class Feed extends Script {
	private static final int COOLDOWN = 30;

	private final Map<UUID, Instant> lastUse = new HashMap<>();

	@Override
	public void load() {
		playerCommand("feed", (player, args) -> {
			Instant last = lastUse.getOrDefault(player.getUniqueId(), Instant.EPOCH);
			long left = COOLDOWN - Duration.between(last, Instant.now()).toSeconds();
			if (left > 0) {
				send(player, "<red>Wait " + left + " more seconds.");
				return;
			}
			lastUse.put(player.getUniqueId(), Instant.now());
			player.setFoodLevel(20);
			send(player, "<green>That was good.");
		});
	}
}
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
