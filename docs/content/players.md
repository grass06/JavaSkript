# players

Heal, teleport and change players.

## everyone

<!-- search: loop all online players list filter staff count -->

`players()` is a list of everyone who's online. Go through it with `for`, or pick some of them with a filter.

```java
command("healall", (sender, args) -> {
	for (Player player : players()) player.heal(20);
	broadcast("<green>Everyone was healed.");
}).permission("my.healall");

command("staff", (sender, args) -> {
	List<String> staff = players().stream()
			.filter(player -> player.hasPermission("my.staff"))
			.map(Player::getName)
			.toList();
	send(sender, "<gray>Staff online: <white>" + String.join(", ", staff));
});
```

## change

<!-- search: health food hunger gamemode level xp fly speed fire reset walk -->

A few of the many things you can set on a player.

```java
playerCommand("reset", (player, args) -> {
	player.setGameMode(GameMode.SURVIVAL);
	player.heal(20);
	player.setFoodLevel(20);
	player.setLevel(0);
	player.setExp(0);
	player.setFireTicks(0);
	player.setAllowFlight(false);
	player.setWalkSpeed(0.2f); // The normal speed
	player.clearActivePotionEffects();
	player.getInventory().clear();
}).permission("my.reset");
```

## skins

<!-- search: skin disguise look like someone else outfit uniform costume team nick hide identity -->

`skin` gives a player the skin of any Minecraft account, and everyone sees it. `resetSkin` gives them their own one back. That also happens when they join again, or when the script reloads.

```java
playerCommand("skin", "<name>", (player, args) -> skin(player, args.text("name"))).cooldown(seconds(30));
playerCommand("ownskin", (player, args) -> resetSkin(player));
```

