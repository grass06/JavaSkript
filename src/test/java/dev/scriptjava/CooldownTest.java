package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class CooldownTest {
	@Test
	void timesAreWrittenOut() {
		assertEquals("1 second", Cooldown.describe(1));
		assertEquals("1 second", Cooldown.describe(1000));
		assertEquals("2 seconds", Cooldown.describe(1001));
		assertEquals("59 seconds", Cooldown.describe(59_000));
		assertEquals("1 minute", Cooldown.describe(59_001));
		assertEquals("4 minutes and 12 seconds", Cooldown.describe(252_000));
		assertEquals("1 hour", Cooldown.describe(Duration.ofHours(1).toMillis()));
		assertEquals("23 hours and 59 minutes", Cooldown.describe(Duration.ofDays(1).toMillis() - 5000));
		assertEquals("1 day and 1 hour", Cooldown.describe(Duration.ofHours(25).plusMinutes(1).toMillis()));
	}

	@Test
	void smallThingsAreLeftOutAfterBigOnes() {
		assertEquals("1 hour", Cooldown.describe(Duration.ofHours(1).plusSeconds(30).toMillis()));
		assertEquals("30 days", Cooldown.describe(Duration.ofDays(30).plusMinutes(3).toMillis()));
	}
}
