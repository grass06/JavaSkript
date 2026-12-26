package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Games with rounds that players join. */
class GameTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	private final FakeSender kim = FakeSender.player("Kim");
	private final PutAway.Returning returning = new PutAway.Returning(platform);
	private TestScript script;
	private Game game;

	@AfterEach
	void close() {
		runtime.close();
	}

	/** Spleef for 2 or 3 players, that starts after 3 seconds. */
	private void spleef(Consumer<Game> options) throws Throwable {
		script = start(it -> {
			game = it.game("Spleef", 2, 3).countdown(60);
			game.onStart(() -> heard.add("start " + names()));
			game.onOut(player -> heard.add("out " + player.getName()));
			game.onWin(player -> heard.add("win " + player.getName()));
			game.onEnd(() -> heard.add("end " + names()));
			options.accept(game);
		});
	}

	private List<String> names() {
		return game.players().stream().map(Player::getName).toList();
	}

	private void playWithAll() {
		for (FakeSender one : List.of(steve, alex, kim)) assertTrue(game.join(one.player()));
		platform.tick(60);
		assertTrue(game.isRunning());
	}

	private String things(FakeSender who) {
		return platform.things.getOrDefault(who.player(), "everything");
	}

	private void assertEverythingIsBack() {
		for (FakeSender one : List.of(steve, alex, kim)) assertEquals("everything", things(one));
		assertEquals(List.of(), game.players());
		assertFalse(game.isRunning());
	}

	private void respawn(FakeSender who) {
		who.dead = false;
		PlayerPostRespawnEvent event = new PlayerPostRespawnEvent(who.player(), who.place, false, false, false, PlayerRespawnEvent.RespawnReason.DEATH);
		returning.onRespawn(event);
		platform.fire(event);
	}

	private void die(FakeSender who) {
		who.dead = true;
		platform.fire(who.death());
	}

	@Test
	void itStartsWhenEnoughAreThere() throws Throwable {
		spleef(_ -> {});
		assertTrue(game.join(steve.player()));
		platform.tick(100);
		assertEquals(List.of(), steve.shown);
		assertTrue(game.join(alex.player()));
		assertEquals(List.of("Steve is in Spleef (1/3).", "Alex is in Spleef (2/3)."), steve.messages());
		assertEquals(List.of("Alex is in Spleef (2/3)."), alex.messages());
		assertEquals("action bar Spleef starts in 3 seconds.", alex.shown.getFirst());
		platform.tick(59);
		assertEquals(List.of("action bar Spleef starts in 3 seconds.", "action bar Spleef starts in 2 seconds.", "action bar Spleef starts in 1 second."),
				alex.shown.stream().filter(text -> text.startsWith("action bar")).toList());
		assertEquals(3, alex.shown.stream().filter(text -> text.startsWith("sound")).count());
		assertFalse(game.isRunning());
		assertEquals("everything", things(steve));
		platform.tick(1);
		assertTrue(game.isRunning());
		assertTrue(game.has(steve.player()));
		assertFalse(game.has(kim.player()));
		assertEquals(List.of("start [Steve, Alex]"), heard);
		assertEquals("nothing", things(steve));
		assertEquals("nothing", things(alex));
	}

	@Test
	void itWaitsAgainWhenTooFewAreLeft() throws Throwable {
		spleef(_ -> {});
		game.join(steve.player());
		game.join(alex.player());
		platform.tick(30);
		assertTrue(game.leave(alex.player()));
		assertFalse(game.leave(alex.player()));
		assertEquals(List.of("Steve is in Spleef (1/3).", "Alex is in Spleef (2/3).", "Alex left Spleef (1/3).",
				"There aren't enough players for Spleef any more."), steve.messages());
		platform.tick(200);
		assertEquals(List.of(), heard);
		game.join(kim.player());
		platform.tick(59);
		assertEquals(List.of(), heard);
		platform.tick(1);
		assertEquals(List.of("start [Steve, Kim]"), heard);
	}

	@Test
	void theLastOneWins() throws Throwable {
		spleef(_ -> {});
		playWithAll();
		game.out(alex.player());
		assertEquals(List.of("start [Steve, Alex, Kim]", "out Alex"), heard);
		assertEquals("everything", things(alex));
		assertEquals("nothing", things(steve));
		game.out(alex.player());
		game.out(steve.player());
		assertEquals(List.of("start [Steve, Alex, Kim]", "out Alex", "out Steve", "win Kim", "end [Kim]"), heard);
		assertEverythingIsBack();
		assertTrue(game.join(steve.player()));
		assertEquals(List.of(steve.player()), game.players());
	}

	@Test
	void someoneCanWinEarlier() throws Throwable {
		spleef(_ -> {});
		game.win(steve.player());
		playWithAll();
		game.win(FakeSender.player("Someone").player());
		game.win(alex.player());
		game.win(steve.player());
		assertEquals(List.of("start [Steve, Alex, Kim]", "win Alex", "end [Steve, Alex, Kim]"), heard);
		assertEverythingIsBack();
	}

	@Test
	void whoCantJoinReadsWhy() throws Throwable {
		spleef(it -> {});
		Game other = script.game("Race", 1, 5);
		playWithAll();
		steve.received.clear();
		assertFalse(game.join(steve.player()));
		assertFalse(other.join(steve.player()));
		assertEquals(List.of("You're in Spleef already.", "You're in Spleef already."), steve.messages());
		FakeSender late = FakeSender.player("Late");
		assertFalse(game.join(late.player()));
		game.end();
		for (FakeSender one : List.of(steve, alex, kim)) game.join(one.player());
		assertFalse(game.join(late.player()));
		assertEquals(List.of("Spleef is running already. Wait until it's over.", "Spleef is full."), late.messages());
		assertTrue(other.join(late.player()));
		FakeSender gone = FakeSender.player("Gone");
		gone.online = false;
		assertFalse(other.join(gone.player()));
	}

	@Test
	void inALobbyTheyHaveNothing() throws Throwable {
		spleef(it -> it.lobby(new Location(null, 5, 5, 5)));
		game.join(steve.player());
		assertEquals("nothing", things(steve));
		assertEquals(5, steve.place.getX());
		game.leave(steve.player());
		assertEquals("everything", things(steve));
	}

	@Test
	void theStartCanWaitAndEndsWithTheGame() throws Throwable {
		spleef(it -> it.onStart(() -> {
			heard.add("3");
			script.pause(20);
			heard.add("go");
			script.pause(100);
			heard.add("time's up");
			it.end();
			script.pause(1);
			heard.add("never");
		}));
		playWithAll();
		platform.tick(20);
		assertEquals(List.of("3", "go"), heard);
		game.out(alex.player());
		game.out(kim.player());
		platform.tick(200);
		assertEquals(List.of("3", "go", "out Alex", "out Kim", "win Steve", "end [Steve]"), heard);

		heard.clear();
		playWithAll();
		platform.tick(200);
		assertEquals(List.of("3", "go", "time's up", "end [Steve, Alex, Kim]"), heard);
		assertEverythingIsBack();
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void theWinnerCanCelebrate() throws Throwable {
		spleef(it -> it.onWin(player -> {
			heard.add("hooray " + player.getName());
			script.pause(100);
		}));
		playWithAll();
		game.win(alex.player());
		platform.tick(99);
		assertEquals("nothing", things(alex));
		assertFalse(game.join(FakeSender.player("Late").player()));
		game.out(steve.player());
		assertTrue(game.leave(kim.player()));
		assertEquals("everything", things(kim));
		platform.tick(1);
		assertEquals(List.of("start [Steve, Alex, Kim]", "hooray Alex", "end [Steve, Alex]"), heard);
		assertEverythingIsBack();
	}

	/** Only what they get after the game was over, not what they had in it. */
	@Test
	void theWinnerKeepsThePrize() throws Throwable {
		spleef(it -> it.onStart(() -> {
			for (Player player : it.players()) platform.things.put(player, "a shovel");
		}).onWin(player -> {
			heard.add(platform.things.get(player));
			platform.things.put(player, "a prize");
			script.pause(10);
		}));
		playWithAll();
		game.out(alex.player());
		game.win(steve.player());
		assertFalse(game.canHurt(null, steve.player()));
		assertTrue(game.isOverFor(steve.player()));
		assertFalse(game.isOverFor(alex.player()));
		assertTrue(game.canHurt(null, alex.player()));
		platform.tick(10);
		assertEquals("everything and a prize", things(steve));
		assertEquals("everything", things(kim));
		assertEquals("everything", things(alex));
		assertEquals(List.of("out Alex", "nothing", "end [Steve, Kim]"), heard);
		assertTrue(game.canHurt(null, steve.player()));
	}

	/** They can be in the team that won, for example. */
	@Test
	void whoWatchesCanGetAPrizeToo() throws Throwable {
		spleef(it -> it.watchFrom(new Location(null, 7, 7, 7)).onWin(_ -> {
			heard.add(things(alex) + ", " + things(kim));
			platform.things.put(alex.player(), "a prize");
			script.pause(20);
			heard.add(things(kim));
			platform.things.put(kim.player(), "a late prize");
			script.pause(20);
		}));
		playWithAll();
		game.out(alex.player());
		platform.things.put(alex.player(), "a shovel");
		heard.clear();
		die(kim);
		platform.things.put(kim.player(), "a new inventory");
		platform.tick(10);
		respawn(kim);
		assertEquals(GameMode.SPECTATOR, kim.mode);
		platform.tick(10);
		assertFalse(game.join(kim.player()));
		platform.tick(20);
		assertEquals(List.of("out Kim", "nothing, nothing", "nothing", "end [Steve]"), heard);
		assertEquals("everything and a prize", things(alex));
		assertEquals("everything and a late prize", things(kim));
		assertEquals("everything", things(steve));
	}

	@Test
	void theEndOfTheScriptEndsTheCelebration() throws Throwable {
		spleef(it -> it.onWin(player -> {
			platform.things.put(player, "a prize");
			script.pause(100);
			heard.add("never");
		}));
		playWithAll();
		game.win(alex.player());
		heard.clear();
		runtime.close();
		assertEquals(List.of("end [Steve, Alex, Kim]"), heard);
		assertEquals("everything and a prize", things(alex));
		assertEquals("everything", things(steve));
	}

	@Test
	void dyingMeansOut() throws Throwable {
		spleef(_ -> {});
		playWithAll();
		die(steve);
		assertEquals(List.of("start [Steve, Alex, Kim]", "out Steve"), heard);
		assertEquals("nothing", things(steve));
		respawn(steve);
		assertEquals("everything", things(steve));
		assertEquals("nothing", things(alex));
	}

	@Test
	void whoRespawnsGoesOn() throws Throwable {
		spleef(it -> it.onRespawn(player -> heard.add(player.getName() + " is back")));
		playWithAll();
		die(steve);
		respawn(steve);
		assertEquals(List.of("start [Steve, Alex, Kim]", "Steve is back"), heard);
		assertTrue(game.has(steve.player()));
		assertEquals("nothing", things(steve));
	}

	@Test
	void whoIsOutCanWatch() throws Throwable {
		spleef(it -> it.watchFrom(new Location(null, 7, 7, 7)));
		playWithAll();
		game.out(steve.player());
		assertEquals(GameMode.SPECTATOR, steve.mode);
		assertEquals(7, steve.place.getX());
		assertEquals("nothing", things(steve));
		assertFalse(game.has(steve.player()));
		steve.received.clear();
		Script.send(game, "<red>Hello");
		assertEquals(List.of("Hello"), steve.messages());
		assertEquals("Hello", alex.messages().getLast());

		die(alex);
		assertEquals(GameMode.SURVIVAL, alex.mode);
		// Kim won, so there's nothing to watch any more.
		respawn(alex);
		assertEquals(GameMode.SURVIVAL, alex.mode);
		assertEverythingIsBack();
	}

	@Test
	void theDeadWatchWhenTheyreBack() throws Throwable {
		spleef(it -> it.watchFrom(new Location(null, 7, 7, 7)));
		playWithAll();
		die(alex);
		assertEquals(GameMode.SURVIVAL, alex.mode);
		respawn(alex);
		assertEquals(GameMode.SPECTATOR, alex.mode);
		assertEquals("nothing", things(alex));
		assertTrue(game.leave(alex.player()));
		assertEquals("everything", things(alex));
		assertEquals(List.of("start [Steve, Alex, Kim]", "out Alex"), heard);
	}

	@Test
	void whoLeavesTheServerIsOut() throws Throwable {
		spleef(it -> it.watchFrom(new Location(null, 7, 7, 7)));
		playWithAll();
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		steve.online = false;
		assertEquals("everything", things(steve));
		platform.fire(new PlayerQuitEvent(alex.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		assertEquals(List.of("start [Steve, Alex, Kim]", "out Steve", "out Alex", "win Kim", "end [Kim]"), heard);
		assertEverythingIsBack();
	}

	@Test
	void theEndOfTheScriptEndsIt() throws Throwable {
		spleef(_ -> {});
		playWithAll();
		runtime.close();
		assertEverythingIsBack();
		assertFalse(game.join(steve.player()));
		assertEquals(List.of("start [Steve, Alex, Kim]", "end [Steve, Alex, Kim]"), heard);
		// They can join another one.
		runtime = runtime(new dev.scriptjava.internal.ScriptClassLoader(java.util.Map.of(), getClass().getClassLoader()));
		spleef(_ -> {});
		assertTrue(game.join(steve.player()));
	}

	/** Otherwise they'd be in a game that has no code any more. */
	@Test
	void anErrorAtTheStartEndsIt() throws Throwable {
		spleef(it -> it.onStart(() -> {
			throw new IllegalStateException("no arena");
		}));
		for (FakeSender one : List.of(steve, alex, kim)) game.join(one.player());
		platform.tick(60);
		assertEverythingIsBack();
		assertEquals(List.of("Error in Test.java (steps): IllegalStateException: no arena"), platform.logged());
		assertEquals(List.of("end [Steve, Alex, Kim]"), heard);
	}

	@Test
	void anErrorAtTheEndStillGivesEverythingBack() throws Throwable {
		spleef(it -> it.onWin(player -> {
			throw new IllegalStateException("no money");
		}));
		playWithAll();
		game.win(steve.player());
		assertEverythingIsBack();
		assertEquals(List.of("Error in Test.java (steps): IllegalStateException: no money"), platform.logged());
		assertEquals(List.of("start [Steve, Alex, Kim]", "end [Steve, Alex, Kim]"), heard);
	}

	@Test
	void oneCanPlayAlone() throws Throwable {
		spleef(_ -> {});
		game = script.game("Race", 1, 1).countdown(0).onWin(player -> heard.add("win " + player.getName())).onEnd(() -> heard.add("end"));
		game.join(steve.player());
		platform.tick(1);
		assertTrue(game.isRunning());
		game.out(steve.player());
		assertEquals(List.of("end"), heard);
		game.join(steve.player());
		game.start();
		assertTrue(game.isRunning());
		game.win(steve.player());
		assertEquals(List.of("end", "win Steve", "end"), heard);
		assertEverythingIsBack();
	}

	@Test
	void itCanEndBeforeItStarts() throws Throwable {
		spleef(_ -> {});
		game.start();
		assertFalse(game.isRunning(), "without players");
		game.join(steve.player());
		game.join(alex.player());
		game.end();
		platform.tick(100);
		assertEquals(List.of(), heard);
		assertEverythingIsBack();
		assertTrue(game.join(steve.player()));
	}

	@Test
	void teamsPlayTogether() throws Throwable {
		FakeSender dan = FakeSender.player("Dan");
		spleef(_ -> {});
		game = script.game("Battle", 2, 4).countdown(0).teams("Red", "Blue").onTeamWin(team -> heard.add(team + " wins"));
		assertNull(game.teamOf(steve.player()));
		for (FakeSender one : List.of(steve, alex, kim, dan)) game.join(one.player());
		platform.tick(1);
		assertEquals(2, game.team("Red").size());
		assertEquals(2, game.team("Blue").size());
		assertEquals("Red", game.teamOf(game.team("Red").getFirst()));
		assertEquals("'Green' isn't a team of Battle. Its teams are Red and Blue.",
				assertThrows(IllegalArgumentException.class, () -> game.team("Green")).getMessage());
		Player first = game.team("Red").getFirst();
		Player second = game.team("Red").getLast();
		game.out(first);
		assertEquals(List.of(second), game.team("Red"));
		assertEquals("Red", game.teamOf(first));
		assertTrue(game.isRunning());
		game.out(second);
		assertEquals(List.of("Blue wins"), heard);
		assertFalse(game.isRunning());
		assertNull(game.teamOf(first));

		for (FakeSender one : List.of(steve, alex, kim, dan)) game.join(one.player());
		platform.tick(1);
		game.win(game.team("Red").getFirst());
		assertEquals(List.of("Blue wins", "Red wins"), heard);
	}

	@Test
	void teamsDontHurtEachOther() throws Throwable {
		spleef(_ -> {});
		game = script.game("Battle", 2, 4).countdown(0).teams("Red", "Blue");
		for (FakeSender one : List.of(steve, alex, kim)) game.join(one.player());
		platform.tick(1);
		String big = game.team("Red").size() == 2 ? "Red" : "Blue";
		Player one = game.team(big).getFirst();
		Player friend = game.team(big).getLast();
		Player enemy = game.team(big.equals("Red") ? "Blue" : "Red").getFirst();
		assertFalse(game.canHurt(friend, one));
		assertTrue(game.canHurt(enemy, one));
		assertTrue(game.canHurt(one, one));
		assertTrue(game.canHurt(FakeSender.player("Someone").player(), one));
	}

	@Test
	void mistakesAreExplained() throws Throwable {
		spleef(_ -> {});
		assertMistake("A game needs a name.", () -> script.game(" ", 2, 8));
		assertMistake("A game needs at least 1 player, not 0.", () -> script.game("Race", 0, 8));
		assertMistake("There's no room for 5 players in a game with 2 at most.", () -> script.game("Race", 5, 2));
		assertMistake("The time can't be -1.", () -> game.countdown(-1));
		assertMistake("Two teams or more need different names.", () -> game.teams("Red"));
		assertMistake("Two teams or more need different names.", () -> game.teams("Red", "Red"));
		game.teams("Red", "Blue");
		game.join(steve.player());
		game.join(alex.player());
		platform.tick(100);
		assertFalse(game.isRunning());
		assertEquals(List.of("Error in Test.java (game): IllegalStateException: Spleef has teams, so use onTeamWin(team -> ...) instead of onWin."),
				platform.logged());
	}

	private static void assertMistake(String message, Runnable wrong) {
		assertEquals(message, assertThrows(IllegalArgumentException.class, wrong::run).getMessage());
	}
}
