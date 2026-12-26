package dev.scriptjava;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * A file that scripts can use from the folder "pack".
 *
 * @param name how scripts call it, like "ranks/Admin.png"
 * @param key what it's called in the resource pack, like "ranks/admin". Minecraft only allows small letters there
 * @param width in pixels, and 0 when it's no picture
 * @param content how it goes into the resource pack
 */
record PackFile(String name, Kind kind, String key, int width, int height, byte[] content) {
	enum Kind {
		PICTURE,
		/** A 3D model from Blockbench. */
		MODEL,
		SOUND
	}

	private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
	/** Where a PNG file says how big it is. */
	private static final int PNG_WIDTH = 16;
	private static final int PNG_HEIGHT = 20;

	/** @throws IllegalArgumentException when Minecraft can't use it, with the reason */
	static PackFile of(String name, byte[] content) {
		int dot = name.lastIndexOf('.');
		String ending = name.substring(dot + 1).toLowerCase(Locale.ROOT);
		String key = (dot < 0 ? name : name.substring(0, dot)).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
		return switch (ending) {
			case "png", "jpg", "jpeg", "gif", "bmp" -> picture(name, key, content);
			case "ogg" -> {
				if (!startsWith(content, "OggS".getBytes())) throw new IllegalArgumentException(name + " isn't a real OGG file.");
				yield new PackFile(name, Kind.SOUND, key, 0, 0, content);
			}
			case "json" -> new PackFile(name, Kind.MODEL, key, 0, 0, content);
			case "mp3", "wav", "flac", "m4a" -> throw new IllegalArgumentException(name + " isn't an OGG file, and Minecraft only plays those.");
			case "bbmodel" -> throw new IllegalArgumentException(name + " is a project of Blockbench. Export it there: File > Export > Export Block/Item Model.");
			default -> throw new IllegalArgumentException(name + " isn't something that Minecraft can use."
					+ " It takes pictures (PNG), sounds (OGG) and models from Blockbench (JSON).");
		};
	}

	private static PackFile picture(String name, String key, byte[] content) {
		byte[] png = content;
		if (!startsWith(content, PNG)) {
			BufferedImage image = read(name, content);
			ByteArrayOutputStream written = new ByteArrayOutputStream();
			try {
				ImageIO.write(image, "png", written);
			} catch (IOException e) {
				throw unreadable(name);
			}
			png = written.toByteArray();
		}
		if (png.length < PNG_HEIGHT + 4) throw unreadable(name);
		return new PackFile(name, Kind.PICTURE, key, number(png, PNG_WIDTH), number(png, PNG_HEIGHT), png);
	}

	/** Its pixels. */
	BufferedImage image() {
		return read(name, content);
	}

	private static BufferedImage read(String name, byte[] content) {
		try {
			BufferedImage image = ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(content)));
			if (image != null) return image;
		} catch (IOException | RuntimeException e) {
			// The message is the same.
		}
		throw unreadable(name);
	}

	private static IllegalArgumentException unreadable(String name) {
		return new IllegalArgumentException(name + " isn't a picture that Java can read. Save it as a PNG file.");
	}

	private static boolean startsWith(byte[] content, byte[] start) {
		return content.length >= start.length && Arrays.equals(content, 0, start.length, start, 0, start.length);
	}

	private static int number(byte[] content, int at) {
		return (content[at] & 0xFF) << 24 | (content[at + 1] & 0xFF) << 16 | (content[at + 2] & 0xFF) << 8 | content[at + 3] & 0xFF;
	}

	/** Whether it can be in a text. The game keeps those on sheets of this size. */
	boolean fitsInText() {
		return kind == Kind.PICTURE && width <= PackWriter.LARGEST_ICON && height <= PackWriter.LARGEST_ICON;
	}

	/** Whether it's painted like Minecraft's own armor. */
	boolean isArmor() {
		return kind == Kind.PICTURE && width == 2 * height && width % 64 == 0;
	}

	/** Whether it has several pictures below each other. */
	boolean isFilm() {
		return kind == Kind.PICTURE && height > width && height % width == 0;
	}

	String size() {
		return width + " x " + height + " pixels";
	}
}
