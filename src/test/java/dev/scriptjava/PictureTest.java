package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.MapPixels;
import dev.scriptjava.internal.ScriptClassLoader;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Pictures on maps. */
class PictureTest extends RunningScriptTest {
	private static final int RED = 0xffff0000;
	private static final int GREEN = 0xff007c00;

	@TempDir
	Path folder;
	private Path pictures;
	private final FakeWorld world = new FakeWorld("world");
	private final Location corner = world.at(10, 64, 20);

	@BeforeEach
	void setUpFolder() throws IOException {
		platform.folder = folder;
		pictures = Files.createDirectory(folder.resolve("pictures"));
		Script.vars.delete("picture-maps");
	}

	private static BufferedImage image(int width, int height, int color) {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		int[] colors = new int[width * height];
		Arrays.fill(colors, color);
		image.setRGB(0, 0, width, height, colors, 0, width);
		return image;
	}

	private void save(String file, int width, int height, int color) throws IOException {
		ImageIO.write(image(width, height, color), "png", pictures.resolve(file).toFile());
	}

	private List<byte[]> shown() {
		return platform.maps.stream().map(map -> map.pixels).toList();
	}

	private List<String> places() {
		return platform.spawned.stream().filter(entity -> entity.there)
				.map(entity -> entity.place.getBlockX() + " " + entity.place.getBlockY() + " " + entity.place.getBlockZ() + " " + entity.changes.get("side")
						+ " " + entity.changes.get("item")).toList();
	}

	private static String error(Runnable code) {
		return assertThrows(IllegalArgumentException.class, code::run).getMessage();
	}

	@Test
	void aFileHangsOnAWall() throws Throwable {
		save("logo.png", 200, 100, RED);
		TestScript script = start(_ -> {});
		Picture logo = script.picture("logo.png", 2);
		assertEquals(2, logo.width());
		assertEquals(1, logo.height());
		logo.hang(corner.clone().add(0.5, 0.9, 0.2), BlockFace.SOUTH);
		assertEquals(List.of("10 64 20 SOUTH map 1", "11 64 20 SOUTH map 2"), places());
		Map<String, Object> frame = platform.spawned.getFirst().changes;
		for (String is : List.of("setFixed", "setInvulnerable")) assertEquals(true, frame.get(is), is);
		for (String isnt : List.of("setVisible", "setPersistent")) assertEquals(false, frame.get(isnt), isnt);
		assertEquals("ItemFrame", platform.spawned.getFirst().entity().toString());
		platform.tick(1);
		byte[] red = MapPixels.of(image(1, 1, RED), 1, 1).getFirst();
		assertArrayEquals(red, shown().get(0));
		assertArrayEquals(red, shown().get(1));
		assertSame(logo, script.picture("logo.png", 2));
		assertEquals(List.of(), platform.logged());
		runtime.close();
		assertEquals(List.of(), places());
		assertTrue(platform.maps.stream().allMatch(map -> map.stopped));
	}

	/** The top left corner stays at its place, and the picture goes to the right for whoever looks at it. */
	@Test
	void itCanLookInFourDirections() throws Throwable {
		TestScript script = start(_ -> {});
		Picture picture = script.picture("red", image(2, 2, RED), 2);
		Map.of(BlockFace.SOUTH, "11 64 20", BlockFace.NORTH, "9 64 20", BlockFace.EAST, "10 64 19", BlockFace.WEST, "10 64 21").forEach((side, second) -> {
			platform.spawned.clear();
			picture.hang(corner, side);
			assertEquals("10 64 20 " + side + " map 1", places().get(0));
			assertEquals(second + " " + side + " map 2", places().get(1));
			assertEquals("10 63 20 " + side + " map 3", places().get(2));
			assertEquals(second.replace("64", "63") + " " + side + " map 4", places().get(3));
		});
		assertEquals("A picture can look to the north, east, south or west, but not up.", error(() -> picture.hang(corner, BlockFace.UP)));
		assertEquals("A picture can look to the north, east, south or west, but not north east.",
				error(() -> picture.hang(corner, BlockFace.NORTH_EAST)));
	}

	@Test
	void itSaysWhatIsWrong() throws Throwable {
		TestScript script = start(_ -> {});
		assertEquals("There's no \"logo.png\" in the folder plugins/script.java/pictures. It has no pictures yet.", error(() -> script.picture("logo.png", 1)));
		save("map.png", 10, 100, RED);
		save("Logo.png", 10, 10, RED);
		assertEquals("There's no \"logo\" in the folder plugins/script.java/pictures. It has Logo.png, map.png.", error(() -> script.picture("logo", 1)));
		assertEquals("A picture has to be at least 1 map wide.", error(() -> script.picture("map.png", 0)));
		assertEquals("That's 4 x 40 = 160 maps, and a picture can have 100 at most. Make it less wide.", error(() -> script.picture("map.png", 4)));
		Files.writeString(pictures.resolve("text.png"), "Hello");
		Files.createFile(pictures.resolve("empty.png"));
		for (String file : List.of("text.png", "empty.png")) {
			assertEquals("\"" + file + "\" isn't a picture that Java can read. Save it as a PNG or JPG file.", error(() -> script.picture(file, 1)));
		}
		assertEquals(List.of(), platform.maps);
	}

