package dev.scriptjava;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** The pictures of one script. */
final class Pictures {
	/** The variable with the numbers of the maps, so that a picture has the same ones after a reload. */
	private static final String MAPS = "picture-maps";

	private final ScriptRuntime script;
	/** By their names and how wide they are. */
	private final Map<String, Picture> all = new HashMap<>();

	Pictures(ScriptRuntime script) {
		this.script = script;
	}

	/** One from a file. Only its size is read right away. */
	Picture get(String file, int width) {
		Picture known = all.get(key(file, width));
		if (known != null) return known;
		Path path = script.platform().folder("pictures").resolve(file);
		if (!Files.isRegularFile(path)) throw new IllegalArgumentException(missing(file, path));
		int[] size = size(file, path);
		Picture picture = add(file, width, size[0], size[1]);
		picture.show(() -> {
			try {
				BufferedImage image = ImageIO.read(path.toFile());
				if (image != null) return image;
			} catch (IOException e) {
				// The start of the file was right, but not the rest.
			}
			throw unreadable(file);
		});
		return picture;
	}

	/** One that a script made. When there's one with this name already, it changes. */
	Picture get(String name, BufferedImage image, int width) {
		Picture picture = all.get(key(name, width));
		if (picture == null) picture = add(name, width, image.getWidth(), image.getHeight());
		// The script can go on drawing.
		BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = copy.createGraphics();
		graphics.drawImage(image, 0, 0, null);
		graphics.dispose();
		picture.show(() -> copy);
		return picture;
	}

	private Picture add(String name, int width, int imageWidth, int imageHeight) {
		int height = Picture.height(imageWidth, imageHeight, width);
		String variable = String.join(".", MAPS, script.name(), key(name, width).replace('.', '_'));
		List<Integer> before = Script.vars.getList(variable, Integer.class);
		List<PictureMap> maps = new ArrayList<>();
		for (int i = 0; i < width * height; i++) maps.add(script.platform().pictureMap(i < before.size() ? before.get(i) : null));
		List<Integer> now = maps.stream().map(PictureMap::id).toList();
		if (!now.equals(before)) Script.vars.set(variable, now);
		Picture picture = new Picture(script, name, width, height, maps);
		all.put(key(name, width), picture);
		return picture;
	}

	private static String key(String name, int width) {
		return name + " " + width;
	}

	private static String missing(String file, Path path) {
		List<String> others = List.of();
		if (Files.isDirectory(path.getParent())) {
			try (Stream<Path> files = Files.list(path.getParent())) {
				others = files.filter(Files::isRegularFile).map(other -> other.getFileName().toString()).sorted().toList();
			} catch (IOException e) {
				// Then the message is just shorter.
			}
		}
		return "There's no \"" + file + "\" in the folder plugins/script.java/pictures. " + (others.isEmpty() ? "It has no pictures yet."
				: others.stream().collect(Collectors.joining(", ", "It has ", ".")));
	}

	/** Reading all of a big picture takes a while, but its size is at the start. */
	private static int[] size(String file, Path path) {
		try (ImageInputStream input = ImageIO.createImageInputStream(path.toFile())) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) throw unreadable(file);
			ImageReader reader = readers.next();
			try {
				reader.setInput(input);
				return new int[] {reader.getWidth(0), reader.getHeight(0)};
			} finally {
				reader.dispose();
			}
		} catch (IOException e) {
			throw unreadable(file);
		}
	}

	private static IllegalArgumentException unreadable(String file) {
		return new IllegalArgumentException("\"" + file + "\" isn't a picture that Java can read. Save it as a PNG or JPG file.");
	}

	void stop() {
		all.values().forEach(Picture::stop);
	}
}
