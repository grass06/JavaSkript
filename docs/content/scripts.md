# scripts

Complete scripts to copy: homes, warps, a shop, a sidebar and more.

## Homes.java

<!-- search: home sethome delhome homes teleport -->

`/sethome`, `/home`, `/delhome` and `/homes`. Players can have more than one, like `/sethome mine`.

```java
public class Homes extends Script {
	private static final int MAX = 3;

	@Override
	public void load() {
		playerCommand("sethome", (player, args) -> {
			String home = homeName(args);
			List<String> homes = vars.keys(homesOf(player));
			if (homes.size() >= MAX && !homes.contains(home)) {
				send(player, "<red>You can't have more than " + MAX + " homes.");
				return;
			}
			vars.set(homesOf(player) + "." + home, player.getLocation());
			send(player, "<green>Saved as " + home + ".");
		});

		playerCommand("home", (player, args) -> {
			Location home = vars.getLocation(homesOf(player) + "." + homeName(args));
			if (home == null) send(player, "<red>You have no home with that name.");
			else player.teleportAsync(home);
		}).tabComplete(this::suggestHomes);

		playerCommand("delhome", (player, args) -> {
			vars.delete(homesOf(player) + "." + homeName(args));
			send(player, "<green>You don't have a home called " + homeName(args) + " anymore.");
		}).tabComplete(this::suggestHomes);

		playerCommand("homes", (player, args) -> {
			String homes = String.join(", ", vars.keys(homesOf(player)));
			send(player, "<gray>Your homes: <white>" + homes);
		});
	}

	private String homesOf(Player player) {
		return "homes." + player.getUniqueId();
	}

	// Only letters and numbers, because a dot in the name of a variable makes a level
	private String homeName(String[] args) {
		return args.length == 0 ? "home" : args[0].toLowerCase().replaceAll("\\W", "_");
	}

	private List<String> suggestHomes(CommandSender sender, String[] args) {
		if (args.length != 1 || !(sender instanceof Player player)) return List.of();
		return vars.keys(homesOf(player));
	}
}
```

## Warps.java

<!-- search: warp setwarp delwarp teleport places list click -->

`/setwarp` and `/delwarp` for admins, and `/warp` for everyone. `/warp` alone gives a list to click on.

```java
public class Warps extends Script {
	@Override
	public void load() {
		playerCommand("setwarp", (player, args) -> {
			if (args.length != 1 || !args[0].matches("\\w+")) {
				send(player, "<red>Use /setwarp <name>, with only letters and numbers.");
				return;
			}
			vars.set("warps." + args[0].toLowerCase(), player.getLocation());
			send(player, "<green>Everyone can use /warp " + args[0].toLowerCase() + " now.");
		}).permission("warps.set");

		command("delwarp", (sender, args) -> {
			if (args.length != 1 || !isWarp(args[0])) {
				send(sender, "<red>There's no warp with that name.");
				return;
			}
			vars.delete("warps." + args[0].toLowerCase());
			send(sender, "<green>Deleted.");
		}).permission("warps.set").tabComplete(this::suggestWarps);

		playerCommand("warp", (player, args) -> {
			if (args.length == 1 && isWarp(args[0])) {
				player.teleportAsync(vars.getLocation("warps." + args[0].toLowerCase()));
				return;
			}
			send(player, "<gold>Warps <gray>(click on one)");
			for (String name : vars.keys("warps")) {
				send(player, "<gray>- <yellow><click:run_command:'/warp " + name + "'>" + name);
			}
		}).aliases("warps").tabComplete(this::suggestWarps);
	}

	private boolean isWarp(String name) {
		return vars.keys("warps").contains(name.toLowerCase());
	}

	private List<String> suggestWarps(CommandSender sender, String[] args) {
		return args.length == 1 ? vars.keys("warps") : List.of();
	}
}
```

## Spawn.java

<!-- search: spawn setspawn respawn delay move teleport first join -->

`/spawn` with a delay that stops when you move. New players start there, and everyone without a bed respawns there.

