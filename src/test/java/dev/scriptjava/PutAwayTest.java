package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import dev.scriptjava.internal.ScriptClassLoader;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What players have, while a game puts it away. */
class PutAwayTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final Player player = steve.player();
	private final PutAway.Returning returning = new PutAway.Returning(platform);
	private TestScript script;

	@BeforeEach
	void setUpScript() throws Throwable {
		script = start(_ -> {});
	}

	@AfterEach
	void close() {
		runtime.close();
	}

	private void assertHas(String things) {
		assertEquals(things, platform.things.getOrDefault(player, "everything"));
	}

	private void quit() {
		platform.fire(new PlayerQuitEvent(player, Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		steve.online = false;
	}

	private void respawn() {
		steve.dead = false;
		returning.onRespawn(new PlayerPostRespawnEvent(player, steve.place, false, false, false, PlayerRespawnEvent.RespawnReason.DEATH));
	}

	@Test
	void aGameStartsWithNothing() {
		script.putAway(player);
		assertHas("nothing");
		assertTrue(script.giveBack(player));
		assertHas("everything");
		assertFalse(script.giveBack(player));
		assertHas("everything");
	}

	@Test
	void whatsPutAwayFirstStays() {
		script.putAway(player);
		platform.things.put(player, "sword of the game");
		script.putAway(player);
		assertHas("nothing");
		script.giveBack(player);
		assertHas("everything");
	}

	@Test
	void whoLeavesGetsItBack() throws Throwable {
		runtime.close();
		runtime = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		script = start(it -> {
			it.putAway(player);
			it.on(PlayerQuitEvent.class, _ -> heard.add(platform.things.get(player)));
		});
		quit();
		assertEquals("[nothing]", heard.toString());
		assertHas("everything");
	}

	@Test
	void theEndOfAScriptBringsItBack() {
		script.putAway(player);
		runtime.close();
		assertHas("everything");
		script.putAway(player);
		assertHas("everything");
	}

	/** The things would lie on the ground otherwise. */
	@Test
	void theDeadGetItWhenTheyreBack() {
		script.putAway(player);
		steve.dead = true;
		assertTrue(script.giveBack(player));
		assertHas("nothing");
		respawn();
		assertHas("everything");
	}

	@Test
	void theGameGoesOnAfterADeath() {
		script.putAway(player);
		steve.dead = true;
		respawn();
		assertHas("nothing");
		script.giveBack(player);
		assertHas("everything");
	}

	@Test
	void whoLeavesDeadGetsItNextTime() {
		script.putAway(player);
		steve.dead = true;
		quit();
		assertHas("nothing");
		steve.online = true;
		returning.onJoin(new PlayerJoinEvent(player, Component.empty()));
		assertHas("nothing");
		respawn();
		assertHas("everything");
	}

	@Test
	void afterACrashItComesBackWhenTheyJoin() {
		platform.putAway.put(player, "everything");
		platform.things.put(player, "sword of the game");
		returning.onJoin(new PlayerJoinEvent(player, Component.empty()));
		assertHas("everything");
		returning.onJoin(new PlayerJoinEvent(player, Component.empty()));
		assertHas("everything");
	}

	@Test
	void theDeadHaveNothingToPutAway() {
		steve.dead = true;
		assertEquals("Steve is dead, so there's nothing to put away.",
				assertThrows(IllegalStateException.class, () -> script.putAway(player)).getMessage());
	}

	@Test
	void whoIsGoneHasNothingToPutAway() {
		steve.online = false;
		script.putAway(player);
		assertHas("everything");
	}

	@Test
	void theFirstScriptKeepsIt() throws Throwable {
		script.putAway(player);
		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		TestScript second = start(other, _ -> {});
		second.putAway(player);
		other.close();
		assertHas("nothing");
		runtime.close();
		assertHas("everything");
	}

	@Test
	void anotherScriptCanGiveItBack() throws Throwable {
		script.putAway(player);
		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		assertTrue(start(other, _ -> {}).giveBack(player));
		assertHas("everything");
		platform.things.put(player, "something new");
		runtime.close();
		assertHas("something new");
	}
}