	/** Its size can be read, so that only shows later. */
	@Test
	void aFileCanBeBroken() throws Throwable {
		save("half.png", 300, 300, RED);
		byte[] all = Files.readAllBytes(pictures.resolve("half.png"));
		Files.write(pictures.resolve("half.png"), Arrays.copyOf(all, 60));
		TestScript script = start(_ -> {});
		script.picture("half.png", 1).hang(corner, BlockFace.NORTH);
		platform.tick(1);
		assertNull(shown().getFirst());
		assertEquals(1, platform.logs.size());
		assertEquals("Error in Test.java (picture): IllegalArgumentException: \"half.png\" isn't a picture that Java can read. Save it as a PNG or JPG file.",
				platform.logged().getFirst().lines().findFirst().orElseThrow());
	}

	/** Players can have some of them in their inventory. */
	@Test
	void theMapsAreTheSameAfterAReload() throws Throwable {
		save("logo.png", 100, 200, RED);
		start(script -> script.picture("logo.png", 1));
		assertEquals(List.of(1, 2), platform.maps.stream().map(PictureMap::id).toList());
		runtime.close();
		platform.maps.clear();
		ScriptRuntime next = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(next, script -> {
			script.picture("logo.png", 1);
			script.picture("logo.png", 2);
		});
		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), platform.maps.stream().map(PictureMap::id).toList());
		assertEquals(List.of(1, 2), Script.vars.getList("picture-maps.Test.logo_png 1"));
	}

	@Test
	void codeCanDrawAndChangeIt() throws Throwable {
		TestScript script = start(_ -> {});
		BufferedImage image = image(3, 3, RED);
		Picture picture = script.picture("state", image, 1);
		image.setRGB(1, 1, GREEN);
		platform.tick(1);
		assertArrayEquals(MapPixels.of(image(3, 3, RED), 1, 1).getFirst(), shown().getFirst());
		assertSame(picture, script.picture("state", image, 1));
		platform.tick(1);
		assertArrayEquals(MapPixels.of(image, 1, 1).getFirst(), shown().getFirst());
		assertEquals(1, platform.maps.size());
		assertNotEquals(picture, script.picture("state", image, 2));
	}

	/** Working it out takes a while, and a big one takes longer than a small one. */
	@Test
	void theNewestOneCounts() throws Throwable {
		platform.deferAsync = true;
		TestScript script = start(_ -> {});
		script.picture("state", image(1, 1, RED), 1);
		script.picture("state", image(1, 1, GREEN), 1);
		platform.finishNewestAsyncFirst();
		platform.tick(1);
		assertArrayEquals(MapPixels.of(image(1, 1, GREEN), 1, 1).getFirst(), shown().getFirst());
	}

	@Test
	void theLastOneAtAPlaceStays() throws Throwable {
		TestScript script = start(_ -> {});
		Picture red = script.picture("red", image(1, 1, RED), 1).hang(corner, BlockFace.SOUTH);
		script.picture("red", image(1, 1, RED), 1).hang(corner, BlockFace.SOUTH);
		assertEquals(1, platform.spawned.size());
		red.hang(corner, BlockFace.NORTH);
		assertEquals(List.of("10 64 20 SOUTH map 1", "10 64 20 NORTH map 1"), places());
		script.picture("green", image(1, 1, GREEN), 1).glowing().hang(corner, BlockFace.SOUTH);
		assertEquals(List.of("10 64 20 NORTH map 1", "10 64 20 SOUTH map 2"), places());
		assertEquals("GlowItemFrame", platform.spawned.getLast().entity().toString());
		assertEquals(Map.of("Also", List.of("2 pictures")), runtime.parts());
		red.remove();
		assertEquals(List.of("10 64 20 SOUTH map 2"), places());
		assertEquals(Map.of("Also", List.of("1 picture")), runtime.parts());
		platform.tick(20);
		assertEquals(1, places().size());
	}

	@Test
	void nobodyCanBreakIt() throws Throwable {
		TestScript script = start(_ -> {});
		script.picture("red", image(1, 1, RED), 1).hang(corner, BlockFace.SOUTH);
		HangingBreakEvent ours = new HangingBreakEvent((Hanging) platform.spawned.getFirst().entity(), HangingBreakEvent.RemoveCause.ENTITY);
		platform.fire(ours);
		assertTrue(ours.isCancelled());
		HangingBreakEvent other = new HangingBreakEvent((Hanging) new FakeEntity(ItemFrame.class, corner).entity(), HangingBreakEvent.RemoveCause.ENTITY);
		platform.fire(other);
		assertFalse(other.isCancelled());
	}

	@Test
	void playersCanHaveTheMaps() throws Throwable {
		TestScript script = start(_ -> {});
		assertEquals(List.of("map 1 red"), script.picture("red", image(1, 1, RED), 1).items().stream().map(Object::toString).toList());
		assertEquals(List.of("map 2 tall (row 1, number 1)", "map 3 tall (row 1, number 2)", "map 4 tall (row 2, number 1)", "map 5 tall (row 2, number 2)"),
				script.picture("tall", image(1, 1, RED), 2).items().stream().map(Object::toString).toList());
	}
}