```java
public class Spawn extends Script {
	@Override
	public void load() {
		playerCommand("setspawn", (player, args) -> {
			vars.set("spawn", player.getLocation());
			send(player, "<green>The spawn is here now.");
		}).permission("spawn.set");

		playerCommand("spawn", (player, args) -> {
			Location spawn = vars.getLocation("spawn");
			if (spawn == null) {
				send(player, "<red>There's no spawn yet. An admin can use /setspawn.");
				return;
			}
			send(player, "<yellow>Don't move for 3 seconds...");
			Block start = player.getLocation().getBlock();
			Instant end = Instant.now().plusSeconds(3);
			every(ticks(2), timer -> {
				boolean moved = !player.getLocation().getBlock().equals(start);
				boolean done = Instant.now().isAfter(end);
				if (moved || done || !player.isOnline()) timer.cancel();
				if (moved) send(player, "<red>You moved.");
				else if (done) player.teleportAsync(spawn);
			});
		});

		on(PlayerJoinEvent.class, event -> {
			Location spawn = vars.getLocation("spawn");
			if (spawn == null || event.getPlayer().hasPlayedBefore()) return;
			event.getPlayer().teleportAsync(spawn);
		});

		on(PlayerRespawnEvent.class, event -> {
			Location spawn = vars.getLocation("spawn");
			if (spawn == null || event.isBedSpawn() || event.isAnchorSpawn()) return;
			event.setRespawnLocation(spawn);
		});
	}
}
```

## Tpa.java

<!-- search: tpa tpaccept tpdeny teleport request ask player -->

`/tpa` asks someone if you can come. They click on Yes or No, and have a minute for that.

```java
public class Tpa extends Script {
	private record Request(UUID from, Instant until) {}

	/** The last request that each player got. */
	private final Map<UUID, Request> requests = new HashMap<>();

	@Override
	public void load() {
		playerCommand("tpa", (player, args) -> {
			Player to = args.length == 1 ? player(args[0]) : null;
			if (to == null || to == player) {
				send(player, "<red>Use /tpa <player>, with someone who's online.");
				return;
			}
			Instant until = Instant.now().plusSeconds(60);
			requests.put(to.getUniqueId(), new Request(player.getUniqueId(), until));
			send(player, "<gray>You asked " + to.getName() + ".");
			send(to, "<yellow>" + player.getName() + " wants to come to you. "
					+ "<green><click:run_command:'/tpaccept'>[Yes]</click> "
					+ "<red><click:run_command:'/tpdeny'>[No]</click>");
		});

		playerCommand("tpaccept", (player, args) -> {
			Player from = takeRequest(player);
			if (from == null) return;
			send(from, "<green>" + player.getName() + " said yes.");
			from.teleportAsync(player.getLocation());
		});

		playerCommand("tpdeny", (player, args) -> {
			Player from = takeRequest(player);
			if (from == null) return;
			send(from, "<red>" + player.getName() + " said no.");
			send(player, "<gray>They'll stay where they are.");
		});
	}

	/** Who asked this player, or null when nobody did or it's too late. */
	private Player takeRequest(Player player) {
		Request request = requests.remove(player.getUniqueId());
		boolean tooLate = request == null || request.until().isBefore(Instant.now());
		Player from = tooLate ? null : Bukkit.getPlayer(request.from());
		if (from == null) send(player, "<red>Nobody wants to come right now.");
		return from;
	}
}
```

## Rtp.java

<!-- search: random teleport wild rtp far away chunk -->

`/rtp` takes you to a random place, and not into water or lava.

```java
public class Rtp extends Script {
	private static final int DISTANCE = 5000;

	@Override
	public void load() {
		playerCommand("rtp", (player, args) -> {
			send(player, "<gray>Looking for a good place...");
			search(player, 20);
		});
	}

	private void search(Player player, int tries) {
		if (tries == 0) {
			send(player, "<red>Found nothing. Try it again.");
			return;
		}
		World world = world("world");
		ThreadLocalRandom random = ThreadLocalRandom.current();
		Location place = world.getSpawnLocation()
				.add(random.nextInt(-DISTANCE, DISTANCE), 0, random.nextInt(-DISTANCE, DISTANCE));

		// Nobody may have been there yet. This makes the land without stopping the server.
		world.getChunkAtAsync(place).thenRun(() -> sync(() -> {
			Block ground = world.getHighestBlockAt(place, HeightMap.MOTION_BLOCKING_NO_LEAVES);
			if (ground.isLiquid()) {
				search(player, tries - 1);
				return;
			}
			player.teleportAsync(ground.getLocation().add(0.5, 1, 0.5));
			send(player, "<green>Here you are!");
		}));
	}
}
```

