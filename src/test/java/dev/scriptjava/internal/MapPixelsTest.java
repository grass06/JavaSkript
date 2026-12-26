package dev.scriptjava.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.bukkit.map.MapPalette;
import org.junit.jupiter.api.Test;

/** Pictures in the colors of maps. */
class MapPixelsTest {
	private static final int SEE_THROUGH = -1;

	private static BufferedImage image(int width, int height, int... colors) {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, width, height, colors, 0, width);
		return image;
	}

	private static int color(byte[] map, int x, int y) {
		return MapPixels.color(map[y * MapPixels.SIZE + x]);
	}

	@Test
	@SuppressWarnings("removal")
	void theColorsAreMinecrafts() {
		assertEquals(SEE_THROUGH, MapPixels.color((byte) 0));
		assertEquals(SEE_THROUGH, MapPixels.color((byte) 3));
		for (int i = 4; i < 248; i++) assertEquals(MapPalette.getColor((byte) i).getRGB() & 0xffffff, MapPixels.color((byte) i));
	}

	@Test
	void aSmallPictureStaysSharp() {
		List<byte[]> maps = MapPixels.of(image(2, 2, 0xffff0000, 0xffffffff, 0x00ffffff, 0xff007c00), 1, 1);
		assertEquals(1, maps.size());
		byte[] map = maps.getFirst();
		assertEquals(MapPixels.SIZE * MapPixels.SIZE, map.length);
		for (int[] pixel : new int[][] {{0, 0, 0xff0000}, {63, 63, 0xff0000}, {64, 63, 0xffffff}, {127, 0, 0xffffff}, {0, 64, SEE_THROUGH},
				{63, 127, SEE_THROUGH}, {64, 64, 0x007c00}, {127, 127, 0x007c00}}) {
			assertEquals(pixel[2], color(map, pixel[0], pixel[1]), pixel[0] + " " + pixel[1]);
		}
	}

	/** It's cut into pieces, the first row first. */
	@Test
	void aBigPictureIsOnSeveralMaps() {
		int[] colors = new int[6];
		for (int i = 0; i < 6; i++) colors[i] = 0xff000000 | new int[] {0xff0000, 0xffffff, 0x007c00, 0x4040ff, 0x191919, 0xf7e9a3}[i];
		List<byte[]> maps = MapPixels.of(image(3, 2, colors), 3, 2);
		assertEquals(6, maps.size());
		for (int i = 0; i < 6; i++) {
			assertEquals(colors[i] & 0xffffff, color(maps.get(i), 5, 5));
			assertEquals(colors[i] & 0xffffff, color(maps.get(i), 127, 127));
		}
	}

	/** It isn't stretched, and what's left is see-through on both sides. */
	@Test
	void keepsItsShape() {
		byte[] map = MapPixels.of(image(4, 1, 0xffff0000, 0xffff0000, 0xffff0000, 0xffff0000), 1, 1).getFirst();
		assertEquals(SEE_THROUGH, color(map, 60, 47));
		assertEquals(0xff0000, color(map, 0, 48));
		assertEquals(0xff0000, color(map, 127, 79));
		assertEquals(SEE_THROUGH, color(map, 60, 80));
	}

	/** Pixels that become one are mixed, and what's see-through doesn't change the color. */
	@Test
	void aBigPictureGetsSmallerWithoutHoles() {
		int[] colors = new int[256 * 256];
		for (int i = 0; i < colors.length; i++) colors[i] = (i % 256 + i / 256) % 2 == 0 ? 0xffffffff : 0xff000000;
		byte[] gray = MapPixels.of(image(256, 256, colors), 1, 1).getFirst();
		assertEquals(Set.of(0x808080), near(gray, 0x808080, 0x18));
		for (int i = 0; i < colors.length; i++) colors[i] = i % 256 % 2 == 0 ? 0xffff0000 : 0x0000ff00;
		assertEquals(0xff0000, color(MapPixels.of(image(256, 256, colors), 1, 1).getFirst(), 9, 9));
	}

	/** The wanted color when all pixels are about that, and otherwise the ones that aren't. */
	private static Set<Integer> near(byte[] map, int wanted, int most) {
		Set<Integer> colors = new HashSet<>();
		for (byte number : map) {
			int color = MapPixels.color(number);
			boolean near = true;
			for (int part = 0; part < 24; part += 8) near &= Math.abs((color >> part & 255) - (wanted >> part & 255)) <= most;
			colors.add(near ? wanted : color);
		}
		return colors;
	}

	/** With only the nearest colors, a sky has stripes. With dots it's right on average. */
	@Test
	void smoothOnesHaveDots() {
		int[] colors = new int[128 * 128];
		for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) colors[y * 128 + x] = 0xff000000 | x * 2 << 16 | y * 2 << 8 | (255 - x);
		byte[] map = MapPixels.of(image(128, 128, colors), 1, 1).getFirst();
		for (int y = 32; y < 96; y += 16) {
			for (int x = 32; x < 96; x += 16) {
				for (int part = 0; part < 24; part += 8) {
					double wanted = 0;
					double found = 0;
					for (int i = 0; i < 256; i++) {
						wanted += colors[(y + i / 16) * 128 + x + i % 16] >> part & 255;
						found += color(map, x + i % 16, y + i / 16) >> part & 255;
					}
					assertEquals(wanted / 256, found / 256, 12, x + " " + y);
				}
			}
		}
		assertTrue(new HashSet<>(List.of(color(map, 60, 60), color(map, 61, 60), color(map, 62, 60), color(map, 63, 60), color(map, 60, 61), color(map, 61, 61))).size() > 1);
	}

	@Test
	void anyShapeWorks() {
		for (int[] size : new int[][] {{1, 1}, {1000, 1}, {1, 1000}, {333, 777}, {127, 129}}) {
			BufferedImage image = new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_RGB);
			for (byte[] map : MapPixels.of(image, 2, 3)) for (byte number : map) assertTrue(MapPixels.color(number) == SEE_THROUGH || MapPixels.color(number) < 0x202020);
		}
	}
}
