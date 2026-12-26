package dev.scriptjava.internal;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Turns pictures into the colors that Minecraft has for maps. */
public final class MapPixels {
	/** How many pixels a map has in each direction. */
	public static final int SIZE = 128;

	/** Minecraft's own, in its order. Newer versions add some at the end. */
	private static final int[] COLORS = {
			0x7fb238, 0xf7e9a3, 0xc7c7c7, 0xff0000, 0xa0a0ff, 0xa7a7a7, 0x007c00, 0xffffff, 0xa4a8b8, 0x976d4d,
			0x707070, 0x4040ff, 0x8f7748, 0xfffcf5, 0xd87f33, 0xb24cd8, 0x6699d8, 0xe5e533, 0x7fcc19, 0xf27fa5,
			0x4c4c4c, 0x999999, 0x4c7f99, 0x7f3fb2, 0x334cb2, 0x664c33, 0x667f33, 0x993333, 0x191919, 0xfaee4d,
			0x5cdbd5, 0x4a80ff, 0x00d93a, 0x815631, 0x700200, 0xd1b1a1, 0x9f5224, 0x95576c, 0x706c8a, 0xba8524,
			0x677535, 0xa04d4e, 0x392923, 0x876b62, 0x575c5c, 0x7a4958, 0x4c3e5c, 0x4c3223, 0x4c522a, 0x8e3c2e,
			0x251610, 0xbd3031, 0x943f61, 0x5c191d, 0x167e86, 0x3a8e8c, 0x562c3e, 0x14b485, 0x646464, 0xd8af93,
			0x7fa796};
	/** Each of them is there four times, and this is how bright. */
	private static final int[] SHADES = {180, 220, 255, 135};
	/** The first ones are see-through. */
	private static final int FIRST = SHADES.length;
	private static final int[] PALETTE = palette();
	/** With more colors than this it's a photo or has a smooth transition, and then it looks better with dots of more colors. */
	private static final int FEW_COLORS = 256;

	private MapPixels() {}

	private static int[] palette() {
		int[] palette = new int[FIRST + COLORS.length * SHADES.length];
		for (int i = FIRST; i < palette.length; i++) {
			int color = COLORS[i / SHADES.length - 1];
			int shade = SHADES[i % SHADES.length];
			palette[i] = rgb(red(color) * shade / 255, green(color) * shade / 255, blue(color) * shade / 255);
		}
		return palette;
	}

	/** The color with this number, or -1 when it's see-through. */
	static int color(byte number) {
		int index = Byte.toUnsignedInt(number);
		return index < FIRST ? -1 : PALETTE[index];
	}

	private static int rgb(int red, int green, int blue) {
		return red << 16 | green << 8 | blue;
	}

	private static int red(int color) {
		return color >> 16 & 255;
	}

	private static int green(int color) {
		return color >> 8 & 255;
	}

	private static int blue(int color) {
		return color & 255;
	}

	/**
	 * Makes a picture as big as it fits on maps next to each other, in the middle of them.
	 *
	 * @return the numbers of the colors on each map, row by row
	 */
	public static List<byte[]> of(BufferedImage image, int columns, int rows) {
		int width = columns * SIZE;
		int height = rows * SIZE;
		double size = Math.min((double) width / image.getWidth(), (double) height / image.getHeight());
		int pictureWidth = Math.clamp(Math.round(image.getWidth() * size), 1, width);
		int pictureHeight = Math.clamp(Math.round(image.getHeight() * size), 1, height);
		byte[] picture = numbers(scale(image, pictureWidth, pictureHeight), pictureWidth);
		int left = (width - pictureWidth) / 2;
		int top = (height - pictureHeight) / 2;
		byte[] all = new byte[width * height];
		for (int y = 0; y < pictureHeight; y++) System.arraycopy(picture, y * pictureWidth, all, (top + y) * width + left, pictureWidth);

		List<byte[]> maps = new ArrayList<>();
		for (int row = 0; row < rows; row++) {
			for (int column = 0; column < columns; column++) {
				byte[] map = new byte[SIZE * SIZE];
				for (int y = 0; y < SIZE; y++) System.arraycopy(all, (row * SIZE + y) * width + column * SIZE, map, y * SIZE, SIZE);
				maps.add(map);
			}
		}
		return maps;
	}

