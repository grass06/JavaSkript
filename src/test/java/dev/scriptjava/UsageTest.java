package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.scriptjava.Usage.Use;
import java.util.List;
import org.junit.jupiter.api.Test;

class UsageTest {
	private static final long SECOND = 1_000_000_000;

	private long now = 5 * SECOND;
	private final Usage usage = new Usage(() -> now);

	private void takes(double seconds) {
		now += Math.round(seconds * SECOND);
	}

	private void assertUses(String... expected) {
		assertEquals(List.of(expected), usage.uses().stream().map(use -> use.where() + " " + Math.round(use.share() * 1000) + " " + use.times()).toList());
	}

	@Test
	void theBiggestShareGoesFirst() {
		usage.measure("/shop", () -> takes(1));
		takes(1);
		for (int i = 0; i < 3; i++) usage.measure("PlayerMoveEvent", () -> takes(1));
		takes(5);
		// Per thousand of the 10 seconds since the start.
		assertUses("PlayerMoveEvent 300 3", "/shop 100 1");
		assertEquals(0.4, usage.share(), 0.0001);
	}

	/** Like a command that causes an event which the script listens to, or another script. */
	@Test
	void whatHappensInsideCountsOnce() {
		Usage other = new Usage(() -> now);
		usage.measure("/shop", () -> {
			takes(1);
			usage.measure("PlayerMoveEvent", () -> takes(2));
			other.measure("PlayerMoveEvent", () -> takes(3));
			takes(1);
		});
		takes(3);
		assertUses("/shop 200 1", "PlayerMoveEvent 200 1");
		assertEquals(0.3, other.share(), 0.0001);
	}

	@Test
	void errorsTakeTimeToo() {
		assertThrows(IllegalStateException.class, () -> usage.measure("/shop", () -> {
			takes(1);
			throw new IllegalStateException();
		}));
		takes(1);
		assertUses("/shop 500 1");
	}

	@Test
	void itShowsTheLastFullMinute() {
		usage.measure("a", () -> takes(6));
		takes(60);
		// This minute isn't full yet.
		usage.measure("b", () -> takes(12));
		assertUses("a 100 1");
		takes(50);
		assertUses("b 200 1");
		takes(60);
		assertUses();
		usage.measure("c", () -> takes(1));
		takes(600);
		assertUses();
	}
}
