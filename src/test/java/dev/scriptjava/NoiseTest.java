package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class NoiseTest {
	@Test
	void theSamePlaceAlwaysHasTheSameNumber() {
		assertEquals(Noise.at(12, -340, 100), Noise.at(12, -340, 100));
		assertEquals(Noise.at(12, 5, -340, 100), Noise.at(12, 5, -340, 100));
	}

	@Test
	void placesNextToEachOtherAreAlmostTheSame() {
		for (int x = 0; x < 3000; x++) {
			assertTrue(Math.abs(Noise.at(x, 77, 100) - Noise.at(x + 1, 77, 100)) < 0.1, "at " + x);
			assertTrue(Math.abs(Noise.at(x, 60, 77, 100) - Noise.at(x, 61, 77, 100)) < 0.1, "at " + x);
		}
	}

	@Test
	void theNumbersGoFromMinusOneToOne() {
		Random random = new Random(1);
		double lowest = 1;
		double highest = -1;
		double sum = 0;
		for (int i = 0; i < 100_000; i++) {
			double number = i % 2 == 0 ? Noise.at(random.nextInt(1_000_000), random.nextInt(1_000_000), 50)
					: Noise.at(random.nextInt(1_000_000), random.nextInt(300), random.nextInt(1_000_000), 50);
			lowest = Math.min(lowest, number);
			highest = Math.max(highest, number);
			sum += number;
		}
		assertTrue(lowest >= -1 && lowest < -0.95, "lowest " + lowest);
		assertTrue(highest <= 1 && highest > 0.95, "highest " + highest);
		assertEquals(0, sum / 100_000, 0.01);
	}

	/** Otherwise the first and the last kind of ground in a world would hardly ever be there. */
	@Test
	void everyShareIsEquallyBig() {
		Random random = new Random(1);
		int[] found = new int[10];
		for (int i = 0; i < 100_000; i++) {
			double share = Noise.share(random.nextInt(1_000_000), random.nextInt(1_000_000), 500);
			assertTrue(share >= 0 && share < 1, "share " + share);
			found[(int) (share * 10)]++;
		}
		for (int count : found) assertEquals(10_000, count, 1_000);
	}

	@Test
	void aSizeOfNothingIsAMistake() {
		String message = assertThrows(IllegalArgumentException.class, () -> Noise.at(1, 2, 0)).getMessage();
		assertEquals("The size of noise has to be more than 0. It's how wide the hills are, in blocks.", message);
		assertThrows(IllegalArgumentException.class, () -> Noise.at(1, 2, 3, -5));
	}
}
