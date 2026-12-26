# world

Blocks, areas, worlds, mobs, NPCs, holograms, weather and particles.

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

## areas

<!-- search: region zone enter leave worldguard box corner cuboid inside spawn safe pvp border edge outline show particles -->

`area` is a box between two corners. It can run code when a player goes in or out.

```java
// x, y and z of one corner, and of the one across from it
area(world("world"), 0, 60, 0, 30, 100, 30)
		.onEnter(player -> title(player, "<red>Arena", "<gray>Watch out!"))
		.onLeave(player -> send(player, "<green>You're safe again."));
```

The blocks at the corners are in it too. The corners can also be two `Location`s. `area(place, 50)` is everything up to 50 blocks from a place, in every direction. A player is in there when their feet are. If the height doesn't matter, use `fullHeight()`, and it goes from the bottom of the world to the top.

`contains` tells whether something is in there: a player, a mob, a block or a place.

```java
Area spawn = area(world("world"), -50, 0, -50, 50, 0, 50).fullHeight();

// Nobody can throw things away at the spawn
on(PlayerDropItemEvent.class, event -> {
	if (spawn.contains(event.getPlayer())) event.setCancelled(true);
});

// Shows you its edges for 10 seconds
playerCommand("border", (player, args) -> spawn.outline(player, seconds(10)));
```

