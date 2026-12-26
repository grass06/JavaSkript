package dev.scriptjava;

import static dev.scriptjava.Script.cooldownLeft;
import static dev.scriptjava.Script.onCooldown;
import static dev.scriptjava.Script.resetCooldown;
import static dev.scriptjava.Script.seconds;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class CooldownTest extends RunningScriptTest {
	private final Player steve = FakeSender.player("Steve").player();

	@Test
	void timesAreWrittenOut() {
		assertEquals("0 seconds", Cooldown.describe(0));
		assertEquals("1 second", Cooldown.describe(1));
		assertEquals("1 second", Cooldown.describe(1000));
		assertEquals("2 seconds", Cooldown.describe(1001));
		assertEquals("59 seconds", Cooldown.describe(59_000));
		assertEquals("1 minute", Cooldown.describe(59_001));
		assertEquals("4 minutes and 12 seconds", Cooldown.describe(252_000));
		assertEquals("1 hour", Cooldown.describe(Duration.ofHours(1).toMillis()));
		assertEquals("23 hours and 59 minutes", Cooldown.describe(Duration.ofDays(1).toMillis() - 5000));
		assertEquals("1 day and 1 hour", Cooldown.describe(Duration.ofHours(25).plusMinutes(1).toMillis()));
		assertEquals("1 minute and 30 seconds", Script.timeText(seconds(90)));
	}

	@Test
	void smallThingsAreLeftOutAfterBigOnes() {
		assertEquals("1 hour", Cooldown.describe(Duration.ofHours(1).plusSeconds(30).toMillis()));
		assertEquals("30 days", Cooldown.describe(Duration.ofDays(30).plusMinutes(3).toMillis()));
	}

	@Test
	void anythingCanHaveACooldown() {
		assertEquals(0, cooldownLeft("dash", steve));
		assertFalse(onCooldown("dash", steve, 30));
		assertTrue(onCooldown("dash", steve, 30));
		assertEquals(30, cooldownLeft("Dash", steve));
		assertFalse(onCooldown("dash", FakeSender.player("Alex").player(), 30));
		assertFalse(onCooldown("other", steve, 30));
		platform.tick(29);
		assertTrue(onCooldown("dash", steve, 30));
		assertEquals(1, cooldownLeft("dash", steve));
		platform.tick(1);
		assertEquals(0, cooldownLeft("dash", steve));
		assertFalse(onCooldown("dash", steve, 30));
		resetCooldown("dash", steve);
		assertFalse(onCooldown("dash", steve, 30));
	}

	@Test
	void theOnesOfCommandsHaveTheirName() throws Throwable {
		start(script -> script.playerCommand("daily reward", (player, args) -> heard.add("x")).cooldown(seconds(60)));
		platform.online.add(steve);
		FakeSender alex = FakeSender.player("Alex");
		platform.type("daily reward", alex);
		assertEquals(seconds(60), cooldownLeft("/daily reward", alex.player()));
	}

	@Test
	void oldOnesAreForgotten() {
		Script.vars.set("cooldowns.clean.a", platform.currentMillis() - 1);
		Script.vars.set("cooldowns.clean.b", platform.currentMillis() + 1);
		Script.vars.set("cooldowns.clean.c", "something else");
		Cooldown.forgetOld();
		assertEquals(List.of("b"), Script.vars.keys("cooldowns.clean"));
	}
}
