# scripts

Complete scripts to copy: homes, warps, a shop, a sidebar and more. `/script example` adds them for you.

## Homes.java

<!-- search: home sethome delhome homes teleport -->

`/home set`, `/home`, `/home delete` and `/home list`. Players can have more than one, like `/home set mine` and then `/home mine`.

```java
public class Homes extends Script {
	private static final int MAX = 3;

	@Override
	public void load() {
		playerCommand("home", "set [name]", (player, args) -> {
			String home = homeName(args);
			List<String> homes = vars.of(player).keys("homes");
			if (homes.size() >= MAX && !homes.contains(home)) {
				send(player, "<red>You can't have more than " + MAX + " homes.");
				return;
			}
			vars.of(player).set("homes." + home, player.getLocation());
			send(player, "<green>Saved as " + home + ".");
		});

		playerCommand("home", "[name]", (player, args) -> {
			Location home = vars.of(player).getLocation("homes." + homeName(args));
			if (home == null) send(player, "<red>You have no home with that name.");
			else player.teleportAsync(home);
		}).tabComplete(this::suggestHomes);

		playerCommand("home", "delete [name]", (player, args) -> {
			vars.of(player).delete("homes." + homeName(args));
			send(player, "<green>You don't have a home called " + homeName(args) + " anymore.");
		}).tabComplete(this::suggestHomes);

		playerCommand("home", "list", (player, args) -> {
			String homes = String.join(", ", vars.of(player).keys("homes"));
			send(player, "<gray>Your homes: <white>" + homes);
		});
	}

	// Only letters and numbers, because a dot in the name of a variable makes a level
	private String homeName(Args args) {
		return args.text("name", "home").toLowerCase().replaceAll("\\W", "_");
	}

	private List<String> suggestHomes(CommandSender sender, String[] args) {
		return sender instanceof Player player ? vars.of(player).keys("homes") : List.of();
	}
}
```

## Warps.java

<!-- search: warp setwarp delwarp teleport places list click -->

`/warp set` and `/warp delete` for admins, and `/warp` for everyone. `/warp` alone gives a list to click on.

```java
public class Warps extends Script {
	@Override
	public void load() {
		playerCommand("warp", "set <name>", (player, args) -> {
			String name = args.text("name").toLowerCase();
			if (!name.matches("\\w+")) {
				send(player, "<red>A name can only have letters and numbers in it.");
				return;
			}
			vars.set("warps." + name, player.getLocation());
			send(player, "<green>Everyone can use /warp " + name + " now.");
		}).permission("warps.set");

		command("warp", "delete <name>", (sender, args) -> {
			String name = args.text("name").toLowerCase();
			if (!isWarp(name)) {
				send(sender, "<red>There's no warp with that name.");
				return;
			}
			vars.delete("warps." + name);
			send(sender, "<green>Deleted.");
		}).permission("warps.set").tabComplete((sender, args) -> vars.keys("warps"));

		playerCommand("warp", "[name]", (player, args) -> {
			String warp = args.text("name", "").toLowerCase();
			if (isWarp(warp)) {
				player.teleportAsync(vars.getLocation("warps." + warp));
				return;
			}
			send(player, "<gold>Warps <gray>(click on one)");
			for (String name : vars.keys("warps")) {
				send(player, "<gray>- <yellow><click:run_command:'/warp " + name + "'>" + name);
			}
		}).tabComplete((sender, args) -> vars.keys("warps"));
	}

	private boolean isWarp(String name) {
		return vars.keys("warps").contains(name);
	}
}
```

## Spawn.java

<!-- search: spawn setspawn respawn delay move teleport first join -->