With [`/script copy area`](start.md#copy-from-the-game) you click on the two corners in the game, and get the line for it.

## protect an area

<!-- search: worldguard region build break place grief claim spawn protection flag explosion pvp safe zone hurt damage hunger monsters mobs entry deny vip only permission go in -->

With `protect`, only players who have a permission can build or break something there. Operators have every permission. Explosions, fire, mobs, and water from outside don't change anything either. Doors, buttons and chests still work.

`peaceful` is for the players: in there they don't get hurt or hungry, and they can't hurt other players. Monsters leave them alone and don't appear there.

```java
area(world("world").getSpawnLocation(), 50).fullHeight()
		.protect("my.build")
		.peaceful();
```

`onlyFor` is like a door. Players without the permission are sent back when they go in, and see the text above their hotbar.

```java
area(world("world"), 100, 60, 100, 120, 80, 120)
		.onlyFor("my.vip", "<gold>This room is for VIPs.");
```

## blocks in an area

<!-- search: fill set cube cuboid arena reset restore save schematic structure regenerate random spot minigame count center paste copy build house island skyblock -->

`fill` changes all blocks in an area, and `blocks()` is a list of them.

```java
Area pool = area(world("world"), 0, 60, 0, 10, 63, 10);

command("pool fill", (sender, args) -> pool.fill(Material.WATER)).permission("my.pool");
command("pool empty", (sender, args) -> pool.fill(Material.AIR)).permission("my.pool");
command("pool", (sender, args) -> {
	int water = 0;
	for (Block block : pool.blocks()) {
		if (block.getType() == Material.WATER) water++;
	}
	send(sender, "<aqua>" + water + " blocks of water, " + pool.players().size() + " people");
});
```

`save` remembers all blocks in an area as a file, with what's in the chests. `restore` puts them back. That's how an arena can be new for every game:

```java
public class Battle extends Script {
	private final Area arena = area(world("world"), 0, 60, 0, 30, 90, 30);

	@Override
	public void load() {
		// Use this once, when the arena looks right
		command("battle save", (sender, args) -> arena.save("battle")).permission("my.battle");

		command("battle start", (sender, args) -> {
			arena.restore("battle");
			// What still lies around
			for (Entity entity : arena.entities()) {
				if (entity instanceof Item) entity.remove();
			}
			for (Player player : players()) {
				Location spot = arena.randomSpot();
				if (spot != null) player.teleport(spot);
			}
			world("world").strikeLightningEffect(arena.center());
		}).permission("my.battle");
	}
}
```

`randomSpot` is a place where someone can stand: on a block, with room for the head. For everything else that a game needs, like joining, a countdown and a winner, there's [`game`](games.md#rounds).

`paste` puts saved blocks somewhere else. The place is their lowest corner, in the north west. It gives you the area where they are now. With that, everyone can have an island of their own:

```java
public class Islands extends Script {
	private final World world = world("world");

	@Override
	public void load() {
		// Build one in the air, and use this once
		command("saveisland", (sender, args) -> area(world, 0, 100, 0, 20, 120, 20).save("island")).permission("my.island");

		playerCommand("island", (player, args) -> {
			PlayerVariables own = vars.of(player);
			if (!own.has("island")) {
				// The next one is always 200 blocks further
				long number = vars.add("islands", 1);
				Area island = paste("island", new Location(world, number * 200, 100, 0));
				own.set("island", island.randomSpot());
			}
			player.teleport(own.getLocation("island"));
		});
	}
}
```

## worlds

<!-- search: multiverse world void empty flat create make generate lobby skyblock nether end dimension map download load resource mining reset gamerule -->

`emptyWorld` gives you a world with nothing in it, but a few stones at `0 64 0` to stand on. Use it in `load()`. The first time, the world is made. After that it's loaded, with everything that's built there.

```java
World lobby = emptyWorld("lobby");
// It's always noon there, and nobody can fight
lobby.setTime(6000);
lobby.setGameRule(GameRules.ADVANCE_TIME, false);
lobby.setGameRule(GameRules.PVP, false);

playerCommand("lobby", (player, args) -> player.teleport(lobby.getSpawnLocation()));

// Who falls off is back at the start
on(EntityDamageEvent.class, event -> {
	Entity entity = event.getEntity();
	if (event.getCause() != EntityDamageEvent.DamageCause.VOID || !entity.getWorld().equals(lobby)) return;
	event.setCancelled(true);
	entity.teleport(lobby.getSpawnLocation());
});
```

There are a few kinds:

| Method | What's in the world |
| --- | --- |
| `emptyWorld("lobby")` | Nothing. No mobs come by themselves, and it never rains |
| `emptyWorld("islands", Biome.JUNGLE)` | Nothing, but with the mobs, the weather and the colors of a jungle |
| `flatWorld("plots")` | Grass, and it's flat everywhere |
| `normalWorld("mining")` | Its own mountains, caves and villages |
| `normalWorld("hell", World.Environment.NETHER)` | Another nether, or another end with `World.Environment.THE_END` |
| `terrain().height(80).world("moon")` | [Ground of your own](#your-own-terrain) |
| `emptyWorld("space", customBiome("space").sky("#000000").stars())` | Nothing, with [a sky of your own](#your-own-biome) |

Did you download a map? Put its folder next to the folder `world`, and use its name: `emptyWorld("castle")`. The server moves the files to its other worlds.

`deleteWorld` deletes a world with all its files. Players who are in there go to the spawn of the main world, and so do the ones who left the game in there, when they come back. This world is new every night:

```java
normalWorld("mining");

playerCommand("mining", (player, args) -> {
	Location spawn = world("mining").getSpawnLocation();
	player.teleport(spawn.toHighestLocation().add(0.5, 1, 0.5));
});

everyDay("04:00", () -> {
	broadcast("<yellow>The mining world is new!");
	deleteWorld("mining");
	normalWorld("mining");
});
```

A normal world takes a second or two to make, and the server waits for it. An empty one is there right away.

When you delete a script, its worlds stay. They just aren't loaded any more after a restart.

## copy a world

<!-- search: copy clone template arena minigame instance duel game reset round multiple dungeon -->

`copyWorld` copies a world with everything in it. With that, every game can have its own arena, and it doesn't matter what breaks there. When there's a world with the new name already, the copy takes its place.

```java
public class Duel extends Script {
	private final World arena = emptyWorld("arena");

	@Override
	public void load() {
		// Go there to build it
		playerCommand("arena", (player, args) -> player.teleport(arena.getSpawnLocation())).permission("my.arena");

		playerCommand("duel", "<player>", (player, args) -> {
			Player other = args.player("player");
			send(player, "<gray>You asked " + other.getName() + " for a duel.");
			confirm(other, player.getName() + " wants to fight you", yes -> fight(player, other));
		});
	}

	private void fight(Player first, Player second) {
		String name = "duel-" + first.getName();
		World copy = copyWorld("arena", name);
		first.teleport(new Location(copy, 2.5, 65, 0.5, 90, 0));
		second.teleport(new Location(copy, -1.5, 65, 0.5, -90, 0));

		steps(() -> {
			pauseUntil(() -> isOut(first, copy) || isOut(second, copy));
			Player winner = isOut(first, copy) ? second : first;
			broadcast("<gold>" + winner.getName() + " won the duel!");
			pause(seconds(3));
			// Everyone who's still in there goes to the spawn
			deleteWorld(name);
		});
	}

	private boolean isOut(Player player, World copy) {
		return player.isDead() || !player.isOnline() || !player.getWorld().equals(copy);
	}
}
```

Worlds can't come and go in the middle of some events, for example when a player dies. Do it right after the event then:

```java
on(PlayerDeathEvent.class, event -> {
	Player player = event.getPlayer();
	World world = player.getWorld();
	if (world.getName().equals("dungeon-" + player.getName())) later(1, () -> deleteWorld(world.getName()));
});
```

## your own terrain

<!-- search: terrain generator custom world generation noise perlin simplex moon planet space mountains hills islands floating biome height ground sea lava caves gravity landscape -->

With `terrain()` you decide what the ground of a world looks like. The most important part is how high it is at every place. This is a moon with soft hills:

```java
World moon = terrain()
		.height((x, z) -> 64 + 10 * noise(x, z, 100))
		.ground(Material.LIGHT_GRAY_CONCRETE_POWDER, Material.ANDESITE, Material.STONE)
		.biome(Biome.DESERT)
		.world("moon", World.Environment.THE_END);

playerCommand("moon", (player, args) -> player.teleport(moon.getSpawnLocation()));

// Everyone can jump high there. 0.08 is what's normal
area(moon)
		.onEnter(player -> player.getAttribute(Attribute.GRAVITY).setBaseValue(0.014))
		.onLeave(player -> player.getAttribute(Attribute.GRAVITY).setBaseValue(0.08));
```

`noise(x, z, 100)` goes up and down softly between -1 and 1, and each hill is about 100 blocks wide. So the ground is between 54 and 74 here. With `World.Environment.THE_END` it has the dark sky of the end. Leave that out for a normal sky.

| Method | What it does |
| --- | --- |
| `height((x, z) -> 64 + 10 * noise(x, z, 100))` | The y of the highest block at each place. When you don't say it, that's 64 |
| `ground(Material.SAND, Material.SANDSTONE, Material.STONE)` | What it's made of, from the top to the bottom. There's 1 block of the first one and 3 of the next ones, and the last one is all the rest |
| `top((x, y, z) -> y > 130 ? Material.SNOW_BLOCK : null)` | Another block on top at some places. With `null` it's the usual one |
| `cliffs(Material.STONE)` | The block for places that are very steep |
| `sea(62)`, `sea(40, Material.LAVA)` | Everything that's lower is under water, or under lava |
| `biome(Biome.FOREST)` | Decides about the colors, the weather and the mobs. You can also make [your own](#your-own-biome) |
| `nature()` | Adds what the biome has in a normal world: trees, flowers, ores, animals |
| `caves()` | Makes tunnels |
| `structures()` | Adds the villages, temples and other buildings that the biome has |

Only new places get what you say. When you change the script, places where someone has been already stay the same. So while you try things out, put `deleteWorld("moon");` in front, and take it away again when you're happy with it.

The code in `height`, `top` and the others runs for thousands of blocks, and next to everything else on the server. Let it only calculate things, and don't use players or other worlds in it.

## mountains next to a sea

<!-- search: terrain several biomes parts mix blend continents ocean beach plains rivers ridges peaks islands floating sky skylands shape 3d -->

Give `terrain` a few of them, and the world has all of them. The ones that are next to each other in the list are next to each other in the world, and the ground goes from one to the other softly.

```java
Terrain ocean = terrain()
		.height((x, z) -> 48 + 8 * noise(x, z, 60))
		.ground(Material.GRAVEL, Material.STONE)
		.biome(Biome.OCEAN);
Terrain beach = terrain()
		.height((x, z) -> 63 + noise(x, z, 30))
		.ground(Material.SAND, Material.SANDSTONE, Material.STONE)
		.biome(Biome.BEACH)
		.size(40);
Terrain forest = terrain()
		.height((x, z) -> 70 + 6 * noise(x, z, 120))
		.biome(Biome.FOREST);
Terrain mountains = terrain()
		.height((x, z) -> 110 + 60 * (1 - 2 * Math.abs(noise(x, z, 200))))
		.top((x, y, z) -> y > 130 ? Material.SNOW_BLOCK : null)
		.cliffs(Material.STONE)
		.biome(Biome.WINDSWEPT_HILLS);

terrain(ocean, beach, forest, mountains).sea(62).nature().caves().structures().world("earth");
```

What you say about the whole, like `sea(62)`, counts for all parts. `size` is about how wide a part is, and when you don't say it, that's 300 blocks.

`Math.abs(noise(...))` makes sharp edges, like the ones of mountains. For hills at other places, move the numbers: `noise(x + 5000, z, 100)`.

For ground that floats, say with `shape` where there are blocks and where there's air. These are islands in the sky, around y 100:

```java
terrain()
		.shape((x, y, z) -> noise(x, y * 2, z, 90) - Math.abs(y - 100) / 40.0 > 0.15)
		.biome(Biome.CHERRY_GROVE)
		.nature()
		.world("islands");
```

With a `height` too, `shape` cuts holes into the ground.

## things in your terrain

<!-- search: terrain scatter ore structure ruin tree chest loot building house decorate populate custom structures dungeon schematic crater rock -->

`scatter` puts things on the ground here and there. The number is how many there are in a chunk, which is 16 by 16 blocks. 0.1 is one in ten chunks.

```java
terrain()
		.ore(Material.EMERALD_ORE, 4, 6)
		.scatter(5, Material.SUNFLOWER)
		.scatter(0.5, TreeType.CHERRY)
		.scatter(0.02, "ruin")
		.scatter(0.1, spot -> {
			// A small tower with a chest next to it
			for (int y = 0; y < 5; y++) spot.set(0, y, 0, Material.STONE_BRICKS);
			spot.set(0, 5, 0, Material.LANTERN);
			spot.chest(1, 0, 0, item("diamond 3"), item("bread 5"));
		})
		.world("adventure");
```

`"ruin"` are the blocks that you saved with [`area.save("ruin")`](#blocks-in-an-area), up to 48 blocks wide. Every one of them is turned around randomly, and the lowest layer goes into the ground, so save it with its floor.

`ore(Material.EMERALD_ORE, 4, 6)` puts 6 blocks of ore at 4 places of each chunk, into the lowest layer of the ground.

In the code, all numbers count from the spot: `0 0 0` is the block on the ground, `0 -1 0` is the ground, and `1 0 0` is one to the east. It can be up to 16 blocks away.

```java
terrain()
		.ground(Material.SNOW_BLOCK, Material.PACKED_ICE)
		.biome(Biome.ICE_SPIKES)
		.scatter(1, spot -> {
			// Spikes of ice, and each one has another height
			for (int y = random(5, 20); y >= 0; y--) spot.set(0, y, 0, Material.PACKED_ICE);
		})
		.scatter(0.2, spot -> {
			// Trees need earth, and they don't grow on spikes
			if (spot.get(0, -1, 0) != Material.SNOW_BLOCK) return;
			spot.set(0, -1, 0, Material.DIRT);
			spot.tree(TreeType.REDWOOD);
		})
		.scatter(0.1, spot -> spot.spawn(PolarBear.class))
		.scatter(0.05, spot -> {
			// Skeletons come out of this one
			spot.set(0, 0, 0, Material.SPAWNER);
			CreatureSpawner spawner = (CreatureSpawner) spot.region().getBlockState(spot.x(), spot.y(), spot.z());
			spawner.setSpawnedType(EntityType.STRAY);
			spot.region().setBlockState(spot.x(), spot.y(), spot.z(), spawner);
		})
		.world("ice");
```

`spot.region()` has everything that Paper can do with a new part of a world. There the numbers are the ones in the world, so `spot.x()`, `spot.y()` and `spot.z()` tell you where the spot is.

## your own biome

<!-- search: custom biome sky color fog water grass foliage stars space moon planet dimension weather snow rain dark light particles ambient sound music mob spawning datapack fillbiome -->

`customBiome` makes a biome with its own sky, fog, water, weather, sounds and mobs. What you don't say is like in the plains. This is the sky of a moon:

```java
public class Moonlight extends Script {
	// Make all biomes first, so that one restart is enough for them
	private final ScriptBiome moon = customBiome("moonlight")
			.sky("#000000")
			.fog("#0a0a14")
			.stars()
			.noClouds()
			.dry()
			.noMobs();

	@Override
	public void load() {
		World world = terrain()
				.height((x, z) -> 64 + 10 * noise(x, z, 100))
				.ground(Material.END_STONE)
				.biome(moon)
				.world("moonlight");

		playerCommand("moonlight", (player, args) -> player.teleport(world.getSpawnLocation()));
	}
}
```

Minecraft only reads biomes when the server starts. So the first time, the script says that the server needs a restart, and after that it works. When you change how a biome looks, you see it after a restart too.

An area can have another biome than the rest of the world. The blocks stay the same. `fullHeight()` lets it go from the bottom to the sky:

```java
ScriptBiome cursed = customBiome("cursed")
		.like(Biome.DARK_FOREST)
		.fog("#2a332a", 48)
		.water("#40104a")
		.grass("#4a5a3a")
		.leaves("#3a4a2a")
		.particles(Particle.MYCELIUM, 2)
		.sound(Sound.AMBIENT_SOUL_SAND_VALLEY_LOOP)
		.mobs(EntityType.WITCH, EntityType.HUSK, EntityType.WOLF);

Area forest = area(world("world"), 100, 0, 100, 200, 0, 200).fullHeight();
forest.biome(cursed);
forest.onEnter(player -> title(player, "<dark_green>The cursed forest", "<gray>Turn back"));

// Being in there too long isn't healthy
every(seconds(5), () -> {
	for (Player player : players()) {
		if (cursed.is(player.getLocation())) player.damage(1);
	}
});
```

While the server doesn't know the new biome yet, `forest.biome(cursed)` does nothing. A big area changes piece by piece, so that the server doesn't stop for it. To give it its old biome back, write `forest.biome(Biome.FOREST)`.

| Method | What it does |
| --- | --- |
| `like(Biome.SWAMP)` | Starts from another biome than the plains |
| `sky("#ff9ad5")` | The color of the sky. At night it's still dark |
| `fog("#ffd6f0")` | The color far away, and of the sky just above the ground |
| `fog("gray", 40)` | Thick fog. Nobody can see farther than 40 blocks |
| `water("#40104a")`, `grass("#4a5a3a")`, `leaves("#3a4a2a")` | Their colors |
| `clouds("light_purple")`, `noClouds()` | The color of the clouds, or a sky without them |
| `stars()` | Shows the stars also during the day |
| `light("#ffe0f5")` | The color of the light from the sky |
| `brightness(30)` | How bright that light is, in percent |
| `glow("#404040")` | Light that's everywhere, also at night and in caves |
| `particles(Particle.ASH, 1)`, `particles("#ff5555", 1)` | Something that floats in the air, or colored dust. The number says how much |
| `sound(Sound.AMBIENT_WARPED_FOREST_LOOP)` | A sound that goes on all the time |
| `music(Sound.MUSIC_OVERWORLD_CHERRY_GROVE)` | The music |
| `rain()`, `snow()`, `dry()` | The weather. With `snow()`, water freezes too |
| `mobs(EntityType.SHEEP, EntityType.HUSK)`, `noMobs()` | Which animals and monsters appear by themselves |

Colors are written like `"#40104a"` or `"dark_purple"`.

`biome()` gives you the biome for everything else of Minecraft, and `isReady()` tells whether the server knows it already:

```java
ScriptBiome dream = customBiome("dream")
		.sky("#ff9ad5")
		.clouds("light_purple")
		.light("#ffe0f5")
		.brightness(80)
		.glow("#402040")
		.snow()
		.music(Sound.MUSIC_OVERWORLD_CHERRY_GROVE);

if (dream.isReady()) {
	World dreams = emptyWorld("dreams", dream);
	playerCommand("dream", (player, args) -> player.teleport(dreams.getSpawnLocation()));
}

// A magic stick that changes the biome around you
customItem("dreamstick", item(Material.STICK, "<light_purple>Dream stick")).onRightClick(player -> {
	Block block = player.getLocation().getBlock();
	block.setBiome(dream.biome());
	block.getWorld().refreshChunk(block.getChunk().getX(), block.getChunk().getZ());
});

ScriptBiome oasis = customBiome("oasis").like(Biome.DESERT).rain().grass("green");
area(world("world"), 500, 60, 500, 540, 120, 540).biome(oasis);
```

Commands know them with `script.java:` in front: `/fillbiome ~ ~ ~ ~20 ~20 ~20 script.java:dream`.

The biomes are saved as a data pack in `world/datapacks/script.java`. They stay there when you delete the script, because a world may still need them. After an update of Minecraft, the scripts write new files, so the server needs one more restart then.

## mobs

<!-- search: spawn entity zombie name health armor equipment attribute summon -->

What you change in the last part is there from the moment it spawns.

```java
playerCommand("guard", (player, args) -> {
	player.getWorld().spawn(player.getLocation(), Zombie.class, zombie -> {
		zombie.customName(text("<yellow>Guard"));
		zombie.setCustomNameVisible(true);
		zombie.getAttribute(Attribute.MAX_HEALTH).setBaseValue(100);
		zombie.setHealth(100);
		zombie.getEquipment().setHelmet(ItemStack.of(Material.DIAMOND_HELMET));
	});
}).permission("my.guard");
```

That's for one mob. If they should also do something, or if there are more of them, make [your own mob](#your-own-mob).

## your own mob

<!-- search: custom mob special health damage speed size drop loot spawn natural naturally mythicmobs pet skill ability recognize cow -->

`customMob` makes a new kind of mob out of one that's in the game. What you don't say stays the way it was.

```java
ScriptMob<Zombie> runner = customMob("runner", Zombie.class, "<red>Runner", zombie -> {
	zombie.getEquipment().setBoots(ItemStack.of(Material.GOLDEN_BOOTS));
})
		.health(10)
		.damage(3)
		.speed(1.6)
		.size(0.8)
		.drop(ItemStack.of(Material.SUGAR, 3))
		.drop(ItemStack.of(Material.GOLDEN_BOOTS), 10)
		.xp(15)
		.naturally(5);

playerCommand("runner", (player, args) -> runner.spawn(player.getLocation())).permission("my.runner");
```

A player has 20 health, so `damage(3)` takes one and a half hearts from someone without armor. The boots drop 10 times out of 100. And with `naturally(5)`, 5 of 100 zombies that appear in the dark are runners.

The word in front is how scripts recognize them. They stay in the world, and they're still runners after a reload or a restart. You can also get one with `/script mob runner`. None of them burn in the sun.

They can do things too:

```java
customMob("cookiecow", Cow.class, "<gold>Cookie Cow")
		.onRightClick((player, cow) -> player.give(ItemStack.of(Material.COOKIE)))
		.onHurt((cow, event) -> {
			event.setCancelled(true);
			cow.setVelocity(new Vector(0, 1, 0));
		})
		.every(seconds(30), cow -> cow.getWorld().dropItem(cow.getLocation(), ItemStack.of(Material.COOKIE)));
```

| Method | When the code runs |
| --- | --- |
| `.every(seconds(30), cow -> ...)` | Again and again, for each one that's alive |
| `.onRightClick((player, cow) -> ...)` | A player right clicks on it |
| `.onHit((zombie, target) -> ...)` | It hits someone, also with an arrow. Damage from your own code, like `player.damage(4, zombie)`, isn't a hit |
| `.onHurt((zombie, event) -> ...)` | Something hurts it. The event knows how much, and can say no |
| `.onHealthBelow(50, zombie -> ...)` | Once, when it has less than 50 percent of its health |
| `.onDeath(zombie -> ...)` | It dies |
| `.onDeath((player, zombie) -> ...)` | A player kills it |

`is` tells whether a mob is one of them, and `all` gives you the ones that are alive in the loaded parts of the worlds. With only the word, `customMob` finds the ones of another script. It's `null` when there are none.

```java
command("runners", (sender, args) -> {
	ScriptMob<?> runner = customMob("runner");
	if (runner == null) return;
	send(sender, "<yellow>There are " + runner.all().size() + " runners.");
});

on(EntityTargetEvent.class, event -> {
	ScriptMob<?> runner = customMob("runner");
	// Runners leave animals alone
	if (runner != null && runner.is(event.getEntity()) && event.getTarget() instanceof Animals) event.setCancelled(true);
});
```

## boss

<!-- search: boss fight bossbar health bar phase phases ability skill minion reward top damage loot mythicmobs king -->

A boss is [your own mob](#your-own-mob) with a lot of health. `bossBar` shows how much is left to everyone who's near.

```java
ScriptMob<Skeleton> guard = customMob("guard", Skeleton.class, "<gray>Guard").health(15);

ScriptMob<WitherSkeleton> king = customMob("king", WitherSkeleton.class, "<dark_red>Bone King")
		.health(300)
		.damage(10)
		.size(1.8)
		.bossBar(BossBar.Color.RED)
		.drop(ItemStack.of(Material.NETHER_STAR))
		.xp(500)
		.onHit((skeleton, target) -> target.setFireTicks(60))
		.every(seconds(12), skeleton -> {
			for (int i = 0; i < 3; i++) guard.spawn(skeleton.getLocation());
		})
		.every(seconds(5), skeleton -> {
			for (Player player : skeleton.getLocation().getNearbyPlayers(20)) {
				player.getWorld().strikeLightning(player.getLocation());
			}
		})
		.onHealthBelow(50, skeleton -> {
			broadcast("<dark_red>The Bone King is angry!");
			effect(skeleton, PotionEffectType.SPEED);
		});

// Everyone who helped gets something, and who did the most is first
king.onDeath(skeleton -> {
	broadcast("<gold>The Bone King is dead!");
	king.hurtBy(skeleton).forEach((player, damage) -> {
		broadcast("<yellow>" + player.getName() + ": " + Math.round(damage) + " damage");
		player.give(ItemStack.of(Material.DIAMOND, 3));
	});
});

playerCommand("king", (player, args) -> king.spawn(player.getLocation())).permission("my.king");
```

If it comes by itself, look first whether someone is there. `all` doesn't know the ones in places where nobody is. With `onlyOne` there's still never a second one, because the old one goes away when a new one spawns.

```java
ScriptMob<Ravager> beast = customMob("beast", Ravager.class, "<red>The Beast")
		.health(200)
		.bossBar(BossBar.Color.PURPLE)
		.onlyOne();
Location lair = new Location(world("world"), 200.5, 70, 200.5);

every(minutes(20), () -> {
	if (lair.getNearbyPlayers(50).isEmpty() || !beast.all().isEmpty()) return;
	beast.spawn(lair);
	broadcast("<red>The Beast woke up!");
});
```

A mob can have up to 1024 health. For more, change `settings.attribute.maxHealth.max` in the server's `spigot.yml`.

[`scripts/Boss.java`](scripts.md#bossjava) is a boss that comes every day.

## npcs

<!-- search: npc citizens mannequin villager shopkeeper click skin player fake person look statue -->

`npc` makes someone who stands there and does something when a player clicks on them. Nobody can hurt or push them.

```java
Location place = new Location(world("world"), 10.5, 64, 3.5, 180, 0);
npc(place, "<gold>Bob")
		.skin("Notch")
		.lookAtPlayers()
		.onClick(player -> send(player, "<gold>Bob: <white>Hi " + player.getName() + "!"));
```

`skin` takes the name of any Minecraft account. The two last numbers of the place are where they look: 180 is north, and 0 is straight ahead.

It can also be a mob. The code at the end changes how it looks.

```java
Location place = new Location(world("world"), 14.5, 64, 3.5, 180, 0);
npc(place, "<green>Shop", Villager.class, villager -> {
	villager.setProfession(Villager.Profession.LIBRARIAN);
}).onClick(player -> player.performCommand("shop"));

npc(place.clone().add(4, 0, 0), "<red>Guard", Mannequin.class, guard -> {
	guard.getEquipment().setItemInMainHand(ItemStack.of(Material.IRON_SWORD));
	guard.getEquipment().setHelmet(ItemStack.of(Material.IRON_HELMET));
}).size(1.5);
```

Keep one in a variable to change it later.

```java
Npc guide = npc(new Location(world("world"), 0.5, 64, 0.5), "<yellow>Guide");
playerCommand("guide", (player, args) -> guide.move(player.getLocation()));
playerCommand("guide rename <name>", (player, args) -> guide.name("<yellow>" + args[0]));
playerCommand("guide gone", (player, args) -> guide.remove());

// Makes the entity itself glow. It's null when nobody is close, because then it isn't loaded
playerCommand("guide find", (player, args) -> {
	if (guide.entity() != null) guide.entity().setGlowing(true);
});
```

## holograms

<!-- search: hologram floating text textdisplay itemdisplay display billboard top list leaderboard -->

`hologram` makes text float in the air. The place is the middle of its bottom. `lines` changes the text.

```java
Hologram board = hologram(new Location(world("world"), 0.5, 66, 0.5), "<gold>Top coins");

every(seconds(30), () -> {
	List<String> lines = new ArrayList<>();
	lines.add("<gold><bold>Top coins");
	for (TopPlayer top : vars.top("coins", 5)) {
		lines.add("<gray>" + top.place() + ". <white>" + top.name() + " <yellow>" + top.value());
	}
	board.lines(lines);
});
```

It can also be an item. `size` makes it bigger or smaller, and 1 is normal.

```java
Location place = new Location(world("world"), 0.5, 68, 0.5);
hologram(place, ItemStack.of(Material.DIAMOND)).size(2);
```

Holograms and [NPCs](#npcs) aren't saved in the world. They go away with the script, so there are never two of them. Make them in `load()`, and they're there again after a reload or a restart.

## pictures

<!-- search: picture image photo logo png jpg map maps item frame wall poster banner sign chart graph draw paint graphics2d bufferedimage -->

`picture` shows a picture on maps. Save it as a PNG or JPG file in `plugins/script.java/pictures`, and say how many blocks wide it should be. How high it gets comes from its shape.

```java
Location place = new Location(world("world"), 8, 72, -3);
picture("logo.png", 3).hang(place, BlockFace.SOUTH);
```

The place is the block in front of the wall where the top left corner goes. `SOUTH` is where the picture looks, so players see it when they look to the north. F3 shows you both.

It hangs in item frames that nobody sees and nobody can break, and it doesn't even need a wall. Like [holograms](#holograms) it goes away with the script, so hang it up in `load()`.

With this command you hang up pictures where you look, and they're still there after a restart:

```java
public class Gallery extends Script {
	record Hung(String file, int width, Location place, BlockFace side) {}

	@Override
	public void load() {
		vars.getList("gallery", Hung.class).forEach(this::hang);

		playerCommand("hang", "<file> <width:1..10>", (player, args) -> {
			Block wall = player.getTargetBlockExact(10);
			if (wall == null) {
				send(player, "<red>Look at the block where the top left corner goes.");
				return;
			}
			BlockFace side = player.getTargetBlockFace(10);
			Hung hung = new Hung(args.text("file"), args.number("width"), wall.getRelative(side).getLocation(), side);
			Picture picture = hang(hung);
			send(player, "<green>It's " + picture.width() + " blocks wide and " + picture.height() + " high.");
			List<Hung> all = vars.getList("gallery", Hung.class);
			all.add(hung);
			vars.set("gallery", all);
		}).permission("gallery.hang");
	}

	private Picture hang(Hung hung) {
		return picture(hung.file(), hung.width()).hang(hung.place(), hung.side());
	}
}
```

`items` gives you the maps, for example as a present. Players can put them in their own item frames.

```java
playerCommand("postcard", (player, args) -> player.give(picture("logo.png", 1).items()));
```

`glowing` makes a picture bright when it's dark, and `remove` takes it down.

```java
Location place = new Location(world("world"), 8, 76, -3);
playerCommand("sale", "<time>", (player, args) -> {
	Picture poster = picture("sale.png", 2).glowing().hang(place, BlockFace.SOUTH);
	broadcast("<yellow>There's a sale at the spawn!");
	later(args.time("time"), () -> poster.remove());
}).permission("shop.sale");
```

Your code can also draw a picture itself. A block has 128 x 128 pixels. When you use the same name and width again, the picture changes everywhere, also on the maps that players have.

```java
public class OnlineChart extends Script {
	private final List<Integer> online = new ArrayList<>();

	@Override
	public void load() {
		Location place = new Location(world("world"), 12, 72, -3);
		every(minutes(1), () -> {
			online.add(players().size());
			if (online.size() > 60) online.removeFirst();
			picture("online", chart(), 2).hang(place, BlockFace.SOUTH);
		});
	}

	private BufferedImage chart() {
		BufferedImage image = new BufferedImage(256, 128, BufferedImage.TYPE_INT_RGB);
		Graphics2D pen = image.createGraphics();
		pen.setFont(new Font("SansSerif", Font.BOLD, 16));
		pen.drawString("Players in the last hour", 8, 20);
		// Bukkit has a Color too, so this one needs its full name.
		pen.setColor(java.awt.Color.GREEN);
		for (int i = 0; i < online.size(); i++) {
			int height = online.get(i) * 2;
			pen.fillRect(8 + i * 4, 120 - height, 3, height);
		}
		return image;
	}
}
```

Maps only have about 250 colors. script.java mixes the others with small dots, so photos look best from a few blocks away.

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

	// This one doesn't either. Without colors it picks some
	firework(place, Color.RED, Color.WHITE);

	// This one hurts. How big it is, and if it makes fire and breaks blocks.
	later(seconds(2), () -> world.createExplosion(place, 3, false, false));
});
```

Rings, beams and the like are in [shapes](#shapes).

## shapes

<!-- search: circle line sphere ball ring beam laser particle draw trail spiral helix tornado animation radius points geometry math sin cos places around -->

`line`, `circle` and `sphere` give you places in a row. Use them for particles, blocks or mobs.

```java
// A ring of flames around your feet
playerCommand("ring", (player, args) -> {
	particles(Particle.FLAME, circle(player.getLocation(), 2, 40));
});

// A red beam to where you look
playerCommand("laser", (player, args) -> {
	Location eyes = player.getEyeLocation();
	Location end = eyes.clone().add(eyes.getDirection().multiply(20));
	particles("#ff5555", line(eyes, end, 0.25));
});

// Five zombies around you
playerCommand("trap", (player, args) -> {
	for (Location place : circle(player.getLocation(), 4, 5)) {
		player.getWorld().spawn(place, Zombie.class);
	}
});

// A ball of glass around you
playerCommand("bubble", (player, args) -> {
	for (Location place : sphere(player.getEyeLocation(), 4, 1000)) {
		Block block = place.getBlock();
		if (block.isEmpty()) block.setType(Material.GLASS);
	}
});
```

| You write | What you get |
|---|---|
| `line(from, to, 0.25)` | Places from one to the other, every 0.25 blocks. Both ends are in there. |
| `circle(middle, 2, 40)` | 40 places in a flat circle, 2 blocks away from the middle |
| `circle(middle, 2, 40, direction)` | A circle that faces somewhere, like where a player looks |
| `sphere(middle, 3, 200)` | 200 places all around a ball, from the top to the bottom |

`particles` shows one particle at every place, and it stays there. It also takes one place. Instead of a particle you can write a color, like `"#ff5555"` or `"red"`.

The places are in order, so you can also go from one to the next:

```java
// A yellow dot goes around your head
playerCommand("halo", (player, args) -> repeat(100, 1, i -> {
	List<Location> ring = circle(player.getEyeLocation().add(0, 0.5, 0), 0.5, 20);
	particles("#ffff55", ring.get(i % ring.size()));
}));

// Three rings that fly away from you
playerCommand("rings", (player, args) -> {
	Location eyes = player.getEyeLocation();
	Vector direction = eyes.getDirection();
	repeat(3, ticks(5), i -> {
		Location middle = eyes.clone().add(direction.clone().multiply(2 + i * 2));
		particles("aqua", circle(middle, 1, 30, direction));
	});
});
```

Other shapes need a bit of math:

```java
playerCommand("tornado", (player, args) -> {
	Location ground = player.getLocation();
	repeat(100, 1, i -> {
		for (double height = 0; height < 5; height += 0.1) {
			double angle = height * 3 + i * 0.4;
			double width = 0.3 + height * 0.3;
			particles("gray", ground.clone().add(Math.cos(angle) * width, height, Math.sin(angle) * width));
		}
	});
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
