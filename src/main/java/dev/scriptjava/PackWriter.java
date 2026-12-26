package dev.scriptjava;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Makes the resource pack. Each file gets the small JSON files around it that Minecraft wants, for everything a script can do
 * with it. So the pack only depends on what's in the folder, and not on the scripts.
 */
final class PackWriter {
	/** Bigger pictures can't be in a text. */
	static final int LARGEST_ICON = 256;
	/** What fits in a line. */
	private static final int TEXT_HEIGHT = 9;

	/** Letters that no language has. The first three are the same picture. */
	static final char ICON = '\uE000';
	static final char BIG_ICON = '\uE001';
	static final char BACKGROUND = '\uE002';
	/** They only move what comes after them: to the corner of a menu, and back to where its title goes. */
	static final char TO_CORNER = '\uE003';
	static final char TO_TITLE = '\uE004';

	/** Where the title of a menu is. */
	private static final int TITLE_X = 8;
	private static final int TITLE_ASCENT = 13;

	/** The game reads long sounds while it plays them, and keeps short ones in memory. */
	private static final int LONG_SOUND = 300_000;
	/** All files are from the same day, so that the same files are always the same pack. */
	private static final LocalDateTime DAY = LocalDateTime.of(1980, 1, 1, 0, 0);

	private static final String ASSETS = "assets/" + Marks.NAMESPACE + "/";
	private static final String ABOUT = """
			{"pack": {"description": "The pictures and sounds of this server",
			"pack_format": 46, "supported_formats": [46, 64], "min_format": 46, "max_format": 9999}}
			""";

	private final Map<String, byte[]> files = new TreeMap<>();
	private final Map<String, String> sounds = new TreeMap<>();

	PackWriter() {
		put("pack.mcmeta", ABOUT);
	}

	/** A file of a resource pack that someone made with something else. */
	void put(String path, byte[] content) {
		files.put(path, content);
	}

	private void put(String path, String text) {
		put(path, text.getBytes(StandardCharsets.UTF_8));
	}

	/**
	 * @param pictures finds the other pictures for a model
	 * @throws IllegalArgumentException when something is wrong with it
	 */
	void add(PackFile file, Function<String, PackFile> pictures) {
		switch (file.kind()) {
			case PICTURE -> addPicture(file);
			case MODEL -> addModel(file, pictures);
			case SOUND -> {
				put(ASSETS + "sounds/" + file.key() + ".ogg", file.content());
				sounds.put(file.key(), """
						{"sounds": [{"name": "%s:%s", "stream": %s}]}""".formatted(Marks.NAMESPACE, file.key(), file.content().length > LONG_SOUND));
			}
		}
	}

	private void addPicture(PackFile picture) {
		String key = picture.key();
		put(ASSETS + "textures/item/" + key + ".png", picture.content());
		if (picture.isFilm()) put(ASSETS + "textures/item/" + key + ".png.mcmeta", "{\"animation\": {\"frametime\": 2}}");
		addItem("flat/" + key, flatModel("generated", key));
		addItem("held/" + key, flatModel("handheld", key));
		if (picture.fitsInText()) put(ASSETS + "font/" + key + ".json", font(picture));
		if (picture.isArmor()) {
			String layer = "[{\"texture\": \"" + Marks.NAMESPACE + ":" + key + "\"}]";
			put(ASSETS + "equipment/" + key + ".json", """
					{"layers": {"humanoid": %1$s, "humanoid_leggings": %1$s, "wings": %1$s}}""".formatted(layer));
			for (String part : new String[] {"humanoid", "humanoid_leggings", "wings"}) {
				put(ASSETS + "textures/entity/equipment/" + part + "/" + key + ".png", picture.content());
			}
		}
	}

	/** Instead of the usual one, when someone wants it faster or in another order. */
	void animate(PackFile picture, byte[] description) {
		put(ASSETS + "textures/item/" + picture.key() + ".png.mcmeta", description);
	}

	private static String flatModel(String parent, String key) {
		return """
				{"parent": "minecraft:item/%s", "textures": {"layer0": "%s:item/%s"}}""".formatted(parent, Marks.NAMESPACE, key);
	}

	private void addItem(String name, String model) {
		put(ASSETS + "models/item/" + name + ".json", model);
		put(ASSETS + "items/" + name + ".json", """
				{"model": {"type": "minecraft:model", "model": "%s:item/%s"}}""".formatted(Marks.NAMESPACE, name));
	}

