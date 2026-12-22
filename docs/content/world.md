# world

Blocks, mobs, weather, particles and areas.

## blocks

<!-- search: set block fill cube platform build loop place type -->

`getRelative` is the block next to another one, or a few blocks away.

```java
// Puts glass under you, 5 by 5 blocks
playerCommand("platform", (player, args) -> {
	Block middle = player.getLocation().getBlock().getRelative(BlockFace.DOWN);
	for (int x = -2; x <= 2; x++) {
		for (int z = -2; z <= 2; z++) {
			Block block = middle.getRelative(x, 0, z);
			if (block.isEmpty()) block.setType(Material.GLASS);
		}
	}
});

// The block at an exact place
command("whatsthere", (sender, args) -> {
	Block block = world("world").getBlockAt(0, 64, 0);
	send(sender, "<gray>There's " + block.getType() + " at 0 64 0.");
});
```

## mobs

<!-- search: spawn entity zombie boss name health armor equipment attribute summon -->

What you change in the last part is there from the moment it spawns.

```java
playerCommand("boss", (player, args) -> {
	player.getWorld().spawn(player.getLocation(), Zombie.class, zombie -> {
		zombie.customName(text("<dark_red>The Boss"));
		zombie.setCustomNameVisible(true);
		zombie.getAttribute(Attribute.MAX_HEALTH).setBaseValue(100);
		zombie.setHealth(100);
		zombie.getEquipment().setHelmet(ItemStack.of(Material.DIAMOND_HELMET));
	});
}).permission("my.boss");
```

## holograms

<!-- search: hologram floating text textdisplay display billboard -->

A `TextDisplay` is text that floats in the air. It stays there after a restart, until you remove it.

```java
playerCommand("hologram", (player, args) -> {
	if (args.length == 0) {
		send(player, "<red>Use /hologram <text>.");
		return;
	}
	player.getWorld().spawn(player.getEyeLocation(), TextDisplay.class, hologram -> {
		hologram.text(text(String.join(" ", args)));
		hologram.setBillboard(Display.Billboard.CENTER); // It turns to whoever looks at it
	});
}).permission("my.hologram");

// Removes the ones that are less than 3 blocks away
playerCommand("removehologram", (player, args) -> {
	Location place = player.getLocation();
	for (TextDisplay hologram : place.getNearbyEntitiesByType(TextDisplay.class, 3)) {
		hologram.remove();
	}
}).permission("my.hologram");
```

## time and weather

<!-- search: day night rain storm sun clear settime -->

A day has 24000 ticks. 1000 is morning, 6000 is noon and 13000 is the start of the night.

```java
playerCommand("day", (player, args) -> {
	player.getWorld().setTime(1000);
}).permission("my.time");

playerCommand("night", (player, args) -> {
	player.getWorld().setTime(13000);
}).permission("my.time");

playerCommand("sun", (player, args) -> {
	player.getWorld().setStorm(false);
	player.getWorld().setThundering(false);
}).permission("my.time");
```

## effects

<!-- search: particle effect lightning firework explosion fire boom hearts -->

```java
playerCommand("effects", (player, args) -> {
	World world = player.getWorld();
	Location place = player.getLocation();

	// How many, and how far they spread in every direction
	world.spawnParticle(Particle.HEART, player.getEyeLocation(), 20, 1, 0.5, 1);

	// Only the flash and the sound, it doesn't hurt anyone
	world.strikeLightningEffect(place);

	// This one hurts. How big it is, and if it makes fire and breaks blocks.
	later(seconds(2), () -> world.createExplosion(place, 3, false, false));
});
```

## nearby

<!-- search: near close distance radius entities around magnet items -->

```java
// Pulls items to you that are less than 10 blocks away
playerCommand("magnet", (player, args) -> {
	for (Item item : player.getLocation().getNearbyEntitiesByType(Item.class, 10)) {
		item.teleport(player);
	}
});

playerCommand("near", (player, args) -> {
	for (Player other : player.getLocation().getNearbyPlayers(100)) {
		if (other == player) continue;
		long blocks = Math.round(other.getLocation().distance(player.getLocation()));
		send(player, "<yellow>" + other.getName() + " <gray>is " + blocks + " blocks away");
	}
});
```

## areas

<!-- search: region zone enter leave worldguard box protect corner -->

A `BoundingBox` is everything between two corners. This one says when someone walks in or out.

```java
public class Arena extends Script {
	private final BoundingBox area = new BoundingBox(0, 60, 0, 30, 100, 30);

	@Override
	public void load() {
		on(PlayerMoveEvent.class, event -> {
			if (!event.hasChangedBlock()) return;
			boolean before = isInside(event.getFrom());
			boolean now = isInside(event.getTo());
			if (now && !before) send(event.getPlayer(), "<red>You're in the arena. Watch out!");
			if (before && !now) send(event.getPlayer(), "<green>You're safe again.");
		});

		// Nobody can build in there
		on(BlockPlaceEvent.class, event -> {
			if (isInside(event.getBlock().getLocation())) event.setCancelled(true);
		});
	}

	private boolean isInside(Location place) {
		return place.getWorld().getName().equals("world") && area.contains(place.toVector());
	}
}
```
