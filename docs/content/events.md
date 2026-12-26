# events

Do something when a player joins, clicks, chats or breaks a block.

## listen

<!-- search: on join quit leave event player message first -->

`on` runs code every time something happens. The event knows who and what it was about. The [list](#list) has the ones you need most, and [`/script events`](#find-an-event) finds the others.

```java
on(PlayerJoinEvent.class, event -> {
	Player player = event.getPlayer();
	event.joinMessage(text("<gray>[<green>+</green>] " + player.getName()));
	if (!player.hasPlayedBefore()) broadcast("<gold>Say hi to " + player.getName() + "!");
});

on(PlayerQuitEvent.class, event -> {
	event.quitMessage(text("<gray>[<red>-</red>] " + event.getPlayer().getName()));
});
```

## cancel

<!-- search: stop prevent protect block break fall damage pvp deny -->

`setCancelled(true)` stops what was about to happen.

```java
on(BlockBreakEvent.class, event -> {
	Player player = event.getPlayer();
	if (event.getBlock().getType() != Material.SPAWNER) return;
	if (player.hasPermission("my.spawners")) return;
	event.setCancelled(true);
	send(player, "<red>You can't break spawners.");
});

// No fall damage for players
on(EntityDamageEvent.class, event -> {
	boolean fell = event.getCause() == EntityDamageEvent.DamageCause.FALL;
	if (fell && event.getEntity() instanceof Player) event.setCancelled(true);
});
```

## change

<!-- search: drops damage creeper explode zombie modify -->

Most events let you change what's going to happen.

```java
// Creepers don't break blocks
on(EntityExplodeEvent.class, event -> {
	if (event.getEntity() instanceof Creeper) event.blockList().clear();
});

// Arrows hurt twice as much
on(EntityDamageByEntityEvent.class, event -> {
	if (event.getDamager() instanceof Arrow) event.setDamage(event.getDamage() * 2);
});

// One in ten zombies drops a diamond
on(EntityDeathEvent.class, event -> {
	if (event.getEntity() instanceof Zombie && chance(10)) {
		event.getDrops().add(ItemStack.of(Material.DIAMOND));
	}
});
```

## who did it

<!-- search: instanceof attacker damager killer shooter victim entity type hit -->

An event about entities is about all kinds of them. `instanceof` checks which kind it is, and gives it a name in the same line.

```java
on(EntityDamageByEntityEvent.class, event -> {
	Entity attacker = event.getDamager();
	// It was an arrow? Then it's about who shot it.
	if (attacker instanceof Projectile arrow
			&& arrow.getShooter() instanceof Entity shooter) {
		attacker = shooter;
	}

	if (attacker instanceof Player player
			&& event.getEntity() instanceof LivingEntity victim) {
		double left = Math.max(0, victim.getHealth() - event.getFinalDamage());
		actionBar(player, "<red>" + Math.round(left) + " health left");
	}
});
```

## clicks

<!-- search: right click left click interact item hand block entity use spawn protection op not working -->

`PlayerInteractEvent` is for clicks in the air or on a block. Most right-clicks run it twice, once for each hand.

```java
// A blaze rod throws fireballs
on(PlayerInteractEvent.class, event -> {
	if (!event.getAction().isRightClick() || event.getHand() != EquipmentSlot.HAND) return;
	Player player = event.getPlayer();
	if (player.getInventory().getItemInMainHand().getType() == Material.BLAZE_ROD) {
		player.launchProjectile(SmallFireball.class);
	}
});

// Clicks on an entity
on(PlayerInteractEntityEvent.class, event -> {
	if (event.getHand() != EquipmentSlot.HAND) return;
	if (event.getRightClicked() instanceof Cow) send(event.getPlayer(), "<gray>Moo!");
});
```

Close to the world's spawn, Minecraft itself only lets operators click on blocks. If something works for you but not for others there, put `spawn-protection=0` in `server.properties`.

## chat

<!-- search: message format prefix filter swear asyncchatevent mute plain -->

`plain` turns a message into normal text. Chat has its own thread. Sending messages and using `vars` is fine there, but use `sync` before you do something in the world.

```java
on(AsyncChatEvent.class, event -> {
	Player player = event.getPlayer();
	String message = plain(event.message());

	if (message.toLowerCase().contains("noob")) {
		event.setCancelled(true);
		send(player, "<red>Be nice.");
	} else if (message.equals("boom")) {
		sync(() -> player.getWorld().strikeLightningEffect(player.getLocation()));
	}
});
```

[`scripts/Chat.java`](scripts.md#chatjava) changes how messages look.

## priority

<!-- search: order lowest highest monitor cancelled other plugins first last -->

When more than one script or plugin listens to the same event, this says who goes first: `LOWEST`, `LOW`, `NORMAL`, `HIGH`, `HIGHEST` and then `MONITOR`. Without it you're `NORMAL`.

Events that someone else cancelled arrive too. Check `isCancelled()` if you don't want those.

```java
// Counts blocks, after everyone else had a chance to cancel it
on(BlockBreakEvent.class, EventPriority.MONITOR, event -> {
	if (event.isCancelled()) return;
	vars.of(event.getPlayer()).add("blocks", 1);
});
```

## find an event

<!-- search: which name what happens show watch log debug unknown discover script events -->

Not sure which event you need? Use `/script events`, and do in the game what it's about. For 10 seconds you see what happens, here when someone breaks a block:

```chat
<gold>Do something in the game now. For 10 seconds I'll show what happens. A click copies the code for it.
  <yellow>PlayerInteractEvent
  <yellow>BlockBreakEvent
  <yellow>BlockDropItemEvent
<gold>That's it.
```

Point at one with the mouse to see what the event knows, like `event.getBlock() = STONE at 10 64 -3`, and what you can change. A click copies the `on(...)` for your script.

## list

<!-- search: all events overview join quit death respawn move teleport drop pickup eat sneak jump fish craft enchant inventory sign redstone weather motd -->

These are the ones you need most. All of them work with `on` and don't need an `import`. Paper has [hundreds more](https://jd.papermc.io/paper/26.2/org/bukkit/event/class-use/Event.html).

| A player... | |
|---|---|
| `PlayerJoinEvent` | joins |
| `PlayerQuitEvent` | leaves |
| `AsyncPlayerPreLoginEvent` | is about to join, and can be refused |
| `AsyncChatEvent` | writes in chat |
| `PlayerCommandPreprocessEvent` | uses any command |
| `PlayerMoveEvent` | moves or looks around |
| `PlayerTeleportEvent` | teleports |
| `PlayerChangedWorldEvent` | arrived in another world |
| `PlayerDeathEvent` | dies |
| `PlayerRespawnEvent` | respawns |
| `PlayerInteractEvent` | clicks, or steps on a pressure plate |
| `PlayerInteractEntityEvent` | right-clicks an entity |
| `PlayerItemHeldEvent` | picks another hotbar slot |
| `PlayerSwapHandItemsEvent` | swaps hands (F) |
| `PlayerDropItemEvent` | drops an item |
| `PlayerItemConsumeEvent` | eats or drinks |
| `PlayerItemBreakEvent` | breaks a tool |
| `PlayerToggleSneakEvent` | starts or stops sneaking |
| `PlayerToggleFlightEvent` | starts or stops flying |
| `PlayerJumpEvent` | jumps |
| `PlayerFishEvent` | fishes |
| `PlayerBedEnterEvent` | goes to bed |
| `PlayerLevelChangeEvent` | has another level |
| `PlayerGameModeChangeEvent` | gets another game mode |
| `PlayerAdvancementDoneEvent` | gets an advancement |

| Blocks: when... | |
|---|---|
| `BlockBreakEvent` | a player breaks one |
| `BlockPlaceEvent` | a player places one |
| `BlockDamageEvent` | a player starts to break one |
| `SignChangeEvent` | a player writes on a sign |
| `BlockGrowEvent` | a plant grows |
| `BlockIgniteEvent` | something catches fire |
| `BlockExplodeEvent` | a block explodes, like a bed in the Nether |
| `LeavesDecayEvent` | leaves disappear |
| `BlockRedstoneEvent` | a redstone signal changes |

| A mob or another entity... | |
|---|---|
| `EntityDamageEvent` | gets hurt |
| `EntityDamageByEntityEvent` | gets hurt by another one |
| `EntityDeathEvent` | dies |
| `EntityExplodeEvent` | explodes |
| `EntityRegainHealthEvent` | heals |
| `EntityPickupItemEvent` | picks up an item |
| `EntityShootBowEvent` | shoots a bow |
| `ProjectileHitEvent` | hits something, for arrows and snowballs |
| `EntityTargetEvent` | goes after someone |
| `CreatureSpawnEvent` | spawns, only for mobs |
| `FoodLevelChangeEvent` | gets more or less hungry |
| `EntityPotionEffectEvent` | gets or loses an effect |

| Inventories: when... | |
|---|---|
| `InventoryOpenEvent` | someone opens one |
| `InventoryClickEvent` | someone clicks in one |
| `InventoryDragEvent` | someone spreads items in one |
| `InventoryCloseEvent` | someone closes one |
| `CraftItemEvent` | someone crafts |
| `EnchantItemEvent` | someone enchants |
| `FurnaceSmeltEvent` | a furnace finishes something |

| Server and worlds: when... | |
|---|---|
| `ServerListPingEvent` | someone sees it in their list of servers |
| `ServerCommandEvent` | the console uses a command |
| `WeatherChangeEvent` | it starts or stops raining |
| `ChunkLoadEvent` | a chunk loads |
