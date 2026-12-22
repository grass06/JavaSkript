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

## effects

<!-- search: potion effect speed jump night vision invisibility strength -->

The level counts from 0, so 1 is Speed II. The time is a whole number of ticks.

```java
playerCommand("boost", (player, args) -> {
	player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 30, 1));
	player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 20 * 30, 1));
	send(player, "<green>30 seconds. Go!");
});

playerCommand("nightvision", (player, args) -> {
	PotionEffectType type = PotionEffectType.NIGHT_VISION;
	if (player.hasPotionEffect(type)) {
		player.removePotionEffect(type);
	} else {
		int forever = PotionEffect.INFINITE_DURATION;
		player.addPotionEffect(new PotionEffect(type, forever, 0));
	}
});
```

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
command("tempban", (sender, args) -> {
	if (args.length < 2 || !args[1].matches("\\d{1,3}")) {
		send(sender, "<red>Use /tempban <player> <days>.");
		return;
	}
	Player player = player(args[0]);
	if (player == null) {
		send(sender, "<red>" + escape(args[0]) + " isn't online.");
		return;
	}
	Duration time = Duration.ofDays(Integer.parseInt(args[1]));
	// The reason, how long, who did it, and if they have to leave right away
	player.ban("No griefing", time, sender.getName(), true);
	broadcast("<red>" + player.getName() + " is banned for " + args[1] + " days.");
}).permission("my.tempban");
```