## Money.java

<!-- search: economy balance pay baltop coins cash currency -->

`/balance`, `/pay`, `/baltop` and `/givemoney`. You start with $100, and get $5 for every monster.

```java
public class Money extends Script {
	@Override
	public void load() {
		on(PlayerJoinEvent.class, event -> {
			String money = moneyOf(event.getPlayer());
			if (!vars.has(money)) vars.set(money, 100);
		});

		on(EntityDeathEvent.class, event -> {
			Player killer = event.getEntity().getKiller();
			if (killer == null || !(event.getEntity() instanceof Monster)) return;
			vars.add(moneyOf(killer), 5);
			killer.sendActionBar(text("<gold>+$5"));
		});

		playerCommand("balance", (player, args) -> {
			send(player, "<gray>You have <gold>$" + vars.getLong(moneyOf(player)));
		}).aliases("bal", "money");

		playerCommand("pay", (player, args) -> {
			Player to = args.length == 2 ? player(args[0]) : null;
			long amount = args.length == 2 ? amount(args[1]) : 0;
			if (to == null || to == player || amount == 0) {
				send(player, "<red>Use /pay <player> <amount>.");
			} else if (vars.getLong(moneyOf(player)) < amount) {
				send(player, "<red>You don't have that much.");
			} else {
				vars.add(moneyOf(player), -amount);
				vars.add(moneyOf(to), amount);
				send(player, "<green>You gave " + to.getName() + " $" + amount + ".");
				send(to, "<green>" + player.getName() + " gave you $" + amount + ".");
			}
		});

		command("givemoney", (sender, args) -> {
			Player to = args.length == 2 ? player(args[0]) : null;
			if (to == null) {
				send(sender, "<red>Use /givemoney <player> <amount>.");
				return;
			}
			long now = vars.add(moneyOf(to), amount(args[1]));
			send(sender, "<green>" + to.getName() + " has $" + now + " now.");
		}).permission("money.give");

		command("baltop", (sender, args) -> {
			List<String> ids = vars.keys("money");
			ids.sort(Comparator.comparing(id -> -vars.getLong("money." + id)));
			send(sender, "<gold>The richest players:");
			for (String id : ids.subList(0, Math.min(10, ids.size()))) {
				String name = Bukkit.getOfflinePlayer(UUID.fromString(id)).getName();
				send(sender, "<white>" + name + " <gray>$" + vars.getLong("money." + id));
			}
		});
	}

	private String moneyOf(Player player) {
		return "money." + player.getUniqueId();
	}

	/** The number in this text, or 0 when it isn't one. */
	private long amount(String text) {
		return text.matches("\\d{1,12}") ? Long.parseLong(text) : 0;
	}
}
```

## Shop.java

<!-- search: shop buy gui menu price sell chest inventory -->