Together with a [name tag](messages.md#name-tag), someone can look like a monster for a while:

```java
// Whoever is killed by a zombie becomes one
on(PlayerRespawnEvent.class, event -> {
	Player player = event.getPlayer();
	EntityDamageEvent last = player.getLastDamageCause();
	if (!(last instanceof EntityDamageByEntityEvent attack) || !(attack.getDamager() instanceof Zombie)) return;
	skin(player, "MHF_Zombie");
	nameTag(player, "<dark_green>Zombie <name>");
	later(minutes(2), () -> {
		resetSkin(player);
		resetNameTag(player);
	});
});
```

## teleport

<!-- search: tp location spawn nether world coordinates teleportasync up -->

A `Location` is a place in a world. `add` moves it.

```java
playerCommand("up", (player, args) -> {
	player.teleport(player.getLocation().add(0, 10, 0));
});

playerCommand("corner", (player, args) -> {
	// World, x, y and z, then where they look: 0 is south, 90 is west
	player.teleport(new Location(world("world"), 0.5, 100, 0.5, 90, 0));
});
```

For places far away, `teleportAsync` is better. It loads the place first, so the server doesn't have to wait for that.

```java
playerCommand("nether", (player, args) -> {
	player.teleportAsync(world("world_nether").getSpawnLocation());
});
```

## standing still

<!-- search: stand still delay move countdown teleport wait warmup moved cancel seconds combat -->

Players shouldn't get away from a fight with a teleport. `standStill` makes them wait first. It counts down above their items, and when they walk away or get hurt, the code doesn't run.

```java
playerCommand("setbase", (player, args) -> {
	vars.of(player).set("base", player.getLocation());
	send(player, "<green>This is your base now.");
});

playerCommand("base", (player, args) -> {
	Location base = vars.of(player).getLocation("base");
	if (base == null) send(player, "<red>Use /setbase first.");
	else standStill(player, seconds(3), user -> user.teleportAsync(base));
});
```

In [steps](time.md#steps) it says whether they did.

```java
playerCommand("rest", (player, args) -> steps(player, () -> {
	if (standStill(player, seconds(5))) player.heal(20);
	else send(player, "<red>That didn't work. Try it somewhere safe.");
}));
```

One step to the side is fine, more than that isn't. What players read there is in [`texts.yml`](start.md#your-own-language).

## permissions

<!-- search: permission rank group perk luckperms operator op allow deny give take haspermission addattachment -->

`hasPermission` tells whether a player may do something, and operators may do everything. For a command there's [an option](commands.md#options).

`permissions` gives them to a player. It works for the ones of your scripts, of other plugins and of the server, where they look like `minecraft.command.kick`. A `-` in front takes one away.

```java
public class Perks extends Script {
	@Override
	public void load() {
		players().forEach(this::givePerks);
		on(PlayerJoinEvent.class, event -> givePerks(event.getPlayer()));
		on(PlayerLevelChangeEvent.class, event -> givePerks(event.getPlayer()));

		playerCommand("glow", (player, args) -> {
			player.setGlowing(!player.isGlowing());
		}).permission("perks.glow");
	}

	private void givePerks(Player player) {
		if (player.getLevel() >= 30) permissions(player, "perks.glow", "minecraft.command.weather");
		else if (player.getLevel() >= 10) permissions(player, "perks.glow");
		else permissions(player);
	}
}
```

When you use it again, they only have the new ones. They stay until the player leaves or the script unloads.

[`scripts/Ranks.java`](scripts.md#ranksjava) has ranks with permissions.

## money

<!-- search: economy balance vault essentials essentialsx coins currency cash bank account pay buy sell price cost afford wallet -->

`money(player)` is what a player has, also when they're offline. In a message it looks like $1,250, and `money(50)` is how an amount looks.

```java
playerCommand("diamond", (player, args) -> {
	if (!money(player).take(50)) {
		send(player, "<red>That costs " + money(50) + ", and you have " + money(player) + ".");
		return;
	}
	player.give(ItemStack.of(Material.DIAMOND));
	send(player, "<green>Here you go! You have " + money(player) + " left.");
});

on(EntityDeathEvent.class, event -> {
	Player killer = event.getEntity().getKiller();
	if (killer != null) money(killer).add(5);
});
```

| You write | What it does |
|---|---|
| `money(player).get()` | How much it is, like 1250.5 |
| `money(player).has(50)` | Whether it's 50 or more |
| `money(player).add(50)` | Gives them 50 |
| `money(player).take(50)` | Takes 50 away. When they don't have that much, it's `false`, and they keep what they have. |
| `money(player).pay(other, 50)` | Takes 50 away and gives it to someone else. It's also `false` when they don't have that much. |
| `money(player).set(50)` | Makes it exactly 50 |

When your server has a plugin for money, like EssentialsX, and [Vault](https://modrinth.com/plugin/vaultunlocked), this is the money of that plugin. The log says so when the server starts.

Otherwise script.java has its own. It's in the variable `money` of each player, so `vars.top("money", 10)` gives the richest ones. How it looks is in `config.yml`:

```yaml config.yml
money: "<amount> coins"
```

An amount can't be below 0. Otherwise someone could write `/pay Alex -100` to get money from Alex. In commands, `<amount>` only takes 1 or higher, and `<price:0.01..>` also takes cents.

[`scripts/Money.java`](scripts.md#moneyjava) has `/pay` and the like, and [`scripts/Shop.java`](scripts.md#shopjava) is a shop.

## effects

<!-- search: potion effect speed jump night vision invisibility strength level duration -->

`effect` gives a player or a mob a potion effect. The number at the end is the level, so 2 is Speed II. Without the time it stays.

```java
playerCommand("boost", (player, args) -> {
	effect(player, PotionEffectType.SPEED, seconds(30), 2);
	effect(player, PotionEffectType.JUMP_BOOST, seconds(30));
	send(player, "<green>30 seconds. Go!");
});

playerCommand("nightvision", (player, args) -> {
	PotionEffectType type = PotionEffectType.NIGHT_VISION;
	if (player.hasPotionEffect(type)) player.removePotionEffect(type);
	else effect(player, type);
});
```

With `new PotionEffect(...)` from Bukkit you can also hide the particles, like in the example at [load and unload](script.md#load-and-unload).

## kick and ban

<!-- search: kick ban tempban staff reason days maintenance -->

After `kick` they can come right back. `ban` keeps them out for as long as you say.

```java
command("staffonly", (sender, args) -> {
	for (Player player : players()) {
		if (player.hasPermission("my.staff")) continue;
		player.kick(text("<red>Only staff can play right now."));
	}
}).permission("my.staffonly");

// "/tempban Steve 7" bans Steve for a week
command("tempban", "<player> <days:1..365>", (sender, args) -> {
	Player player = args.player("player");
	Duration time = Duration.ofDays(args.number("days"));
	// The reason, how long, who did it, and if they have to leave right away
	player.ban("No griefing", time, sender.getName(), true);
	broadcast("<red>" + player.getName() + " is banned for " + args.number("days") + " days.");
}).permission("my.tempban");
```
