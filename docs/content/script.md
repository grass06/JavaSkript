# script

The parts of a script, and what's already there for you.

## load and unload

<!-- search: stop disable clean up online already bossbar -->

`load()` runs when the script loads. `unload()` runs before it goes: on a reload, when it's disabled and when the server stops.

Events, commands and timers go away by themselves. Clean up the rest in `unload()`, like this boss bar. After a reload the players are already there, so nobody joins: go through `players()` for them.

```java
public class Notice extends Script {
	private final BossBar bar = BossBar.bossBar(text("<gold>Double coins today!"), 1,
			BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);

	@Override
	public void load() {
		for (Player player : players()) player.showBossBar(bar);
		on(PlayerJoinEvent.class, event -> event.getPlayer().showBossBar(bar));
	}

	@Override
	public void unload() {
		for (Player player : players()) player.hideBossBar(bar);
	}
}
```

## fields and methods

<!-- search: options config settings function global private static final map kill points -->

Fields and methods go next to `load()`. A `static final` field is like an option in Skript, and a method is like a function. Fields are empty again after a reload, so keep what has to stay in [`vars`](variables.md#set-and-get).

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

## own classes

<!-- search: record enum class struct object -->

A script can have its own classes. A `record` is a short way to keep things together that belong together. Other scripts can use the same names for theirs. When they need the same class, it goes in the [shared code](#shared-code).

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
		return vars.getInt("coins." + player.getUniqueId());
	}

	public static void give(Player player, int amount) {
		vars.add("coins." + player.getUniqueId(), amount);
		send(player, "<gold>+" + amount + " coins");
	}

	public static boolean take(Player player, int price) {
		int missing = price - of(player);
		if (missing > 0) {
			send(player, "<red>You need " + missing + " more coins.");
			return false;
		}
		vars.add("coins." + player.getUniqueId(), -price);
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

And these single classes: `org.bukkit.block.data.BlockData`, `org.bukkit.event.player.PlayerRecipeBookClickEvent`, `org.bukkit.inventory.meta.Damageable`, `org.bukkit.util.Vector`, `net.kyori.adventure.bossbar.BossBar`, `java.util.Comparator` and `java.util.function.Consumer`.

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

## log

<!-- search: console print debug name -->

`log` writes to the console, with the script's name in front. It takes anything, so it's good for finding out what's going on. `name()` is the script's name, with its folder.

```java
log(name() + " sees " + players().size() + " players");
log(players());
```

If you only want to know something once, [`/script run`](start.md#try-code) shows it without a script.