	private static String font(PackFile picture) {
		int height = picture.height();
		StringBuilder font = new StringBuilder("{\"providers\": [");
		font.append(letter(picture, ICON, Math.min(height, TEXT_HEIGHT), middle(Math.min(height, TEXT_HEIGHT)))).append(", ");
		font.append(letter(picture, BIG_ICON, height, middle(height)));
		if (height >= TITLE_ASCENT) {
			font.append(", ").append(letter(picture, BACKGROUND, height, TITLE_ASCENT));
			font.append(String.format(Locale.ROOT, ", {\"type\": \"space\", \"advances\": {\"\\u%04x\": %d, \"\\u%04x\": %d}}",
					(int) TO_CORNER, -TITLE_X, (int) TO_TITLE, TITLE_X - visibleWidth(picture) - 1));
		}
		return font.append("]}").toString();
	}

	private static String letter(PackFile picture, char letter, int height, int ascent) {
		return String.format(Locale.ROOT, "{\"type\": \"bitmap\", \"file\": \"%s:item/%s.png\", \"height\": %d, \"ascent\": %d, \"chars\": [\"\\u%04x\"]}",
				Marks.NAMESPACE, picture.key(), height, ascent, (int) letter);
	}

	/** How far up it has to go to be in the middle of the line. A capital letter is 7 pixels high. */
	private static int middle(int height) {
		return Math.min(height, (height + 7) / 2);
	}

	/** Like the game counts it: empty columns on the right don't take any room. */
	private static int visibleWidth(PackFile picture) {
		BufferedImage image = picture.image();
		for (int x = image.getWidth() - 1; x >= 0; x--) {
			for (int y = 0; y < image.getHeight(); y++) if (image.getRGB(x, y) >>> 24 != 0) return x + 1;
		}
		return 0;
	}

	/** Blockbench doesn't know what the pictures will be called, so their names have to change. */
	private void addModel(PackFile file, Function<String, PackFile> pictures) {
		JsonObject model;
		try {
			model = JsonParser.parseString(new String(file.content(), StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (JsonParseException | IllegalStateException e) {
			throw new IllegalArgumentException(file.name() + " isn't a model. In Blockbench it's File > Export > Export Block/Item Model.");
		}
		if (!model.has("elements") && !model.has("parent")) {
			throw new IllegalArgumentException(file.name() + " isn't a model for items. In Blockbench it's File > Export > Export Block/Item Model.");
		}
		if (model.get("textures") instanceof JsonObject textures) {
			String folder = file.name().substring(0, file.name().lastIndexOf('/') + 1);
			for (Map.Entry<String, JsonElement> texture : Map.copyOf(textures.asMap()).entrySet()) {
				if (!texture.getValue().isJsonPrimitive()) continue;
				String path = texture.getValue().getAsString();
				PackFile picture = path.startsWith("#") ? null : pictures.apply(folder + path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf(':')) + 1));
				if (picture != null) textures.addProperty(texture.getKey(), Marks.NAMESPACE + ":item/" + picture.key());
			}
		}
		addItem("model/" + file.key(), model.toString());
	}

	byte[] zip() {
		if (!sounds.isEmpty()) {
			put(ASSETS + "sounds.json", sounds.entrySet().stream().map(sound -> "\"" + sound.getKey() + "\": " + sound.getValue())
					.collect(Collectors.joining(",\n", "{", "}")));
		}
		ByteArrayOutputStream zip = new ByteArrayOutputStream();
		try (ZipOutputStream output = new ZipOutputStream(zip)) {
			for (Map.Entry<String, byte[]> file : files.entrySet()) {
				ZipEntry entry = new ZipEntry(file.getKey());
				entry.setTimeLocal(DAY);
				byte[] content = file.getValue();
				if (file.getKey().endsWith(".png") || file.getKey().endsWith(".ogg")) {
					// They're as small as they get.
					CRC32 sum = new CRC32();
					sum.update(content);
					entry.setMethod(ZipEntry.STORED);
					entry.setSize(content.length);
					entry.setCrc(sum.getValue());
				}
				output.putNextEntry(entry);
				output.write(content);
				output.closeEntry();
			}
		} catch (IOException e) {
			throw new IllegalStateException("Nothing is written to a disk here", e);
		}
		return zip.toByteArray();
	}
}