A menu where players buy things. It uses the money of [`scripts/Money.java`](#moneyjava), because scripts share their variables.

```java
public class Shop extends Script {
	private record Offer(Material item, int amount, int price) {}

	private final List<Offer> offers = List.of(
			new Offer(Material.BREAD, 16, 20),
			new Offer(Material.TORCH, 32, 10),
			new Offer(Material.DIAMOND, 1, 250));

	private final Inventory menu = Bukkit.createInventory(null, 9, text("<dark_green>Shop"));

	@Override
	public void load() {
		for (int slot = 0; slot < offers.size(); slot++) {
			Offer offer = offers.get(slot);
			ItemStack icon = ItemStack.of(offer.item(), offer.amount());
			Component price = text("<!italic><gray>Costs <gold>$" + offer.price());
			icon.editMeta(meta -> meta.lore(List.of(price)));
			menu.setItem(slot, icon);
		}

		playerCommand("shop", (player, args) -> player.openInventory(menu));

		on(InventoryClickEvent.class, event -> {
			if (!event.getInventory().equals(menu)) return;
			event.setCancelled(true);
			int slot = event.getRawSlot();
			if (event.getClick() != ClickType.LEFT || slot < 0 || slot >= offers.size()) return;
			buy((Player) event.getWhoClicked(), offers.get(slot));
		});
		on(InventoryDragEvent.class, event -> {
			if (event.getInventory().equals(menu)) event.setCancelled(true);
		});
	}

	@Override
	public void unload() {
		menu.close();
	}

	private void buy(Player player, Offer offer) {
		String money = "money." + player.getUniqueId();
		if (vars.getLong(money) < offer.price()) {
			send(player, "<red>You don't have $" + offer.price() + ".");
			return;
		}
		long left = vars.add(money, -offer.price());
		player.give(ItemStack.of(offer.item(), offer.amount()));
		send(player, "<green>Here you go! You have $" + left + " left.");
	}
}
```

## Kit.java

<!-- search: kit daily reward cooldown day starter items -->

`/kit` gives some items, once a day. The time is saved, so a restart doesn't change that.

```java
public class Kit extends Script {
	private static final Duration COOLDOWN = Duration.ofDays(1);

	@Override
	public void load() {
		playerCommand("kit", (player, args) -> {
			String last = "kit." + player.getUniqueId();
			Instant next = Instant.ofEpochMilli(vars.getLong(last)).plus(COOLDOWN);
			Duration left = Duration.between(Instant.now(), next);
			if (left.isPositive()) {
				String time = left.toHours() + "h " + left.toMinutesPart() + "m";
				send(player, "<red>Come back in " + time + ".");
				return;
			}
			vars.set(last, System.currentTimeMillis());
			player.give(
					ItemStack.of(Material.IRON_SWORD),
					ItemStack.of(Material.BREAD, 16),
					ItemStack.of(Material.TORCH, 32));
			send(player, "<green>Have fun!");
		});
	}
}
```

## Msg.java

<!-- search: msg tell whisper reply r private message dm -->

`/msg` and `/r`. They take the place of Minecraft's own `/msg`, `/tell` and `/w`.

```java
public class Msg extends Script {
	@Override
	public void load() {
		playerCommand("msg", (player, args) -> {
			Player to = args.length > 1 ? player(args[0]) : null;
			if (to == null) {
				send(player, "<red>Use /msg <player> <message>, with someone who's online.");
				return;
			}
			message(player, to, String.join(" ", List.of(args).subList(1, args.length)));
		}).aliases("tell", "w");

		playerCommand("r", (player, args) -> {
			UUID last = vars.get("-reply." + player.getUniqueId(), UUID.class);
			Player to = last == null ? null : Bukkit.getPlayer(last);
			if (to == null) send(player, "<red>There's nobody to answer.");
			else if (args.length == 0) send(player, "<red>Use /r <message>.");
			else message(player, to, String.join(" ", args));
		}).aliases("reply");
	}

	private void message(Player from, Player to, String message) {
		send(from, "<gray>You to " + to.getName() + ": <white>" + escape(message));
		send(to, "<gray>" + from.getName() + " to you: <white>" + escape(message));
		vars.set("-reply." + to.getUniqueId(), from.getUniqueId());
	}
}
```

## Chat.java

<!-- search: chat format prefix rank color message staff renderer -->

Gives messages your own look, with a prefix for some players and colors for those who may use them.

```java
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public class Chat extends Script {
	@Override
	public void load() {
		on(AsyncChatEvent.class, event -> {
			Player player = event.getPlayer();
			String written = PlainTextComponentSerializer.plainText().serialize(event.message());
			String message = player.hasPermission("chat.colors") ? written : escape(written);
			String look = prefix(player) + "<gray>" + player.getName() + ": <white>" + message;
			event.renderer((source, name, original, viewer) -> text(look));
		});
	}

	private String prefix(Player player) {
		if (player.hasPermission("chat.admin")) return "<red>[Admin] ";
		if (player.hasPermission("chat.vip")) return "<gold>[VIP] ";
		return "";
	}
}
```

## Vanish.java

<!-- search: vanish hide invisible staff show hideplayer -->

`/vanish` hides you from everyone, also from people who join later.

```java
public class Vanish extends Script {
	private final Set<Player> hidden = new HashSet<>();

	@Override
	public void load() {
		playerCommand("vanish", (player, args) -> {
			if (hidden.remove(player)) {
				show(player);
				send(player, "<gray>Everyone can see you again.");
			} else {
				hidden.add(player);
				for (Player other : players()) other.hidePlayer(plugin(), player);
				send(player, "<gray>Nobody can see you now.");
			}
		}).permission("vanish.use").aliases("v");

		on(PlayerJoinEvent.class, event -> {
			for (Player player : hidden) event.getPlayer().hidePlayer(plugin(), player);
		});
		on(PlayerQuitEvent.class, event -> hidden.remove(event.getPlayer()));
	}

	@Override
	public void unload() {
		hidden.forEach(this::show);
	}

	private void show(Player player) {
		for (Player other : players()) other.showPlayer(plugin(), player);
	}
}
```

## Sidebar.java

<!-- search: scoreboard sidebar board lines objective score kills ping -->

A list on the right side of the screen that keeps itself up to date.

```java
import io.papermc.paper.scoreboard.numbers.NumberFormat;

public class Sidebar extends Script {
	@Override
	public void load() {
		players().forEach(this::create);
		on(PlayerJoinEvent.class, event -> create(event.getPlayer()));
		every(seconds(1), () -> players().forEach(this::update));
	}

	@Override
	public void unload() {
		Scoreboard normal = Bukkit.getScoreboardManager().getMainScoreboard();
		for (Player player : players()) player.setScoreboard(normal);
	}

	private void create(Player player) {
		Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
		Objective sidebar = board.registerNewObjective(
				"sidebar", Criteria.DUMMY, text("<gold><bold>My server"));
		sidebar.setDisplaySlot(DisplaySlot.SIDEBAR);
		sidebar.numberFormat(NumberFormat.blank()); // Hides the red numbers
		player.setScoreboard(board);
		update(player);
	}

	private void update(Player player) {
		Objective sidebar = player.getScoreboard().getObjective("sidebar");
		if (sidebar == null) return;
		List<String> lines = List.of(
				"<gray>Hi <white>" + player.getName(),
				"",
				"<gray>Online: <green>" + players().size(),
				"<gray>Kills: <green>" + player.getStatistic(Statistic.MOB_KILLS),
				"<gray>Ping: <green>" + player.getPing() + " ms");
		for (int i = 0; i < lines.size(); i++) {
			Score line = sidebar.getScore("line" + i);
			line.setScore(lines.size() - i); // The highest one is at the top
			line.customName(text(lines.get(i)));
		}
	}
}
```

## EventTimer.java

<!-- search: bossbar boss bar timer countdown restart event progress -->

`/timer 90 Restart` shows everyone a bar that runs out in 90 seconds.

```java
public class EventTimer extends Script {
	private BossBar bar;
	private Task task;

	@Override
	public void load() {
		command("timer", (sender, args) -> {
			if (args.length < 2 || !args[0].matches("\\d{1,5}")) {
				send(sender, "<red>Use /timer <seconds> <what happens then>.");
				return;
			}
			start(Integer.parseInt(args[0]), String.join(" ", List.of(args).subList(1, args.length)));
		}).permission("timer.start");

		on(PlayerJoinEvent.class, event -> {
			if (bar != null) event.getPlayer().showBossBar(bar);
		});
	}

	@Override
	public void unload() {
		stop();
	}

	private void start(int length, String what) {
		stop();
		bar = BossBar.bossBar(text(""), 1, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
		for (Player player : players()) player.showBossBar(bar);

		long end = System.currentTimeMillis() + length * 1000L;
		task = every(ticks(5), () -> {
			long left = end - System.currentTimeMillis();
			if (left <= 0) {
				stop();
				broadcast("<gold>" + escape(what) + "!");
				return;
			}
			String clock = String.format("%d:%02d", left / 60000, left / 1000 % 60);
			bar.name(text("<yellow>" + escape(what) + " <white>" + clock));
			bar.progress(left / (length * 1000f));
		});
	}

	private void stop() {
		if (bar == null) return;
		task.cancel();
		for (Player player : players()) player.hideBossBar(bar);
		bar = null;
	}
}
```

## Parkour.java

<!-- search: parkour timer pressure plate best time record jump race leaderboard -->

Put down a golden pressure plate for the start and an iron one for the end. It keeps everyone's best time, and `/parkour` shows the fastest.

```java
public class Parkour extends Script {
	private final Map<UUID, Long> started = new HashMap<>();

	@Override
	public void load() {
		on(PlayerInteractEvent.class, event -> {
			if (event.getAction() != Action.PHYSICAL) return;
			Material plate = event.getClickedBlock().getType();
			if (plate == Material.LIGHT_WEIGHTED_PRESSURE_PLATE) start(event.getPlayer());
			if (plate == Material.HEAVY_WEIGHTED_PRESSURE_PLATE) finish(event.getPlayer());
		});
		on(PlayerQuitEvent.class, event -> started.remove(event.getPlayer().getUniqueId()));

		every(ticks(2), () -> {
			for (Player player : players()) {
				Long start = started.get(player.getUniqueId());
				if (start == null) continue;
				long time = System.currentTimeMillis() - start;
				player.sendActionBar(text("<yellow>" + format(time)));
			}
		});

		command("parkour", (sender, args) -> {
			List<String> ids = vars.keys("parkour");
			ids.sort(Comparator.comparing(id -> vars.getLong("parkour." + id)));
			send(sender, "<gold>The fastest:");
			for (String id : ids.subList(0, Math.min(10, ids.size()))) {
				String name = Bukkit.getOfflinePlayer(UUID.fromString(id)).getName();
				long best = vars.getLong("parkour." + id);
				send(sender, "<yellow>" + format(best) + " <white>" + name);
			}
		});
	}

	private void start(Player player) {
		// Standing on the plate starts it again and again, so only say it the first time
		Long before = started.put(player.getUniqueId(), System.currentTimeMillis());
		if (before == null) send(player, "<green>Go!");
	}

	private void finish(Player player) {
		Long start = started.remove(player.getUniqueId());
		if (start == null) return;
		long time = System.currentTimeMillis() - start;
		String name = "parkour." + player.getUniqueId();
		long best = vars.getLong(name, Long.MAX_VALUE);
		if (time < best) {
			vars.set(name, time);
			broadcast("<gold>" + player.getName() + " has a new best time: " + format(time));
		} else {
			send(player, "<yellow>" + format(time) + " <gray>Your best is " + format(best) + ".");
		}
	}

	private String format(long millis) {
		return String.format(Locale.ROOT, "%.2f s", millis / 1000.0);
	}
}
```

## Timber.java

<!-- search: tree cut chop axe logs wood fell break -->

Break one log with an axe, and the whole tree comes down.

```java
public class Timber extends Script {
	private static final int MAX = 200;

	@Override
	public void load() {
		on(BlockBreakEvent.class, EventPriority.HIGHEST, event -> {
			if (event.isCancelled() || event.getPlayer().isSneaking()) return;
			ItemStack axe = event.getPlayer().getInventory().getItemInMainHand();
			if (!Tag.LOGS.isTagged(event.getBlock().getType())) return;
			if (!Tag.ITEMS_AXES.isTagged(axe.getType())) return;
			for (Block log : findTree(event.getBlock())) log.breakNaturally(axe);
		});
	}

	/** Goes from log to log until there are no new ones. */
	private Set<Block> findTree(Block start) {
		Set<Block> tree = new HashSet<>();
		Deque<Block> next = new ArrayDeque<>(List.of(start));
		while (!next.isEmpty() && tree.size() < MAX) {
			Block log = next.poll();
			for (int x = -1; x <= 1; x++) {
				for (int y = -1; y <= 1; y++) {
					for (int z = -1; z <= 1; z++) {
						Block block = log.getRelative(x, y, z);
						if (Tag.LOGS.isTagged(block.getType()) && tree.add(block)) next.add(block);
					}
				}
			}
		}
		tree.remove(start); // This one breaks by itself
		return tree;
	}
}
```
