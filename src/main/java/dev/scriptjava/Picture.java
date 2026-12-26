package dev.scriptjava;

import dev.scriptjava.internal.MapPixels;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;

/**
 * A picture on maps: {@code picture("logo.png", 3).hang(place, BlockFace.SOUTH)}. It hangs there as long as the script runs,
 * and {@link #items} gives you the maps for players.
 */
public final class Picture {
	/** The game of a player gets all of them at once when it comes near. */
	private static final int MOST_MAPS = 100;
	/** Big ones need a lot of memory, so it's one after the other. */
	private static final Object WORKING = new Object();

	private final ScriptRuntime script;
	private final String name;
	private final int width;
	private final int height;
	/** Row by row. */
	private final List<PictureMap> maps;
	private boolean glowing;
	/** Counts what it had to show. */
	private int newest;

	Picture(ScriptRuntime script, String name, int width, int height, List<PictureMap> maps) {
		this.script = script;
		this.name = name;
		this.width = width;
		this.height = height;
		this.maps = maps;
	}

	/** How many maps high a picture has to be when it's so many maps wide. */
	static int height(int imageWidth, int imageHeight, int width) {
		if (width < 1) throw new IllegalArgumentException("A picture has to be at least 1 map wide.");
		long height = Math.max(1, Math.round((double) width * imageHeight / imageWidth));
		if (width * height > MOST_MAPS) {
			throw new IllegalArgumentException("That's " + width + " x " + height + " = " + width * height + " maps, and a picture can have "
					+ MOST_MAPS + " at most. Make it less wide.");
		}
		return (int) height;
	}

	/** Works out what's on each map, on another thread, and shows it. */
	void show(Callable<BufferedImage> image) {
		StackTraceElement[] place = new Throwable().getStackTrace();
		int number = ++newest;
		script.async("picture", () -> {
			List<byte[]> pixels;
			try {
				synchronized (WORKING) {
					pixels = MapPixels.of(image.call(), width, height);
				}
			} catch (Exception e) {
				e.setStackTrace(place);
				throw e;
			}
			script.later("picture", 0, () -> {
				// Another one can be done before this one.
				if (number != newest) return;
				for (int i = 0; i < pixels.size(); i++) maps.get(i).show(pixels.get(i));
			});
		});
	}

	/** How many maps wide it is. */
	public int width() {
		return width;
	}

	/** How many maps high it is. That comes from its shape. */
	public int height() {
		return height;
	}

	/** Makes it bright when it's dark. Write this before {@link #hang}. */
	public Picture glowing() {
		glowing = true;
		return this;
	}

	/**
	 * Hangs it up, until the script stops: {@code picture("logo.png", 3).hang(place, BlockFace.SOUTH)}. What a script hung
	 * up at the same place before goes away.
	 *
	 * @param corner the block in front of the wall where the top left corner goes. It doesn't need a wall.
	 * @param side where it looks: one that looks to the south is for players who look to the north
	 */
	public Picture hang(Location corner, BlockFace side) {
		BlockFace right = switch (side) {
			case SOUTH -> BlockFace.EAST;
			case WEST -> BlockFace.SOUTH;
			case NORTH -> BlockFace.WEST;
			case EAST -> BlockFace.NORTH;
			default -> throw new IllegalArgumentException("A picture can look to the north, east, south or west, but not "
					+ side.name().toLowerCase(Locale.ROOT).replace('_', ' ') + ".");
		};
		for (int i = 0; i < maps.size(); i++) {
			Location place = corner.toBlockLocation().add(right.getDirection().multiply(i % width)).subtract(0, i / width, 0);
			script.hang(new PictureFrame(script, place, side, this, i, maps.get(i), glowing));
		}
		return this;
	}

	/** Its maps, to give them to players: {@code player.give(logo.items())}. The ones of the top row come first. */
	public List<ItemStack> items() {
		return IntStream.range(0, maps.size()).mapToObj(i -> maps.get(i).item(Component.text(maps.size() == 1 ? name
				: name + " (row " + (i / width + 1) + ", number " + (i % width + 1) + ")"))).toList();
	}

	/** Takes it off the walls. The maps that players have still show it. */
	public void remove() {
		script.takeDown(this);
	}

	void stop() {
		maps.forEach(PictureMap::stop);
	}
}
