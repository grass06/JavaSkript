package dev.scriptjava;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * The data pack with the biomes of scripts, in the folder of the main world. The server reads it when it starts.
 *
 * <p>With a file that Minecraft doesn't understand, a server doesn't start. That can happen after an update, so the files are
 * in a folder that only counts for the version they were made for. The next versions ignore it, and scripts write new ones.
 */
final class BiomePack {
	private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final String FOLDER = "format-";

	private final Platform platform;
	private final Path pack;
	/** Every version of Minecraft where data packs changed has a higher number. */
	private final int format;

	BiomePack(Platform platform) {
		this.platform = platform;
		pack = platform.levelFolder().resolve("datapacks").resolve(Marks.NAMESPACE);
		JsonObject version = JsonParser.parseString(platform.gameFile("version.json")).getAsJsonObject();
		format = version.getAsJsonObject("pack_version").get("data_major").getAsInt();
	}

	/** @return whether it's different from the one that was there */
	boolean write(String name, JsonObject biome) throws IOException {
		boolean isNew = write(file(name), biome);
		if (write(pack.resolve("pack.mcmeta"), description())) deleteOldFolders();
		return isNew;
	}

	/** Whether the file is older than the start of the server. */
	boolean wasThereAtStart(String name) {
		try {
			return Files.getLastModifiedTime(file(name)).toMillis() < platform.startMillis();
		} catch (IOException e) {
			return false;
		}
	}

	private Path file(String name) {
		return pack.resolve(FOLDER + format).resolve("data").resolve(Marks.NAMESPACE).resolve("worldgen").resolve("biome").resolve(name + ".json");
	}

	private JsonObject description() {
		JsonObject about = new JsonObject();
		about.addProperty("description", "The biomes of your scripts");
		about.addProperty("min_format", format);
		about.addProperty("max_format", 9999);
		JsonObject folder = new JsonObject();
		folder.addProperty("directory", FOLDER + format);
		folder.addProperty("min_format", format);
		folder.addProperty("max_format", format);
		JsonArray folders = new JsonArray();
		folders.add(folder);
		JsonObject overlays = new JsonObject();
		overlays.add("entries", folders);
		JsonObject description = new JsonObject();
		description.add("pack", about);
		description.add("overlays", overlays);
		return description;
	}

	private static boolean write(Path file, JsonObject content) throws IOException {
		String text = JSON.toJson(content);
		if (Files.exists(file) && Files.readString(file).equals(text)) return false;
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
		return true;
	}

	private void deleteOldFolders() throws IOException {
		List<Path> old;
		try (Stream<Path> files = Files.list(pack)) {
			old = files.filter(file -> file.getFileName().toString().matches(FOLDER + "\\d+"))
					.filter(file -> !file.getFileName().toString().equals(FOLDER + format)).toList();
		}
		for (Path folder : old) Worlds.deleteFiles(folder);
	}
}