`/spawn`, for whoever stands still for a moment. New players start there, and everyone without a bed respawns there.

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
			standStill(player, seconds(3), user -> user.teleportAsync(spawn));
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
		playerCommand("tpa", "<player>", (player, args) -> {
			Player to = args.player("player");
			if (to == player) {
				send(player, "<red>You're already there.");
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
		Location place = world.getSpawnLocation()
				.add(random(-DISTANCE, DISTANCE), 0, random(-DISTANCE, DISTANCE));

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

<!-- search: economy balance pay baltop coins cash currency placeholder -->

`/balance`, `/pay`, `/baltop` and `/givemoney`. New players start with $100, and a monster gives $5. Other plugins can show it with `%script_money%`. You don't need this one when your server has a [plugin for money](players.md#money).

```java
public class Money extends Script {
	private final int start = setting("start", 100, "What new players get");
	private final int monster = setting("monster", 5, "What you get for a monster");

	@Override
	public void load() {
		placeholder("money", player -> money(player));

		on(PlayerJoinEvent.class, event -> {
			if (!event.getPlayer().hasPlayedBefore()) money(event.getPlayer()).add(start);
		});

		on(EntityDeathEvent.class, event -> {
			Player killer = event.getEntity().getKiller();
			if (killer == null || !(event.getEntity() instanceof Monster)) return;
			money(killer).add(monster);
			actionBar(killer, "<gold>+" + money(monster));
		});

		playerCommand("balance", (player, args) -> {
			send(player, "<gray>You have <gold>" + money(player));
		}).aliases("bal", "money");

		playerCommand("pay", "<player> <amount>", (player, args) -> {
			Player to = args.player("player");
			int amount = args.number("amount");
			if (!money(player).pay(to, amount)) {
				send(player, "<red>You only have " + money(player) + ".");
				return;
			}
			send(player, "<green>You gave " + to.getName() + " " + money(amount) + ".");
			send(to, "<green>" + player.getName() + " gave you " + money(amount) + ".");
		});

		command("givemoney", "<player> <amount>", (sender, args) -> {
			Player to = args.player("player");
			money(to).add(args.number("amount"));
			send(sender, "<green>" + to.getName() + " has " + money(to) + " now.");
		}).permission("money.give");

		command("baltop", (sender, args) -> {
			send(sender, "<gold>The richest players:");
			for (TopPlayer top : vars.top("money", 10)) {
				send(sender, "<gray>" + top.place() + ". <white>" + top.name() + " <gray>" + money(top.value()));
			}
		});
	}
}
```

## Shop.java

<!-- search: shop buy gui menu price sell chest inventory -->

A menu where players buy things for their [money](players.md#money).

```java
public class Shop extends Script {
	private record Offer(Material item, int amount, int price) {}

	private final List<Offer> offers = List.of(
			new Offer(Material.BREAD, 16, 20),
			new Offer(Material.TORCH, 32, 10),
			new Offer(Material.DIAMOND, 1, 250));

	@Override
	public void load() {
		Menu shop = menu("<dark_green>Shop", 1);
		for (int slot = 0; slot < offers.size(); slot++) {
			Offer offer = offers.get(slot);
			ItemStack icon = item(offer.item(), "<gold>" + money(offer.price()), "<gray>Click to buy it");
			icon.setAmount(offer.amount());
			shop.button(slot, icon, player -> buy(player, offer));
		}
		playerCommand("shop", (player, args) -> shop.open(player));
	}

	private void buy(Player player, Offer offer) {
		if (!money(player).take(offer.price())) {
			send(player, "<red>You don't have " + money(offer.price()) + ".");
			return;
		}
		player.give(ItemStack.of(offer.item(), offer.amount()));
		send(player, "<green>Here you go! You have " + money(player) + " left.");
	}
}
```

## Kit.java

<!-- search: kit daily reward cooldown day starter items -->

`/kit` gives some items, once a day. With `/resetkit` an admin can let someone have them again.

```java
public class Kit extends Script {
	@Override
	public void load() {
		playerCommand("kit", (player, args) -> {
			player.give(
					ItemStack.of(Material.IRON_SWORD),
					ItemStack.of(Material.BREAD, 16),
					ItemStack.of(Material.TORCH, 32));
			send(player, "<green>Have fun!");
		}).cooldown(hours(24));

		command("resetkit", "<player>", (sender, args) -> {
			resetCooldown("kit", args.player("player"));
			send(sender, "<green>" + args.text("player") + " can use /kit again.");
		}).permission("kit.reset");
	}
}
```

## Daily.java

<!-- search: daily reward login streak days in a row bonus diamond localdate -->

`/daily` gives diamonds once a day, and one more for each day in a row. Whoever joins sees when it's ready.

```java
public class Daily extends Script {
	private final int most = setting("most", 7, "It doesn't get more diamonds than this");

	@Override
	public void load() {
		playerCommand("daily", (player, args) -> {
			if (!isReady(player)) {
				send(player, "<red>You had it today. Come back tomorrow!");
				return;
			}
			PlayerVariables own = vars.of(player);
			LocalDate yesterday = LocalDate.now().minusDays(1);
			boolean inARow = yesterday.equals(own.get("daily", LocalDate.class));
			int days = inARow ? own.getInt("dailydays") + 1 : 1;
			own.set("dailydays", days);
			own.set("daily", LocalDate.now());

			int diamonds = Math.min(days, most);
			player.give(ItemStack.of(Material.DIAMOND, diamonds));
			send(player, "<green>Day " + days + "! Diamonds for you: " + diamonds);
		});

		on(PlayerJoinEvent.class, event -> {
			if (!isReady(event.getPlayer())) return;
			send(event.getPlayer(), "<gold>Your daily reward is ready. "
					+ "<yellow><click:run_command:'/daily'>[Click here]");
		});
	}

	private boolean isReady(Player player) {
		return !LocalDate.now().equals(vars.of(player).get("daily", LocalDate.class));
	}
}
```

## Crate.java

<!-- search: crate key loot box lootbox prize random chance spin animation gamble chest open vote -->

A box with a random prize. Look at a block and use `/crate set`, and `/crate key` gives someone a key for it. What's in there and how often it comes is in the [settings](script.md#settings).

```java
public class Crate extends Script {
	private final Map<String, Integer> prizes = setting("prizes",
			Map.of("bread 16", 60, "golden_apple 2", 30, "diamond 3", 10),
			"Items like in /give, and how often they come");

	@Override
	public void load() {
		for (String prize : prizes.keySet()) item(prize); // Says it now when one isn't right

		ScriptItem key = customItem("cratekey", item(Material.TRIPWIRE_HOOK, "<gold>Crate key"));
		key.onRightClick((player, event) -> {
			if (event.getClickedBlock() == null || !isCrate(event.getClickedBlock())) {
				actionBar(player, "<gray>Click on a crate with it.");
				return;
			}
			event.getItem().subtract();
			open(player);
		});

		// Without a key it stays closed, and nobody can take it away
		on(PlayerInteractEvent.class, event -> {
			if (event.getAction() != Action.RIGHT_CLICK_BLOCK || key.is(event.getItem())) return;
			if (!isCrate(event.getClickedBlock())) return;
			event.setCancelled(true);
			if (event.getHand() == EquipmentSlot.HAND) actionBar(event.getPlayer(), "<red>You need a key.");
		});
		on(BlockBreakEvent.class, event -> {
			if (!isCrate(event.getBlock()) || event.getPlayer().hasPermission("crate.admin")) return;
			event.setCancelled(true);
		});

		playerCommand("crate", "set", (player, args) -> {
			Block block = player.getTargetBlockExact(5);
			if (block == null) {
				send(player, "<red>Look at a block first.");
				return;
			}
			vars.of(block).set("crate", true);
			send(player, "<green>That's a crate now.");
		}).permission("crate.admin");

		command("crate", "key <player> [amount:1..64]", (sender, args) -> {
			args.player("player").give(key.item().asQuantity(args.number("amount", 1)));
			send(sender, "<green>Done.");
		}).permission("crate.admin");
	}

	private boolean isCrate(Block block) {
		return vars.of(block).getBoolean("crate");
	}

	private void open(Player player) {
		ItemStack prize = item(random(prizes));
		Menu menu = menu("<gold>What will it be?", 3).fill(Material.BLACK_STAINED_GLASS_PANE);
		menu.open(player);

		Task spinning = steps(player, () -> {
			for (int i = 1; i <= 12; i++) { // Slower and slower
				menu.item(13, item(random(prizes)));
				sound(player, Sound.BLOCK_NOTE_BLOCK_HAT);
				pause(i);
			}
			menu.item(13, prize);
			sound(player, Sound.ENTITY_PLAYER_LEVELUP);
			pause(seconds(2));
			player.closeInventory();
		});

		// They also get it when they close the menu too early
		menu.onClose(user -> {
			spinning.cancel();
			user.give(prize);
		});
	}
}
```

## Backpack.java

<!-- search: backpack bag storage chest item craft recipe portable inventory -->

A backpack to craft: 7 leather around a chest, with a string on top. Every one has its own things in it, and whoever has it can open it.

```java
public class Backpack extends Script {
	private final int rows = setting("rows", 3, "How much fits into one: 1 to 6 rows");

	@Override
	public void load() {
		ItemStack look = item(Material.CHEST, "<gold>Backpack", "<gray>Right click to open it");
		// Each one has its own things, so they can't be on one pile
		look.editMeta(meta -> meta.setMaxStackSize(1));
		ScriptItem backpack = customItem("backpack", look);

		backpack.onRightClick((player, event) -> {
			AnyVariables own = vars.of(event.getItem());
			if (!own.has("number")) own.set("number", vars.add("backpacks.count", 1));

			storage("backpacks." + own.getLong("number"), "<gold>Backpack", rows)
					.accepts(item -> !backpack.is(item)) // It could end up in itself
					.open(player);
		});

		recipe(backpack.item(), "LSL", "LCL", "LLL")
				.with('L', Material.LEATHER)
				.with('S', Material.STRING)
				.with('C', Material.CHEST);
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
		playerCommand("msg", "<player> <message...>", (player, args) -> {
			message(player, args.player("player"), args.text("message"));
		}).aliases("tell", "w");

		playerCommand("r", "<message...>", (player, args) -> {
			Player to = vars.of(player).get("reply", Player.class);
			if (to == null) send(player, "<red>There's nobody to answer.");
			else message(player, to, args.text("message"));
		}).aliases("reply");
	}

	private void message(Player from, Player to, String message) {
		send(from, "<gray>You to " + to.getName() + ": <white>" + escape(message));
		send(to, "<gray>" + from.getName() + " to you: <white>" + escape(message));
		vars.of(to).set("reply", from);
	}
}
```

## Chat.java

<!-- search: chat format prefix rank color message staff renderer -->

Gives messages your own look, with a prefix for some players and colors for those who may use them.

```java
public class Chat extends Script {
	@Override
	public void load() {
		on(AsyncChatEvent.class, event -> {
			Player player = event.getPlayer();
			String written = plain(event.message());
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

## Ranks.java

<!-- search: rank ranks group permission prefix admin moderator helper vip luckperms chat name tag tab list setrank promote -->

Ranks with a prefix and permissions. They show above the head, in the chat and in the list of players, where the highest ones are on top. Write your own ranks in the [settings](script.md#settings), and give them with `/setrank`.

```java
public class Ranks extends Script {
	private record Rank(String name, String prefix, List<String> permissions) {}

	private final List<Rank> ranks = setting("ranks", List.of(
			new Rank("admin", "<red>[Admin] <white>", List.of("minecraft.command", "script.admin")),
			new Rank("helper", "<green>[Helper] <white>", List.of("minecraft.command.kick")),
			new Rank("player", "<gray>", List.of())),
			"The highest one is first. The last one is for everyone who has no other.");

	@Override
	public void load() {
		players().forEach(this::show);
		on(PlayerJoinEvent.class, event -> show(event.getPlayer()));

		String names = String.join("|", ranks.stream().map(Rank::name).toList());
		command("setrank", "<who:offlineplayer> <rank:" + names + ">", (sender, args) -> {
			OfflinePlayer who = args.offlinePlayer("who");
			vars.of(who).set("rank", args.text("rank"));
			if (who.getPlayer() != null) show(who.getPlayer());
			send(sender, "<green>" + who.getName() + " is now: " + args.text("rank"));
		}).permission("ranks.set");

		on(AsyncChatEvent.class, event -> {
			Player player = event.getPlayer();
			Component name = text(rank(player).prefix() + player.getName() + "<gray>: ");
			event.renderer((source, displayName, message, viewer) -> name.append(message.colorIfAbsent(NamedTextColor.WHITE)));
		});
	}

	private Rank rank(Player player) {
		String name = vars.of(player).getString("rank");
		for (Rank rank : ranks) {
			if (rank.name().equals(name)) return rank;
		}
		return ranks.getLast();
	}

	private void show(Player player) {
		Rank rank = rank(player);
		nameTag(player, rank.prefix() + "<name>");
		permissions(player, rank.permissions());
		player.setPlayerListOrder(ranks.size() - ranks.indexOf(rank));
	}
}
```

## Join.java

<!-- search: join quit leave message welcome motd first time new player number title -->

Your own messages when someone comes or leaves, and a big one for new players. Change them in the [settings](script.md#settings).

```java
public class Join extends Script {
	private final String join = setting("join", "<green>+ <white>{player}");
	private final String quit = setting("quit", "<red>- <white>{player}");
	private final String first = setting("first",
			"<gold>Welcome, <yellow>{player}<gold>! You're number {number} here.",
			"For someone who wasn't here before");

	@Override
	public void load() {
		on(PlayerJoinEvent.class, event -> {
			Player player = event.getPlayer();
			String message = join;
			if (!player.hasPlayedBefore()) {
				message = first.replace("{number}", "" + vars.add("joined", 1));
				title(player, "<gold>Welcome!", "<gray>Have fun, " + player.getName());
			}
			event.joinMessage(text(message.replace("{player}", player.getName())));
		});

		on(PlayerQuitEvent.class, event -> {
			event.quitMessage(text(quit.replace("{player}", event.getPlayer().getName())));
		});
	}
}
```

## Tips.java

<!-- search: announcer announcement broadcast automatic message tips interval every minutes -->

Writes a tip in the chat every 10 minutes, one after the other. The tips and the time are in the [settings](script.md#settings).

```java
public class Tips extends Script {
	private final long time = ticks(setting("time", "10m", "How long it takes until the next one"));
	private final List<String> tips = setting("tips", List.of(
			"With <white>/home set<yellow> you can come back here later.",
			"There are diamonds for you every day: <white>/daily"));
	private int next;

	@Override
	public void load() {
		every(time, () -> {
			if (tips.isEmpty()) return;
			broadcast("<gold>Tip: <yellow>" + tips.get(next));
			next = (next + 1) % tips.size();
		});
	}
}
```

## Afk.java

<!-- search: afk away idle inactive not moving tab list name -->

Whoever does nothing for 5 minutes is away. Everyone sees that in the chat and in the player list.

```java
public class Afk extends Script {
	private final long time = ticks(setting("time", "5m", "How long someone has to do nothing"));
	private final Set<Player> away = new HashSet<>();

	@Override
	public void load() {
		every(seconds(1), () -> {
			for (Player player : players()) {
				boolean isAway = player.getIdleDuration().toMillis() / 50 >= time;
				if (isAway && away.add(player)) {
					broadcast("<gray>" + player.getName() + " is away.");
					player.playerListName(text("<gray>" + player.getName() + " (away)"));
				} else if (!isAway && away.remove(player)) {
					broadcast("<gray>" + player.getName() + " is back.");
					player.playerListName(null);
				}
			}
		});
		on(PlayerQuitEvent.class, event -> away.remove(event.getPlayer()));
	}

	@Override
	public void unload() {
		for (Player player : away) player.playerListName(null);
	}
}
```

## Mute.java

<!-- search: mute unmute silence chat ban staff moderation time reason -->

`/mute Steve 10m spam` and `/unmute`. It also works for players who are gone already.

```java
public class Mute extends Script {
	private record Muted(Instant until, String reason) {}

	private final List<String> commands = setting("commands", List.of("msg", "tell", "w", "r", "me"),
			"They can't use these either");

	@Override
	public void load() {
		command("mute", "<player:offlineplayer> <time> [reason...]", (sender, args) -> {
			OfflinePlayer player = args.offlinePlayer("player");
			long time = args.time("time");
			Instant until = Instant.now().plusMillis(time * 50); // A tick has 50 milliseconds
			vars.of(player).set("muted", new Muted(until, args.text("reason", "no reason")));
			send(sender, "<green>" + player.getName() + " can't talk for " + timeText(time) + ".");
		}).permission("mute.use");

		command("unmute", "<player:offlineplayer>", (sender, args) -> {
			OfflinePlayer player = args.offlinePlayer("player");
			vars.of(player).delete("muted");
			send(sender, "<green>" + player.getName() + " can talk again.");
		}).permission("mute.use");

		on(AsyncChatEvent.class, event -> {
			if (isMuted(event.getPlayer())) event.setCancelled(true);
		});
		on(PlayerCommandPreprocessEvent.class, event -> {
			String name = event.getMessage().substring(1).split(" ")[0].toLowerCase();
			if (commands.contains(name) && isMuted(event.getPlayer())) event.setCancelled(true);
		});
	}

	/** Also tells them how long it still takes. */
	private boolean isMuted(Player player) {
		Muted muted = vars.of(player).get("muted", Muted.class);
		if (muted == null) return false;
		long left = Duration.between(Instant.now(), muted.until()).toMillis() / 50;
		if (left <= 0) return false;
		send(player, "<red>You can't talk for " + timeText(left) + ": " + escape(muted.reason()));
		return true;
	}
}
```

## Report.java

<!-- search: report player cheater hacker staff form dialog discord webhook moderation -->

`/report Steve` opens a window to say what's wrong. The staff sees it, and your channel on Discord too if you put its [webhook](server.md#discord) in the settings.

```java
public class Report extends Script {
	private final String webhook = setting("webhook", "", "The address of a webhook on Discord");

	@Override
	public void load() {
		playerCommand("report", "<player:offlineplayer>", (player, args) -> {
			String who = args.offlinePlayer("player").getName();
			form("<red>Report " + who)
					.choice("what", "What did they do?", "Cheating", "Bad words", "Something else")
					.longText("more", "Tell us more")
					.button("<green>Send", (user, answers) -> report(user, who, answers))
					.button("Cancel", user -> {})
					.open(player);
		}).cooldown(minutes(1));
	}

	private void report(Player from, String who, Answers answers) {
		String what = answers.text("what") + ". " + answers.text("more");
		send(from, "<green>Thanks! We'll have a look.");
		log(from.getName() + " reports " + who + ": " + what);
		for (Player staff : players()) {
			if (!staff.hasPermission("report.see")) continue;
			send(staff, "<red>" + from.getName() + " reports " + who + ": <white>" + escape(what));
		}
		if (!webhook.isEmpty()) discord(webhook, from, "**" + who + "**: " + what);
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

## Claims.java

<!-- search: claim land chunk protect grief towny lands factions trust friend unclaim build border -->

`/claim` makes the piece of land where you stand yours, 16 by 16 blocks. Then nobody else can build, open chests or hurt animals there, except the friends you `/trust`.

```java
public class Claims extends Script {
	private final int most = setting("most", 9, "How many pieces of land someone can have");

	@Override
	public void load() {
		playerCommand("claim", (player, args) -> {
			OfflinePlayer owner = owner(player.getChunk());
			if (owner != null) {
				send(player, "<red>This is the land of " + owner.getName() + ".");
				return;
			}
			if (vars.of(player).getInt("claims") >= most) {
				send(player, "<red>You can't have more than " + most + ".");
				return;
			}
			vars.of(player.getChunk()).set("owner", player);
			vars.of(player).add("claims", 1);
			send(player, "<green>It's yours now.");
			showEdges(player);
		});

		playerCommand("unclaim", (player, args) -> {
			if (!player.equals(owner(player.getChunk()))) {
				send(player, "<red>This isn't your land.");
				return;
			}
			vars.of(player.getChunk()).delete("owner");
			vars.of(player).add("claims", -1);
			send(player, "<yellow>Everyone can build here again.");
		});

		// The second time takes it back
		playerCommand("trust", "<player:offlineplayer>", (player, args) -> {
			OfflinePlayer friend = args.offlinePlayer("player");
			List<UUID> friends = vars.of(player).getList("friends", UUID.class);
			boolean isNew = !friends.remove(friend.getUniqueId());
			if (isNew) friends.add(friend.getUniqueId());
			vars.of(player).set("friends", friends);
			send(player, "<yellow>" + friend.getName() + (isNew ? " can" : " can't") + " build on your land now.");
		});

		on(BlockBreakEvent.class, event -> protect(event, event.getPlayer(), event.getBlock()));
		on(BlockPlaceEvent.class, event -> protect(event, event.getPlayer(), event.getBlock()));
		on(PlayerBucketEmptyEvent.class, event -> protect(event, event.getPlayer(), event.getBlock()));
		on(PlayerBucketFillEvent.class, event -> protect(event, event.getPlayer(), event.getBlock()));
		on(PlayerInteractEvent.class, event -> { // Chests, doors, buttons
			if (event.getClickedBlock() != null) protect(event, event.getPlayer(), event.getClickedBlock());
		});
		on(EntityDamageByEntityEvent.class, event -> {
			if (event.getEntity() instanceof Animals animal
					&& event.getDamageSource().getCausingEntity() instanceof Player player) {
				protect(event, player, animal.getLocation().getBlock());
			}
		});
		on(EntityExplodeEvent.class, event -> event.blockList().removeIf(this::isOwned));
		on(BlockExplodeEvent.class, event -> event.blockList().removeIf(this::isOwned));
	}

	private void protect(Cancellable event, Player player, Block block) {
		OfflinePlayer owner = owner(block.getChunk());
		if (owner == null || owner.equals(player) || player.hasPermission("claims.all")) return;
		if (vars.of(owner).getList("friends", UUID.class).contains(player.getUniqueId())) return;
		event.setCancelled(true);
		actionBar(player, "<red>This is the land of " + owner.getName() + ".");
	}

	private OfflinePlayer owner(Chunk land) {
		return vars.of(land).get("owner", OfflinePlayer.class);
	}

	private boolean isOwned(Block block) {
		return owner(block.getChunk()) != null;
	}

	private void showEdges(Player player) {
		Chunk land = player.getChunk();
		area(land.getBlock(0, 0, 0).getLocation(), land.getBlock(15, 0, 15).getLocation())
				.fullHeight().outline(player, seconds(10));
	}
}
```

## Creative.java

<!-- search: creative world build plots flat inventory separate gamemode items per world -->

`/creative` brings you to a flat world where you can build in creative mode, and back to where you were. You have other items there, so nobody can bring diamonds home.

```java
public class Creative extends Script {
	private final World building = flatWorld("creative");

	@Override
	public void load() {
		building.setTime(6000);
		building.setGameRule(GameRules.ADVANCE_TIME, false);
		building.setGameRule(GameRules.SPAWN_MOBS, false);

		playerCommand("creative", (player, args) -> {
			if (player.getWorld().equals(building)) {
				player.teleport(vars.of(player).getLocation("survival", world("world").getSpawnLocation()));
			} else {
				vars.of(player).set("survival", player.getLocation());
				player.teleport(building.getSpawnLocation());
			}
		});

		on(PlayerChangedWorldEvent.class, event -> {
			Player player = event.getPlayer();
			if (player.getWorld().equals(building)) {
				swapItems(player, "survival", "creative");
				player.setGameMode(GameMode.CREATIVE);
			} else if (event.getFrom().equals(building)) {
				swapItems(player, "creative", "survival");
				player.setGameMode(GameMode.SURVIVAL);
			}
		});

		// Ender chests are the same everywhere
		on(InventoryOpenEvent.class, event -> {
			if (event.getInventory().getType() != InventoryType.ENDER_CHEST) return;
			if (event.getPlayer().getWorld().equals(building)) event.setCancelled(true);
		});
	}

	private void swapItems(Player player, String old, String next) {
		vars.of(player).set("items." + old, player.getInventory().getContents());
		ItemStack[] items = vars.of(player).get("items." + next, ItemStack[].class);
		player.getInventory().setContents(items == null ? new ItemStack[0] : items);
	}
}
```

## Combat.java

<!-- search: combat log combatlog tag pvp fight logout leave quit kill commands teleport timer -->

Whoever fights with another player can't use commands for 15 seconds, and dies when they leave the server.

```java
public class Combat extends Script {
	private final long time = ticks(setting("time", "15s", "How long a fight goes on after the last hit"));

	/** Who's in a fight, and in which tick it ends. */
	private final Map<Player, Long> fighting = new HashMap<>();

	@Override
	public void load() {
		on(EntityDamageByEntityEvent.class, EventPriority.MONITOR, event -> {
			if (event.isCancelled() || !(event.getEntity() instanceof Player player)) return;
			// For an arrow, this is who shot it
			if (!(event.getDamageSource().getCausingEntity() instanceof Player attacker)) return;
			if (attacker.equals(player)) return;
			fighting.put(player, Bukkit.getCurrentTick() + time);
			fighting.put(attacker, Bukkit.getCurrentTick() + time);
		});

		every(ticks(10), () -> fighting.entrySet().removeIf(fight -> {
			long left = fight.getValue() - Bukkit.getCurrentTick();
			actionBar(fight.getKey(), left > 0 ? "<red>You're in a fight: " + timeText(left) : "<green>You're safe.");
			return left <= 0;
		}));

		on(PlayerCommandPreprocessEvent.class, event -> {
			if (!fighting.containsKey(event.getPlayer())) return;
			event.setCancelled(true);
			send(event.getPlayer(), "<red>Not while you're in a fight!");
		});

		on(PlayerDeathEvent.class, event -> fighting.remove(event.getPlayer()));
		on(PlayerQuitEvent.class, event -> {
			// A kick or a bad connection isn't their fault
			boolean ranAway = event.getReason() == PlayerQuitEvent.QuitReason.DISCONNECTED;
			if (fighting.remove(event.getPlayer()) != null && ranAway) event.getPlayer().setHealth(0);
		});
	}
}
```

## Sidebar.java

<!-- search: scoreboard sidebar board lines objective score kills ping toggle -->

A list on the right side of the screen that keeps itself up to date. `/sidebar` turns it off and on, for everyone on their own.

```java
public class Sidebar extends Script {
	@Override
	public void load() {
		every(seconds(1), () -> players().forEach(this::update));

		playerCommand("sidebar", (player, args) -> {
			boolean off = !vars.of(player).getBoolean("sidebaroff");
			vars.of(player).set("sidebaroff", off);
			if (off) hideSidebar(player);
			else update(player);
		});
	}

	private void update(Player player) {
		if (vars.of(player).getBoolean("sidebaroff")) return;
		sidebar(player, "<gold><bold>My server",
				"<gray>Hi <white>" + player.getName(),
				"",
				"<gray>Online: <green>" + players().size(),
				"<gray>Kills: <green>" + player.getStatistic(Statistic.MOB_KILLS),
				"<gray>Ping: <green>" + player.getPing() + " ms");
	}
}
```

## EventTimer.java

<!-- search: bossbar boss bar timer countdown restart event progress -->

`/timer 10m Restart` shows everyone a bar that runs out in 10 minutes.

```java
public class EventTimer extends Script {
	private Task task;

	@Override
	public void load() {
		command("timer", "<time> <what...>", (sender, args) -> {
			start(args.time("time"), escape(args.text("what")));
		}).permission("timer.start");
	}

	private void start(long length, String what) {
		if (task != null) task.cancel();
		long end = System.currentTimeMillis() + length * 50; // A tick has 50 milliseconds
		task = every(ticks(5), timer -> {
			long left = end - System.currentTimeMillis();
			if (left <= 0) {
				timer.cancel();
				players().forEach(this::hideBossBar);
				broadcast("<gold>" + what + "!");
				return;
			}
			String clock = String.format("%d:%02d", left / 60000, left / 1000 % 60);
			for (Player player : players()) {
				bossBar(player, "<yellow>" + what + " <white>" + clock,
						left / (length * 50.0), BossBar.Color.YELLOW);
			}
		});
	}
}
```

## Holograms.java

<!-- search: hologram floating text holo create line move delete textdisplay decentholograms -->

Text in the air that you make with commands: `/holo create rules <gold>Be nice!`, and then `/holo add`, `/holo move` and `/holo delete`.

```java
public class Holograms extends Script {
	private record Saved(Location place, List<String> lines) {}

	private final Map<String, Hologram> shown = new HashMap<>();

	@Override
	public void load() {
		vars.keys("holograms").forEach(this::show);

		playerCommand("holo", "create <name> <text...>", (player, args) -> {
			String name = args.text("name").replaceAll("\\W", "_");
			save(name, player.getEyeLocation(), List.of(args.text("text")));
		}).permission("holo.use");

		playerCommand("holo", "add <name> <text...>", (player, args) -> {
			Saved old = find(player, args.text("name"));
			if (old == null) return;
			List<String> lines = new ArrayList<>(old.lines());
			lines.add(args.text("text"));
			save(args.text("name"), old.place(), lines);
		}).permission("holo.use").tabComplete(this::suggest);

		playerCommand("holo", "move <name>", (player, args) -> {
			Saved old = find(player, args.text("name"));
			if (old != null) save(args.text("name"), player.getEyeLocation(), old.lines());
		}).permission("holo.use").tabComplete(this::suggest);

		playerCommand("holo", "delete <name>", (player, args) -> {
			if (find(player, args.text("name")) == null) return;
			vars.delete("holograms." + args.text("name"));
			shown.remove(args.text("name")).remove();
		}).permission("holo.use").tabComplete(this::suggest);
	}

	private void save(String name, Location place, List<String> lines) {
		vars.set("holograms." + name, new Saved(place, lines));
		show(name);
	}

	private void show(String name) {
		Hologram old = shown.remove(name);
		if (old != null) old.remove();
		Saved saved = vars.get("holograms." + name, Saved.class);
		shown.put(name, hologram(saved.place(), saved.lines()));
	}

	/** Null when there's none with this name. */
	private Saved find(Player player, String name) {
		if (shown.containsKey(name)) return vars.get("holograms." + name, Saved.class);
		send(player, "<red>There's no hologram with that name.");
		return null;
	}

	private List<String> suggest(CommandSender sender, String[] args) {
		return args.length == 2 ? vars.keys("holograms") : List.of();
	}
}
```

## AutoRestart.java

<!-- search: restart reboot automatic daily shutdown stop countdown warning schedule night -->

Stops the server every night, and warns the players before that. Most hosts start it again by themselves.

```java
public class AutoRestart extends Script {
	private final String time = setting("time", "04:00", "When it starts to count down");

	@Override
	public void load() {
		everyDay(time, () -> steps(this::countDown));
	}

	private void countDown() {
		int[] warnings = {300, 60, 30, 10, 5, 4, 3, 2, 1};
		for (int i = 0; i < warnings.length; i++) {
			broadcast("<red>The server restarts in " + timeText(seconds(warnings[i])) + ".");
			int next = i + 1 < warnings.length ? warnings[i + 1] : 0;
			pause(seconds(warnings[i] - next));
		}
		for (Player player : players()) player.kick(text("<yellow>We're back in a minute!"));
		Bukkit.shutdown();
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
				actionBar(player, "<yellow>" + format(time));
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
		long best = vars.of(player).getLong("parkour", Long.MAX_VALUE);
		if (time < best) {
			vars.of(player).set("parkour", time);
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

## Hill.java

<!-- search: koth king of the hill event minigame points area boss bar pvp winner capture -->

King of the hill. An admin stands in the middle of the hill and uses `/hill start`. Whoever is alone up there gets a point every second, and the first one with 60 wins.

```java
public class Hill extends Script {
	private final int goal = setting("goal", 60, "How many points you need to win");
	private final String prize = setting("prize", "diamond 5", "An item like in /give");

	private final Map<Player, Integer> points = new HashMap<>();
	private Task game;

	@Override
	public void load() {
		playerCommand("hill", "start", (player, args) -> {
			start(player.getLocation().getBlock());
		}).permission("hill.start");

		command("hill", "stop", (sender, args) -> stop()).permission("hill.start");
	}

	private void start(Block middle) {
		stop();
		Area hill = area(middle.getRelative(-3, -2, -3).getLocation(), middle.getRelative(3, 4, 3).getLocation());
		broadcast("<gold>King of the hill! <yellow>It's at " + middle.getX() + " " + middle.getZ() + ".");

		game = every(seconds(1), () -> {
			for (Player player : players()) {
				int mine = points.getOrDefault(player, 0);
				bossBar(player, "<gold>Your points: <white>" + mine + " of " + goal,
						(double) mine / goal, BossBar.Color.YELLOW);
				hill.outline(player, seconds(1));
			}
			List<Player> there = hill.players();
			if (there.size() == 1) givePoint(there.getFirst());
		});
	}

	private void givePoint(Player player) {
		if (points.merge(player, 1, Integer::sum) < goal) return;
		broadcast("<gold>" + player.getName() + " is the king of the hill!");
		player.give(item(prize));
		stop();
	}

	private void stop() {
		if (game != null) game.cancel();
		points.clear();
		players().forEach(this::hideBossBar);
	}
}
```

## Spleef.java

<!-- search: spleef minigame game snow arena dig fall last one wins join queue countdown void world -->

The floor is made of snow. Everyone digs it away under the others, and the last one up there wins. `/spleef` is all it needs: it has its own world, and starts when two players want to. The rest is done by [`game`](games.md#rounds).

```java
public class Spleef extends Script {
	private static final int HEIGHT = 100;
	private final int size = setting("size", 8, "How far the floor goes from the middle to each side");
	private final String prize = setting("prize", "diamond 3", "An item like in /give");

	private final World world = emptyWorld("spleef");
	private final Area floor = area(world, -size, HEIGHT, -size, size, HEIGHT, size);
	private final Game game = game("Spleef", 2, 20);
	private boolean canDig;

	@Override
	public void load() {
		playerCommand("spleef", (player, args) -> {
			if (!game.join(player) || game.players().size() > 1) return;
			broadcast("<aqua>" + player.getName() + " wants to play Spleef. "
					+ "<yellow><click:run_command:'/spleef'>[Join]");
		});
		playerCommand("spleef leave", (player, args) -> game.leave(player));

		game.onStart(() -> {
			floor.fill(Material.SNOW_BLOCK);
			for (Player player : game.players()) {
				player.teleport(new Location(world, random(-size, size) + 0.5, HEIGHT + 1, random(-size, size) + 0.5));
			}
			title(game, "<aqua>Get ready!", "Dig with left click");
			pause(seconds(3));
			canDig = true;
		});
		game.onOut(player -> broadcast("<red>" + player.getName() + " is out."));
		game.onWin(player -> {
			broadcast("<gold>" + player.getName() + " wins!");
			player.give(item(prize));
		});
		game.onEnd(() -> canDig = false);

		area(world).peaceful();
		on(PlayerInteractEvent.class, event -> {
			if (!event.getPlayer().getWorld().equals(world)) return;
			// No blocks and no ender pearls, only digging. One hit is enough
			event.setCancelled(true);
			Block block = event.getClickedBlock();
			if (canDig && event.getAction() == Action.LEFT_CLICK_BLOCK && floor.contains(block)) {
				block.setType(Material.AIR);
			}
		});

		// Whoever falls that far is out
		area(world, -100, HEIGHT - 40, -100, 100, HEIGHT - 5, 100).onEnter(player -> game.out(player));
	}
}
```

## Quest.java

<!-- search: quest npc task mission bring collect dialog talk story reward progress villager rpg -->

Bob needs wheat, and gives emeralds for it. Stand where he should be and use `/bob`.

```java
public class Quest extends Script {
	private static final String BOB = "<gold>Bob: <white>";
	private static final ItemStack WHEAT = ItemStack.of(Material.WHEAT);
	private Npc bob;

	@Override
	public void load() {
		Location place = vars.getLocation("bob");
		if (place != null) showBob(place);

		playerCommand("bob", (player, args) -> {
			vars.set("bob", player.getLocation());
			showBob(player.getLocation());
		}).permission("quest.admin");
	}

	private void showBob(Location place) {
		if (bob != null) bob.remove();
		bob = npc(place, "<gold>Bob").skin("Notch").lookAtPlayers().onClick(this::talk);
	}

	private void talk(Player player) {
		// Two fast clicks would start it twice
		if (onCooldown("bob", player, seconds(3))) return;

		PlayerVariables own = vars.of(player);
		switch (own.getString("quest", "new")) {
			case "new" -> steps(player, () -> {
				send(player, BOB + "Oh no! The cows ate all my wheat.");
				pause(seconds(2));
				if (!confirm(player, "Do you want to bring Bob 10 wheat?")) return;
				own.set("quest", "started");
				send(player, BOB + "Thank you! I'll wait here.");
			});
			case "started" -> {
				if (!player.getInventory().containsAtLeast(WHEAT, 10)) {
					send(player, BOB + "I still need 10 wheat.");
					return;
				}
				player.getInventory().removeItem(WHEAT.asQuantity(10));
				player.give(ItemStack.of(Material.EMERALD, 5));
				own.set("quest", "done");
				send(player, BOB + "Now I can bake again! This is for you.");
			}
			default -> send(player, BOB + "Hi " + player.getName() + "! Do you like my bread?");
		}
	}
}
```

## Boss.java

<!-- search: boss giant zombie fight daily event damage top prizes loot jump attack slam minions world boss -->

A giant that comes every evening. It jumps, throws everyone near it into the air, and calls others when it gets weak. Those who hurt it the most get the best prizes. Use `/boss here` once where it should appear, and `/boss now` to try it.

```java
public class Boss extends Script {
	private final String time = setting("time", "20:00", "When it comes, in the time zone of the server");
	private final List<String> prizes = setting("prizes",
			List.of("netherite_ingot", "diamond 5", "golden_apple 3"),
			"The first one is for who did the most damage. They're items like in /give.");

	private ScriptMob<Zombie> giant;

	@Override
	public void load() {
		giant = customMob("giant", Zombie.class, "<dark_green>The Giant", zombie -> zombie.setAdult())
				.health(400)
				.damage(8)
				.size(3)
				.bossBar(BossBar.Color.GREEN)
				.onlyOne()
				.every(seconds(8), zombie -> steps(() -> slam(zombie)))
				.onHealthBelow(50, zombie -> {
					broadcast("<dark_green>The Giant calls for help!");
					for (int i = 0; i < 5; i++) zombie.getWorld().spawn(zombie.getLocation(), Zombie.class);
				})
				.onDeath(this::givePrizes);

		everyDay(time, this::spawn);

		playerCommand("boss", "here", (player, args) -> {
			vars.set("boss", player.getLocation());
			send(player, "<green>The Giant will come here every day at " + time + ".");
		}).permission("boss.admin");

		command("boss", "now", (sender, args) -> spawn()).permission("boss.admin");
	}

	private void spawn() {
		Location place = vars.getLocation("boss");
		if (place == null) {
			log("The Giant doesn't know where to go. Use /boss here first.");
			return;
		}
		giant.spawn(place);
		broadcast("<dark_green><bold>The Giant is here!</bold> <green>It's at "
				+ place.getBlockX() + " " + place.getBlockZ() + ".");
	}

	/** It jumps up, and when it lands, the ground shakes. */
	private void slam(Zombie zombie) {
		zombie.setVelocity(new Vector(0, 1.2, 0));
		pause(ticks(10));
		pauseUntil(() -> zombie.isOnGround() || !zombie.isValid());

		Location ground = zombie.getLocation();
		ground.getWorld().spawnParticle(Particle.EXPLOSION, ground, 10, 3, 0, 3);
		sound(ground, Sound.ENTITY_GENERIC_EXPLODE);
		for (Player player : ground.getNearbyPlayers(8)) {
			player.damage(4, zombie);
			player.setVelocity(new Vector(0, 1, 0));
		}
	}

	private void givePrizes(Zombie zombie) {
		broadcast("<gold>The Giant is dead!");
		int place = 0;
		for (Map.Entry<Player, Double> helper : giant.hurtBy(zombie).entrySet()) {
			Player player = helper.getKey();
			broadcast("<yellow>" + (place + 1) + ". " + player.getName()
					+ " <gray>(" + Math.round(helper.getValue()) + " damage)");
			if (place < prizes.size()) player.give(item(prizes.get(place)));
			place++;
		}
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
