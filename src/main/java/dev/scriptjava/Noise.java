package dev.scriptjava;

import java.util.Arrays;
import java.util.Random;
import org.bukkit.util.noise.SimplexNoiseGenerator;

/**
 * Numbers that change slowly from place to place, for hills and patches. They're the same on every server and after every
 * restart, or the ground of a world wouldn't fit together.
 */
final class Noise {
	private static final SimplexNoiseGenerator SIMPLEX = new SimplexNoiseGenerator(2026);
	/** Big hills with smaller ones on them reach this. It could be 1.75, but only one place in a thousand is higher. */
	private static final double HIGHEST = 1.3;
	private static final double TUNNEL_SIZE = 55;
	private static final double TUNNEL_WIDTH = 0.09;
	/** What {@link #wide} gives at many places, from low to high. */
	private static final double[] USUAL = usual();

	private Noise() {}

	/** @param size how wide the hills are, in blocks */
	static double at(double x, double z, double size) {
		check(size);
		double a = x / size;
		double b = z / size;
		double sum = SIMPLEX.noise(a, b) + SIMPLEX.noise(a * 2 + 31.7, b * 2 + 47.2) / 2 + SIMPLEX.noise(a * 4 + 78.1, b * 4 - 13.9) / 4;
		return Math.clamp(sum / HIGHEST, -1, 1);
	}

	static double at(double x, double y, double z, double size) {
		check(size);
		double a = x / size;
		double b = y / size;
		double c = z / size;
		double sum = SIMPLEX.noise(a, b, c) + SIMPLEX.noise(a * 2 + 31.7, b * 2 + 9.4, c * 2 + 47.2) / 2
				+ SIMPLEX.noise(a * 4 + 78.1, b * 4 - 21.3, c * 4 - 13.9) / 4;
		return Math.clamp(sum / HIGHEST, -1, 1);
	}

	private static void check(double size) {
		if (!(size > 0)) throw new IllegalArgumentException("The size of noise has to be more than 0. It's how wide the hills are, in blocks.");
	}

	/** From 0 to 1, where every number is as common as the others. With that, parts of a world get as much room as they should. */
	static double share(double x, double z, double size) {
		int lower = Arrays.binarySearch(USUAL, wide(x / size, z / size));
		return Math.min(lower < 0 ? -lower - 1 : lower, USUAL.length - 1) / (double) USUAL.length;
	}

	/** Very big hills, with edges that aren't straight. */
	private static double wide(double x, double z) {
		return SIMPLEX.noise(x + 113.3, z - 71.9) + SIMPLEX.noise(x * 5 + 31.7, z * 5 + 47.2) / 12;
	}

	private static double[] usual() {
		Random random = new Random(2026);
		double[] all = new double[16_384];
		for (int i = 0; i < all.length; i++) all[i] = wide(random.nextDouble(100_000), random.nextDouble(100_000));
		Arrays.sort(all);
		return all;
	}

	/** Tunnels are where two of these are both close to 0. */
	static boolean isTunnel(int x, int y, int z) {
		double a = x / TUNNEL_SIZE;
		double b = y * 1.6 / TUNNEL_SIZE;
		double c = z / TUNNEL_SIZE;
		return Math.abs(SIMPLEX.noise(a, b, c)) < TUNNEL_WIDTH && Math.abs(SIMPLEX.noise(a + 57.3, b - 91.1, c + 12.8)) < TUNNEL_WIDTH;
	}
}