	/** Every new pixel is the average of what was there. That also keeps small pictures sharp when they get bigger. */
	private static int[] scale(BufferedImage image, int width, int height) {
		double stepX = (double) image.getWidth() / width;
		double stepY = (double) image.getHeight() / height;
		int[] scaled = new int[width * height];
		int[] line = new int[image.getWidth()];
		int lineRow = -1;
		// How see-through it is, and the sums of red, green and blue.
		double[][] sums = new double[width][4];
		for (int y = 0; y < height; y++) {
			for (double[] sum : sums) Arrays.fill(sum, 0);
			double top = y * stepY;
			double bottom = Math.min(image.getHeight(), top + stepY);
			for (int row = (int) top; row < bottom; row++) {
				if (row != lineRow) image.getRGB(0, row, line.length, 1, line, 0, line.length);
				lineRow = row;
				double share = Math.min(bottom, row + 1) - Math.max(top, row);
				for (int x = 0; x < width; x++) add(sums[x], line, x * stepX, Math.min(line.length, (x + 1) * stepX), share);
			}
			for (int x = 0; x < width; x++) scaled[y * width + x] = average(sums[x], stepX * stepY);
		}
		return scaled;
	}

	private static void add(double[] sum, int[] line, double left, double right, double share) {
		for (int x = (int) left; x < right; x++) {
			int color = line[x];
			double weight = (Math.min(right, x + 1) - Math.max(left, x)) * share * (color >>> 24);
			sum[0] += weight;
			sum[1] += weight * red(color);
			sum[2] += weight * green(color);
			sum[3] += weight * blue(color);
		}
	}

	/** Maps only know see-through and not. */
	private static int average(double[] sum, double area) {
		if (sum[0] < area * 127) return -1;
		return rgb((int) Math.round(sum[1] / sum[0]), (int) Math.round(sum[2] / sum[0]), (int) Math.round(sum[3] / sum[0]));
	}

	private static byte[] numbers(int[] colors, int width) {
		return hasFewColors(colors) ? nearest(colors) : dotted(colors, width);
	}

	private static boolean hasFewColors(int[] colors) {
		BitSet different = new BitSet();
		for (int color : colors) {
			if (color >= 0) different.set(red(color) >> 3 << 10 | green(color) >> 3 << 5 | blue(color) >> 3);
		}
		return different.cardinality() <= FEW_COLORS;
	}

	private static byte[] nearest(int[] colors) {
		Map<Integer, Byte> known = new HashMap<>();
		byte[] numbers = new byte[colors.length];
		for (int i = 0; i < colors.length; i++) {
			if (colors[i] >= 0) numbers[i] = known.computeIfAbsent(colors[i], color -> nearest(red(color), green(color), blue(color)));
		}
		return numbers;
	}

	private static byte nearest(int red, int green, int blue) {
		int best = FIRST;
		long shortest = Long.MAX_VALUE;
		for (int i = FIRST; i < PALETTE.length; i++) {
			int color = PALETTE[i];
			long r = red - red(color);
			long g = green - green(color);
			long b = blue - blue(color);
			// People see some colors better than others.
			int reds = red + red(color);
			long distance = (1024 + reds) * r * r + 2048 * g * g + (1534 - reds) * b * b;
			if (distance < shortest) {
				shortest = distance;
				best = i;
			}
		}
		return (byte) best;
	}

	/** What's wrong with the color of a pixel goes to the ones after it, so from further away it looks right (Floyd and Steinberg). */
	private static byte[] dotted(int[] colors, int width) {
		byte[] numbers = new byte[colors.length];
		byte[] known = new byte[1 << 18];
		float[][] missing = new float[2][(width + 2) * 3];
		for (int i = 0; i < colors.length; i++) {
			int x = i % width;
			if (x == 0) {
				float[] done = missing[0];
				missing[0] = missing[1];
				missing[1] = done;
				Arrays.fill(done, 0);
			}
			if (colors[i] < 0) continue;
			float[] here = missing[0];
			int at = (x + 1) * 3;
			int red = Math.clamp(Math.round(red(colors[i]) + here[at]), 0, 255);
			int green = Math.clamp(Math.round(green(colors[i]) + here[at + 1]), 0, 255);
			int blue = Math.clamp(Math.round(blue(colors[i]) + here[at + 2]), 0, 255);
			int key = red >> 2 << 12 | green >> 2 << 6 | blue >> 2;
			if (known[key] == 0) known[key] = nearest(red, green, blue);
			numbers[i] = known[key];
			int color = color(known[key]);
			int[] wrong = {red - red(color), green - green(color), blue - blue(color)};
			for (int part = 0; part < 3; part++) {
				here[at + 3 + part] += wrong[part] * 7 / 16f;
				missing[1][at - 3 + part] += wrong[part] * 3 / 16f;
				missing[1][at + part] += wrong[part] * 5 / 16f;
				missing[1][at + 3 + part] += wrong[part] / 16f;
			}
		}
		return numbers;
	}
}
