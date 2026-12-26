package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.scriptjava.internal.ScriptClassLoader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Waiting before a teleport. */
class StandStillTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");

	@AfterEach
	void close() {
		runtime.close();
	}

	private static EntityDamageEvent hurt(FakeSender who, double damage) {
		return new EntityDamageEvent(who.player(), DamageCause.FALL, null, new HashMap<>(Map.of(DamageModifier.BASE, damage)),
				new HashMap<>(Map.of(DamageModifier.BASE, _ -> -0.0)));
	}

	@Test
	void theCodeRunsAfterTheTime() throws Throwable {
		start(script -> {
			script.standStill(steve.player(), 60, player -> heard.add("go " + player.getName()));
			script.standStill(alex.player(), 0, player -> heard.add("at once " + player.getName()));
		});
		assertEquals(List.of("at once Alex"), heard);
		assertEquals(List.of("action bar Don't move for 3 seconds."), steve.shown);
		// A small step doesn't count.
		steve.place.add(0.5, 0, 0.5);
		platform.tick(59);
		assertEquals(1, heard.size());
		assertEquals(List.of("action bar Don't move for 3 seconds.", "action bar Don't move for 2 seconds.",
				"action bar Don't move for 1 second."), steve.shown);
		platform.tick(1);
		assertEquals(List.of("at once Alex", "go Steve"), heard);
		// The text goes away.
		assertEquals("action bar ", steve.shown.getLast());
		steve.place.add(50, 0, 0);
		platform.tick(100);
		assertEquals(2, heard.size());
		assertEquals(4, steve.shown.size());
		assertEquals(List.of(), alex.shown);
		assertEquals(List.of(), platform.tasks);
	}

	@Test
	void whoeverMovesOrGetsHurtHasToStartAgain() throws Throwable {
		TestScript script = start(it -> it.standStill(steve.player(), 60, player -> heard.add("go")));
		platform.tick(10);
		steve.place.add(0, -1.1, 0);
		platform.tick(1);
		assertEquals("action bar You moved.", steve.shown.getLast());
		platform.tick(100);

		script.standStill(steve.player(), 60, player -> heard.add("go"));
		// Not a snowball, not when another script says no, and not someone else.
		platform.fire(hurt(steve, 0));
		EntityDamageEvent cancelled = hurt(steve, 5);
		cancelled.setCancelled(true);
		platform.fire(cancelled);
		platform.fire(hurt(alex, 5));
		platform.tick(1);
		assertEquals("action bar Don't move for 3 seconds.", steve.shown.getLast());
		platform.fire(hurt(steve, 5));
		assertEquals("action bar You got hurt.", steve.shown.getLast());
		platform.tick(100);
		assertEquals(List.of(), heard);
		assertEquals(List.of(), platform.tasks);
	}

	@Test
	void theNewestCounts() throws Throwable {
		TestScript script = start(it -> it.standStill(steve.player(), 60, player -> heard.add("home")));
		platform.tick(30);
		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(other, it -> it.standStill(steve.player(), 100, player -> heard.add("spawn")));
		assertEquals("action bar Don't move for 5 seconds.", steve.shown.getLast());
		platform.tick(100);
		assertEquals(List.of("spawn"), heard);

		// The code can start the next one.
		script.standStill(steve.player(), 20, player -> script.standStill(player, 20, _ -> heard.add("both")));
		platform.tick(40);
		assertEquals(List.of("spawn", "both"), heard);
		other.close();
	}

	@Test
	void itEndsWithTheScriptAndThePlayer() throws Throwable {
		TestScript script = start(it -> it.standStill(steve.player(), 60, player -> heard.add("go")));
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		platform.tick(1);
		assertEquals(List.of(), platform.tasks);
		script.standStill(alex.player(), 60, player -> heard.add("go"));
		runtime.close();
		assertEquals("action bar ", alex.shown.getLast());
		script.standStill(alex.player(), 60, player -> heard.add("go"));
		platform.tick(100);
		assertEquals(List.of(), heard);
		assertEquals(List.of(), platform.tasks);
	}

	@Test
	void stepsKnowIfTheyDid() throws Throwable {
		TestScript script = start(_ -> {});
		TaskCallback code = () -> heard.add("" + script.standStill(steve.player(), 60));
		script.steps(code);
		platform.tick(60);
		assertEquals(List.of("true"), heard);
		script.steps(code);
		steve.place.add(5, 0, 0);
		platform.tick(2);
		assertEquals(List.of("true", "false"), heard);
		// A new one is a no for the old one.
		script.steps(code);
		script.steps(code);
		platform.tick(1);
		assertEquals(List.of("true", "false", "false"), heard);
		platform.tick(60);
		assertEquals("true", heard.getLast());

		// Without the steps there's nothing to wait for.
		Task task = script.steps(code);
		task.cancel();
		assertEquals("action bar ", steve.shown.getLast());
		platform.tick(1);
		assertEquals(List.of(), platform.tasks);
		assertEquals(4, heard.size());
	}

	@Test
	void mistakesHaveALine() throws Throwable {
		start(script -> script.standStill(steve.player(), 20, _ -> {
			throw new IllegalStateException("no");
		}));
		platform.tick(20);
		assertEquals(List.of("Error in Test.java (standStill): IllegalStateException: no"), platform.logged());
	}
}
