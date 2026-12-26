# script

The parts of a script, and what's already there for you.

## load and unload

<!-- search: stop disable clean up online already potion effect -->

`load()` runs when the script loads. `unload()` runs before it goes: on a reload, when it's disabled and when the server stops.

Events, commands, timers, menus, NPCs and everything else from script.java go away by themselves. What you changed in another way stays, so put it back in `unload()`, like the effect here. After a reload the players are already there, so nobody joins: go through `players()` for them.

```java
public class NightVision extends Script {
	@Override
	public void load() {
		players().forEach(this::giveEffect);
		on(PlayerJoinEvent.class, event -> giveEffect(event.getPlayer()));
	}

	@Override
	public void unload() {
		for (Player player : players()) player.removePotionEffect(PotionEffectType.NIGHT_VISION);
	}

	private void giveEffect(Player player) {
		player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION,
				PotionEffect.INFINITE_DURATION, 0, true, false));
	}
}
```

## fields and methods

<!-- search: options function global private static final map kill points -->

Fields and methods go next to `load()`. A `static final` field is like an option in Skript, and a method is like a function. For options that others can change there are [settings](#settings). Fields are empty again after a reload, so keep what has to stay in [`vars`](variables.md#set-and-get).

```java
public class Points extends Script {
	private static final int GOAL = 10;

	private final Map<UUID, Integer> points = new HashMap<>();

	@Override
	public void load() {
		on(PlayerDeathEvent.class, event -> {
			Player killer = event.getPlayer().getKiller();
			if (killer != null) addPoint(killer);
		});
	}

	private void addPoint(Player player) {
		int now = points.merge(player.getUniqueId(), 1, Integer::sum);
		send(player, "<green>+1 point <gray>(" + now + " of " + GOAL + ")");
		if (now == GOAL) {
			broadcast("<gold>" + player.getName() + " won!");
			points.clear();
		}
	}
}
```

## settings

<!-- search: options config yml yaml configurable file customize change without code message price -->

With `setting`, people can change something without touching the code. Say what it's called, what it is as long as nobody changes it, and what it's for:

```java
public class Rewards extends Script {
	private record Reward(Material item, int amount) {}

	private final long pause = ticks(setting("pause", "10m", "How long it takes until the next one, like 30s or 1h30m"));
	private final String message = setting("message", "<green>Thanks for playing! Here's a reward.");
	private final List<String> worlds = setting("worlds", List.of("world"), "Only players in these worlds get them");
	private final List<Reward> rewards = setting("rewards", List.of(
			new Reward(Material.BREAD, 8),
			new Reward(Material.DIAMOND, 1)), "Everyone gets one of these");

	@Override
	public void load() {
		every(pause, () -> {
			for (Player player : players()) {
				if (!worlds.contains(player.getWorld().getName())) continue;
				Reward reward = random(rewards);
				player.give(ItemStack.of(reward.item(), reward.amount()));
				send(player, message);
			}
		});
	}
}
```

script.java makes a file for them in `plugins/script.java/settings`, with the same name as the script. Save it, and the script loads again with what you wrote:

```yaml settings/Rewards.yml
# The settings of Rewards.java. When you save this file, the script loads again.

# How long it takes until the next one, like 30s or 1h30m
pause: 10m

message: <green>Thanks for playing! Here's a reward.

# Only players in these worlds get them
worlds:
- world

# Everyone gets one of these
rewards:
- item: BREAD
  amount: 8
- item: DIAMOND
  amount: 1
```

- A setting can be a number, text, `true` or `false`, an enum like `Material`, a `record`, a sound, a place, an item, or a list or map of those.
- Whole numbers stay whole. When `0.5` has to be possible too, write `1.0` in the script and not `1`.
- `ticks` turns a time like `30s`, `5m` or `1h30m` into ticks.
- In a list of records every part has to be there, unless it's `null` in one of those in the script.
- With a dot in its name, like `messages.won`, it goes in a part of its own.
- When you add a setting to a script later, it's added to the file too. The rest of the file stays the way it is.
- When something in the file is wrong, the script keeps running with the old settings, and the console says what it is: `'goal' in settings/Points.yml is "many", and that isn't a number.`

## own classes

<!-- search: record enum class struct object -->

A script can have its own classes. A `record` is a short way to keep things together that belong together. Other scripts can use the same names for theirs. When they need the same class, it goes in the [shared code](#shared-code). A record also fits in [a variable](variables.md#records).

```java
public class Arenas extends Script {
	private record Arena(String name, Material floor, int size) {}

	private final List<Arena> arenas = List.of(
			new Arena("Ice", Material.BLUE_ICE, 20),
			new Arena("Lava", Material.MAGMA_BLOCK, 12));

	@Override
	public void load() {
		command("arenas", (sender, args) -> {
			for (Arena arena : arenas) {
				send(sender, "<yellow>" + arena.name() + ": <gray>" + arena.size() + " blocks wide");
			}
		});
	}
}
```

## shared code

<!-- search: shared folder library function reuse together util helper other script -->

Code for more than one script goes in the folder `plugins/script.java/shared`. This class for coins is in `shared/Coins.java`:

```java shared/Coins.java
public class Coins {
	public static int of(Player player) {
		return vars.of(player).getInt("coins");
	}

	public static void give(Player player, int amount) {
		vars.of(player).add("coins", amount);
		send(player, "<gold>+" + amount + " coins");
	}

	public static boolean take(Player player, int price) {
		int missing = price - of(player);
		if (missing > 0) {
			send(player, "<red>You need " + missing + " more coins.");
			return false;
		}
		vars.of(player).add("coins", -price);
		return true;
	}
}
```

Now every script can use it, without an `import`. One script gives coins, and another one takes them:

```java
on(EntityDeathEvent.class, event -> {
	Player killer = event.getEntity().getKiller();
	if (killer != null) Coins.give(killer, 5);
});
```

```java
playerCommand("fly", (player, args) -> {
	if (Coins.take(player, 100)) player.setAllowFlight(true);
});
```

`send`, `vars` and the like work in shared code too. Events, commands, timers and menus belong to one script, so pass that one along. In a script it's called `this`.

```java shared/Countdown.java
public class Countdown {
	public static void start(Script script, int from, Runnable end) {
		script.repeat(from, seconds(1), i -> broadcast("<yellow>" + (from - i) + "..."));
		script.later(seconds(from), end::run);
	}
}
```

```java
command("race", (sender, args) -> {
	Countdown.start(this, 5, () -> broadcast("<green>Go!"));
});
```

- When you change shared code, the scripts that use it are loaded again too.
- When it has a mistake, scripts keep using the old version.
- A `static` field has the same value for all scripts. It starts over when the shared code changes.
- An error in it also says which script it was: `Error in shared/Coins.java line 7, called by Kills.java line 6`.

## imports

<!-- search: import package class name library -->

The classes from these packages are there without an `import` line:

- `org.bukkit`
- `org.bukkit.attribute`
- `org.bukkit.block`
- `org.bukkit.command`
- `org.bukkit.enchantments`
- `org.bukkit.entity`
- `org.bukkit.event`
- `org.bukkit.event.block`
- `org.bukkit.event.command`
- `org.bukkit.event.enchantment`
- `org.bukkit.event.entity`
- `org.bukkit.event.hanging`
- `org.bukkit.event.inventory`
- `org.bukkit.event.player`
- `org.bukkit.event.raid`
- `org.bukkit.event.server`
- `org.bukkit.event.vehicle`
- `org.bukkit.event.weather`
- `org.bukkit.event.world`
- `org.bukkit.inventory`
- `org.bukkit.inventory.meta`
- `org.bukkit.persistence`
- `org.bukkit.potion`
- `org.bukkit.scoreboard`
- `org.bukkit.util`
- `io.papermc.paper.event.player`
- `com.destroystokyo.paper.event.player`
- `net.kyori.adventure.text`
- `net.kyori.adventure.text.format`
- `net.kyori.adventure.title`
- `java.time`
- `java.util`
- `java.util.concurrent`
- `java.util.function`
- `java.util.stream`
- `dev.scriptjava`

And these single classes: `org.bukkit.block.data.BlockData`, `org.bukkit.event.player.PlayerRecipeBookClickEvent`, `org.bukkit.inventory.meta.Damageable`, `org.bukkit.util.Vector`, `net.kyori.adventure.bossbar.BossBar`, `java.awt.Font`, `java.awt.Graphics2D`, `java.awt.image.BufferedImage`, `java.util.Comparator` and `java.util.function.Consumer`.

What a script has by itself, like `send` and `vars`, also works in other classes, because of `import static dev.scriptjava.Script.*`.

Import everything else like in any Java file. When your script has or imports a class with one of the names above, yours counts. The same goes for [shared code](#shared-code). With a `package` line at the top, script.java imports nothing by itself.

```java
import org.bukkit.block.data.Openable;

public class IronTrapdoors extends Script {
	@Override
	public void load() {
		// Opens iron trapdoors by hand
		on(PlayerInteractEvent.class, event -> {
			if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
			if (event.getHand() != EquipmentSlot.HAND) return;
			Block block = event.getClickedBlock();
			if (block.getType() != Material.IRON_TRAPDOOR) return;

			Openable door = (Openable) block.getBlockData();
			door.setOpen(!door.isOpen());
			block.setBlockData(door);
			event.setCancelled(true);
		});
	}
}
```

## libraries

<!-- search: library jar maven central dependency download external package jda discord bot jsoup database own jar gradle -->

A library is code that someone made for others to use. Write the names of the ones that you want in `plugins/script.java/config.yml`, and use `/script reload all`. They're downloaded from [Maven Central](https://central.sonatype.com), with everything they need themselves.

```yaml config.yml
libraries:
  - net.objecthunter:exp4j:0.4.8
```

A name says who made it, what it's called and which version it is. This one is a calculator:

```java
import net.objecthunter.exp4j.ExpressionBuilder;

public class Calculator extends Script {
	@Override
	public void load() {
		// "/calc 2 * (3 + 4)"
		command("calc <sum...>", (sender, args) -> {
			try {
				double result = new ExpressionBuilder(args[0]).build().evaluate();
				send(sender, "<gold>" + args[0] + " = " + result);
			} catch (RuntimeException e) {
				send(sender, "<red>I can't calculate that.");
			}
		});
	}
}
```

A jar that you have yourself goes in the folder `plugins/script.java/libraries`. After `/script reload all`, scripts and [shared code](#shared-code) can use what's in it. On Windows, stop the server before you replace or delete one.

A few are there already, because the server uses them too, like Gson for JSON and the drivers for MySQL and SQLite.

## log

<!-- search: console print debug name -->

`log` writes to the console, with the script's name in front. It takes anything, so it's good for finding out what's going on. `name()` is the script's name, with its folder.

```java
log(name() + " sees " + players().size() + " players");
log(players());
```

If you only want to know something once, [`/script run`](start.md#try-code) shows it without a script.
