# games

Games that players join, with rounds, teams and prizes.

## rounds

<!-- search: minigame arena match event pvp last man standing one wins join leave queue lobby countdown spectator spectate keep inventory -->

`game` does what every minigame needs. You say what happens in yours. This is all of a sword fight:

```java
public class SwordFight extends Script {
	private final Area arena = area(world("world"), 100, 60, 100, 130, 80, 130);
	// At least 2 players, and at most 8
	private final Game game = game("Sword Fight", 2, 8);

	@Override
	public void load() {
		playerCommand("fight", (player, args) -> game.join(player));
		playerCommand("leave", (player, args) -> game.leave(player));

		game.onStart(() -> {
			for (Player player : game.players()) {
				player.teleport(arena.randomSpot());
				player.give(ItemStack.of(Material.IRON_SWORD), ItemStack.of(Material.BREAD, 5));
			}
		});
		game.onWin(player -> {
			broadcast("<gold>" + player.getName() + " won the sword fight!");
			player.give(ItemStack.of(Material.DIAMOND, 3));
		});

		// Nobody can run away
		arena.onLeave(player -> game.out(player));
	}
}
```

- When 2 players are in, it counts down from 10 seconds. More can join until then.
- When it starts, everything they have is put away: their items, place, health, levels, effects and game mode.
- Who dies or leaves is out, and has everything back at once. Your code can also say it, with `out`.
- The last one in the game wins, or whoever your code says, with `win`. What players get in `onWin`, they keep.
- Then everyone is back where they were, and the next round can begin.

Nothing gets lost when someone leaves the server in the middle of a game, or when the server crashes. They have their things again when they come back.

You can change a few things about a game:

```java
Game game = game("Sword Fight", 2, 8);
// More time to join
game.countdown(seconds(30));
// They wait here, and their things are already put away
game.lobby(new Location(world("world"), 115, 90, 115));
// Who's out can fly around and watch until it's over
game.watchFrom(new Location(world("world"), 115, 75, 115));

game.onOut(player -> {
	send(game, "<gray>" + player.getName() + " is out, " + game.players().size() + " are left.");
});
// Runs after every round, also when nobody won
game.onEnd(() -> log("The game is over"));

command("fight start", (sender, args) -> game.start()).permission("my.fight");
command("fight stop", (sender, args) -> game.end()).permission("my.fight");
```

`send(game, ...)` tells everyone who's in it or watches. `title`, `actionBar` and `sound` work in the same way. What players read when they join is in [`texts.yml`](start.md#your-own-language).

[`scripts/Spleef.java`](scripts.md#spleefjava) is a game with a world of its own. In an arena where blocks break, [`restore`](world.md#blocks-in-an-area) in `onStart` makes it new for each round.

## time limit

<!-- search: timer countdown end over seconds left points score most best race dig -->

The code of `onStart` can wait with [`pause`](time.md#steps). When the game is over before that, it stops there.

```java
public class DigRace extends Script {
	private final Game game = game("Dig Race", 1, 20);
	private final Map<Player, Integer> dug = new HashMap<>();

	@Override
	public void load() {
		playerCommand("digrace", (player, args) -> game.join(player));

		on(BlockBreakEvent.class, event -> {
			Player player = event.getPlayer();
			if (game.isRunning() && game.has(player)) dug.merge(player, 1, Integer::sum);
		});

		game.onStart(() -> {
			dug.clear();
			for (Player player : game.players()) {
				dug.put(player, 0);
				player.give(ItemStack.of(Material.DIAMOND_PICKAXE));
			}
			for (int left = 60; left > 0; left--) {
				actionBar(game, "<yellow>" + left + " seconds left");
				pause(seconds(1));
			}
			game.win(Collections.max(game.players(), Comparator.comparing(dug::get)));
		});
		game.onWin(player -> broadcast("<gold>" + player.getName() + " won with " + dug.get(player) + " blocks!"));
	}
}
```

The code of `onWin` can wait too. Everyone stays there until it's done, and nothing can hurt them any more. So the winner can celebrate for a while:

```java
Game game = game("Race", 2, 10);
game.onWin(player -> {
	title(game, "<gold>" + player.getName(), "<yellow>is the winner!");
	for (int i = 0; i < 5; i++) {
		firework(player.getLocation(), Color.YELLOW, Color.ORANGE);
		pause(seconds(1));
	}
});
```

## teams

<!-- search: team red blue friendly fire capture kills points respawn base bedwars ctf side -->

With `teams`, the players are split each time the game starts. The ones of a team can't hurt each other, and the last team in the game wins. Then `onTeamWin` runs instead of `onWin`.

`game.team("Red")` has those of a team who are still in the game. `game.teamOf(player)` also knows the team of the ones who are out.

In this game nobody is out when they die, because of `onRespawn`. The first team with 10 kills wins.

```java
public class TeamFight extends Script {
	private final Game game = game("Team Fight", 2, 20).teams("Red", "Blue");
	private final Map<String, Location> bases = Map.of(
			"Red", new Location(world("world"), 200, 70, 0),
			"Blue", new Location(world("world"), 260, 70, 0));
	private final Map<String, Integer> kills = new HashMap<>();

	@Override
	public void load() {
		playerCommand("teamfight", (player, args) -> game.join(player));

		game.onStart(() -> {
			kills.clear();
			for (Player player : game.players()) equip(player);
		});
		game.onRespawn(player -> equip(player));

		on(PlayerDeathEvent.class, event -> {
			Player killer = event.getEntity().getKiller();
			if (killer == null || !game.isRunning() || !game.has(killer)) return;
			int points = kills.merge(game.teamOf(killer), 1, Integer::sum);
			if (points == 10) game.win(killer);
		});
		game.onTeamWin(team -> {
			broadcast("<gold>Team " + team + " won!");
			for (Player player : game.team(team)) money(player).add(100);
		});
	}

	private void equip(Player player) {
		String team = game.teamOf(player);
		player.teleport(bases.get(team));
		player.give(ItemStack.of(Material.STONE_SWORD));
		send(player, "<gray>You're in team <white>" + team);
	}
}
```

## put things away

<!-- search: save inventory restore give back keep build mode staff duty creative armor contents clear later putaway -->

What a game does with the things of players, you can do yourself too. `putAway` puts everything away, and then a player is like someone new. `giveBack` brings everything back, also the place where they were.

```java
// A mode for building, with an inventory of its own
playerCommand("build", (player, args) -> {
	if (giveBack(player)) {
		send(player, "<gray>You have your things again.");
		return;
	}
	putAway(player);
	player.setGameMode(GameMode.CREATIVE);
	send(player, "<green>Build something! /build also brings you back.");
}).permission("my.build");
```

`giveBack` is `false` when nothing is put away. When the player leaves, or when the script or the server stops, it happens by itself.
