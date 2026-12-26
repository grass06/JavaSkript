package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import org.bukkit.Material;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The folder whose files players get in a resource pack. */
class PackFolderTest {
	private static final String OURS = "assets/script.java/";

	@TempDir
	Path home;
	private Path folder;
	private final List<String> logged = new ArrayList<>();
	private PackFolder pack;

	@BeforeEach
	void setUp() throws IOException {
		folder = Files.createDirectory(home.resolve("pack"));
		pack = new PackFolder(folder, logged::add);
	}

	/** @param visible how many columns aren't empty */
	private void picture(String name, int width, int height, int visible) throws IOException {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		for (int x = 0; x < visible; x++) image.setRGB(x, x % height, 0xffff0000);
		Files.createDirectories(folder.resolve(name).getParent());
		ImageIO.write(image, "png", folder.resolve(name).toFile());
	}

	private void picture(String name, int width, int height) throws IOException {
		picture(name, width, height, width);
	}

	private void write(String name, String text) throws IOException {
		Files.createDirectories(folder.resolve(name).getParent());
		Files.writeString(folder.resolve(name), text);
	}

	private Map<String, byte[]> files() throws IOException {
		Map<String, byte[]> files = new TreeMap<>();
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(pack.pack().zip()))) {
			for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) files.put(entry.getName(), zip.readAllBytes());
		}
		return files;
	}

	private JsonObject json(String path) throws IOException {
		byte[] content = files().get(path);
		assertTrue(content != null, () -> path + " isn't there");
		return JsonParser.parseString(new String(content, StandardCharsets.UTF_8)).getAsJsonObject();
	}

	private static String error(Runnable code) {
		return assertThrows(IllegalArgumentException.class, code::run).getMessage();
	}

	@Test
	void aPictureIsForItems() throws IOException {
		picture("Ruby Sword.png", 16, 16);
		assertTrue(pack.read());
		assertEquals(List.of("The resource pack for players is ready: 1 file, 3 KB."), logged);
		assertEquals("script.java:flat/ruby_sword", pack.model("Ruby Sword.png", Material.PAPER).toString());
		assertEquals("script.java:held/ruby_sword", pack.model("Ruby Sword.png", Material.IRON_SWORD).toString());
		assertEquals("script.java:held/ruby_sword", pack.model("Ruby Sword.png", Material.STICK).toString());
		assertEquals("{\"type\":\"minecraft:model\",\"model\":\"script.java:item/held/ruby_sword\"}",
				json(OURS + "items/held/ruby_sword.json").get("model").toString());
		assertEquals("{\"parent\":\"minecraft:item/handheld\",\"textures\":{\"layer0\":\"script.java:item/ruby_sword\"}}",
				json(OURS + "models/item/held/ruby_sword.json").toString());
		assertEquals("\"minecraft:item/generated\"", json(OURS + "models/item/flat/ruby_sword.json").get("parent").toString());
		assertArrayEquals(Files.readAllBytes(folder.resolve("Ruby Sword.png")), files().get(OURS + "textures/item/ruby_sword.png"));
		assertEquals("{\"description\":\"The pictures and sounds of this server\",\"pack_format\":46,\"supported_formats\":[46,64],\"min_format\":46,\"max_format\":9999}",
				json("pack.mcmeta").get("pack").toString());
		assertFalse(files().containsKey(OURS + "sounds.json"));
	}

	@Test
	void otherPicturesBecomePngs() throws IOException {
		ImageIO.write(new BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB), "jpg", folder.resolve("photo.jpg").toFile());
		pack.read();
		assertEquals("script.java:flat/photo", pack.model("photo.jpg", Material.PAPER).toString());
		assertEquals(20, ImageIO.read(new ByteArrayInputStream(files().get(OURS + "textures/item/photo.png"))).getWidth());
	}

	@Test
	void iconsAreInTheSizeOfText() throws IOException {
		picture("ranks/admin.png", 40, 16);
		picture("dot.png", 5, 5);
		pack.read();
		Component icon = Script.text("<red>" + pack.icon("ranks/admin.png", false) + " Steve");
		TextComponent letter = find(icon, "\uE000");
		assertEquals(Key.key("script.java:ranks/admin"), letter.font());
		assertEquals("\uE000 Steve", Script.plain(icon));
		assertEquals("[{\"type\":\"bitmap\",\"file\":\"script.java:item/ranks/admin.png\",\"height\":9,\"ascent\":8,\"chars\":[\"\uE000\"]},"
				+ "{\"type\":\"bitmap\",\"file\":\"script.java:item/ranks/admin.png\",\"height\":16,\"ascent\":11,\"chars\":[\"\uE001\"]},"
				+ "{\"type\":\"bitmap\",\"file\":\"script.java:item/ranks/admin.png\",\"height\":16,\"ascent\":13,\"chars\":[\"\uE002\"]},"
				+ "{\"type\":\"space\",\"advances\":{\"\uE003\":-8,\"\uE004\":-33}}]", json(OURS + "font/ranks/admin.json").get("providers").toString());
		assertEquals("[{\"type\":\"bitmap\",\"file\":\"script.java:item/dot.png\",\"height\":5,\"ascent\":5,\"chars\":[\"\uE000\"]},"
				+ "{\"type\":\"bitmap\",\"file\":\"script.java:item/dot.png\",\"height\":5,\"ascent\":5,\"chars\":[\"\uE001\"]}]",
				json(OURS + "font/dot.json").get("providers").toString());
		assertEquals("\uE001", Script.plain(Script.text(pack.icon("dot.png", true))));
	}

	/** The one with this text. */
	private static TextComponent find(Component text, String content) {
		if (text instanceof TextComponent here && here.content().equals(content)) return here;
		return text.children().stream().map(child -> find(child, content)).filter(found -> found != null).findFirst().orElse(null);
	}

	/** Otherwise the color of the text would be on top of it, and there'd be a second one behind it. */
	@Test
	void iconsKeepTheirColors() throws IOException {
		picture("coin.png", 9, 9);
		Component text = Script.text("<red>5 " + pack.icon("coin.png", false)).compact();
		TextComponent icon = find(text, "\uE000");
		assertEquals(NamedTextColor.WHITE, icon.color());
		assertEquals(ShadowColor.none(), icon.shadowColor());
	}

	@Test
	void aMenuHasAPictureBehindIt() throws IOException {
		picture("shop.png", 200, 168, 176);
		pack.read();
		assertEquals("\uE003\uE002\uE004", Script.plain(Script.text(pack.background("shop.png"))));
		// The picture starts at the corner, 8 to the left of the title, and the game adds 1 to its 176 columns.
		assertTrue(new String(files().get(OURS + "font/shop.json"), StandardCharsets.UTF_8).endsWith("{\"\\ue003\": -8, \"\\ue004\": -169}}]}"));
		picture("small.png", 12, 12);
		assertEquals("small.png is 12 x 12 pixels, and that's too small for behind a menu. A menu is 176 pixels wide.",
				error(() -> pack.background("small.png")));
	}

	@Test
	void bigPicturesDontFitInAText() throws IOException {
		picture("wall.png", 300, 200);
		pack.read();
		assertFalse(files().containsKey(OURS + "font/wall.json"));
		assertEquals("wall.png is 300 x 200 pixels, and that's too big. It can be 256 x 256 at most.", error(() -> pack.icon("wall.png", true)));
		assertEquals("script.java:flat/wall", pack.model("wall.png", Material.PAPER).toString());
	}

	@Test
	void armorIsPaintedInOneShape() throws IOException {
		picture("suit.png", 64, 32);
		picture("ruby.png", 16, 16);
		pack.read();
		assertEquals("script.java:suit", pack.armor("suit.png").toString());
		assertEquals("[{\"texture\":\"script.java:suit\"}]", json(OURS + "equipment/suit.json").getAsJsonObject("layers").get("humanoid_leggings").toString());
		for (String layer : List.of("humanoid", "humanoid_leggings", "wings")) {
			assertTrue(files().containsKey(OURS + "textures/entity/equipment/" + layer + "/suit.png"), layer);
		}
		assertFalse(files().containsKey(OURS + "equipment/ruby.json"));
		assertEquals("ruby.png is 16 x 16 pixels. What players wear needs a picture of 64 x 32 pixels, or 128 x 64 and so on, painted like"
				+ " Minecraft's own armor.", error(() -> pack.armor("ruby.png")));
	}

	@Test
	void soundsHaveNames() throws IOException {
		write("Boom.ogg", "OggS ...");
		write("music/long.ogg", "OggS" + "x".repeat(400_000));
		pack.read();
		assertEquals("script.java:boom", pack.sound("Boom.ogg").toString());
		JsonObject sounds = json(OURS + "sounds.json");
		assertEquals("{\"sounds\":[{\"name\":\"script.java:boom\",\"stream\":false}]}", sounds.get("boom").toString());
		assertEquals("{\"sounds\":[{\"name\":\"script.java:music/long\",\"stream\":true}]}", sounds.get("music/long").toString());
		assertEquals("OggS ...", new String(files().get(OURS + "sounds/boom.ogg"), StandardCharsets.UTF_8));
		assertEquals("Boom.ogg isn't a picture.", error(() -> pack.icon("Boom.ogg", false)));
	}

	@Test
	void modelsFindTheirPictures() throws IOException {
		picture("swords/Big Sword.png", 32, 32);
		picture("handle.png", 16, 16);
		write("swords/big.json", """
				{"textures": {"0": "Big Sword", "1": "custom/handle", "2": "minecraft:block/stone", "particle": "#0"}, "elements": []}""");
		pack.read();
		assertEquals("script.java:model/swords/big", pack.model("swords/big.json", Material.PAPER).toString());
		assertEquals("{\"0\":\"script.java:item/swords/big_sword\",\"1\":\"script.java:item/handle\",\"2\":\"minecraft:block/stone\",\"particle\":\"#0\"}",
				json(OURS + "models/item/model/swords/big.json").get("textures").toString());
		assertEquals("\"script.java:item/model/swords/big\"", json(OURS + "items/model/swords/big.json").getAsJsonObject("model").get("model").toString());
	}

	@Test
	void picturesBelowEachOtherMove() throws IOException {
		picture("fire.png", 16, 64);
		picture("slow.png", 16, 32);
		write("slow.png.mcmeta", "{\"animation\": {\"frametime\": 20}}");
		picture("still.png", 16, 20);
		pack.read();
		assertEquals("{\"animation\":{\"frametime\":2}}", json(OURS + "textures/item/fire.png.mcmeta").toString());
		assertEquals("{\"animation\":{\"frametime\":20}}", json(OURS + "textures/item/slow.png.mcmeta").toString());
		assertFalse(files().containsKey(OURS + "textures/item/still.png.mcmeta"));
		assertEquals(List.of("The resource pack for players is ready: 3 files, 6 KB."), logged);
	}

	@Test
	void aWholePackCanBeInThere() throws IOException {
		write("assets/minecraft/lang/en_us.json", "{\"block.minecraft.dirt\": \"Mud\"}");
		write("new/assets/minecraft/texts/end.txt", "The end");
		write("other/readme.json", "{\"elements\": []}");
		write("pack.mcmeta", """
				{"pack": {"description": "Mine", "pack_format": 80}, "overlays": {"entries": [{"directory": "new", "formats": 90}]}}""");
		pack.read();
		assertEquals("{\"block.minecraft.dirt\":\"Mud\"}", json("assets/minecraft/lang/en_us.json").toString());
		assertTrue(files().containsKey("new/assets/minecraft/texts/end.txt"));
		assertFalse(files().containsKey("other/readme.json"));
		assertTrue(files().containsKey(OURS + "items/model/other/readme.json"));
		assertEquals("\"Mine\"", json("pack.mcmeta").getAsJsonObject("pack").get("description").toString());
	}

	@Test
	void whatDoesntWorkIsLeftOut() throws IOException {
		picture("coin.png", 9, 9);
		write("broken.png", "not a picture");
		write("boom.mp3", "ID3");
		write("fake.ogg", "ID3");
		write("sword.bbmodel", "{}");
		write("list.json", "[1, 2]");
		write("other.json", "{\"a\": 1}");
		write("readme.txt", "Hello");
		write(".hidden/ruby.png", "nothing");
		write("Coin.jpg", "nothing");
		ImageIO.write(new BufferedImage(9, 9, BufferedImage.TYPE_INT_RGB), "gif", folder.resolve("coin.gif").toFile());
		pack.read();
		assertEquals(List.of("Coin.jpg isn't a picture that Java can read. Save it as a PNG file.",
				"boom.mp3 isn't an OGG file, and Minecraft only plays those.",
				"broken.png isn't a picture that Java can read. Save it as a PNG file.",
				"coin.png has the same name as another file for Minecraft, so it isn't there. Give it another name.",
				"fake.ogg isn't a real OGG file.",
				"list.json isn't a model. In Blockbench it's File > Export > Export Block/Item Model.",
				"other.json isn't a model for items. In Blockbench it's File > Export > Export Block/Item Model.",
				"sword.bbmodel is a project of Blockbench. Export it there: File > Export > Export Block/Item Model.",
				"The resource pack for players is ready: 1 file, 2 KB."), logged);
		assertEquals("boom.mp3 isn't an OGG file, and Minecraft only plays those.", error(() -> pack.sound("boom.mp3")));
		assertEquals("readme.txt isn't something that Minecraft can use. It takes pictures (PNG), sounds (OGG) and models from Blockbench (JSON).",
				error(() -> pack.icon("readme.txt", false)));
	}

	@Test
	void missingFilesAreExplained() throws IOException {
		assertEquals("There's no \"ruby.png\" in the folder plugins/script.java/pack. It has no files yet.", error(() -> pack.model("ruby.png", Material.PAPER)));
		picture("coin.png", 9, 9);
		picture("a/logo.png", 9, 9);
		pack.read();
		assertEquals("There's no \"ruby.png\" in the folder plugins/script.java/pack. It has a/logo.png, coin.png.",
				error(() -> pack.model("ruby.png", Material.PAPER)));
		Files.createDirectory(home.resolve("pictures"));
		Files.writeString(home.resolve("pictures/ruby.png"), "");
		assertEquals("There's no \"ruby.png\" in the folder plugins/script.java/pack. It's in the folder pictures, but that one is for maps.",
				error(() -> pack.model("ruby.png", Material.PAPER)));
	}

	@Test
	void itNoticesChanges() throws IOException, InterruptedException {
		assertFalse(pack.read());
		assertNull(pack.pack());
		assertEquals(List.of(), logged);
		picture("coin.png", 9, 9);
		// A script can be faster than the pack.
		assertEquals("script.java:flat/coin", pack.model("coin.png", Material.PAPER).toString());
		assertFalse(look(), "someone can still be copying it");
		assertTrue(look());
		PackFolder.Pack first = pack.pack();
		assertEquals(40, first.hash().length());
		assertFalse(look());
		assertFalse(pack.read());
		assertEquals(first, pack.pack());

		PackFolder same = new PackFolder(folder, logged::add);
		same.read();
		assertEquals(first.hash(), same.pack().hash(), "the same files make the same pack");

		picture("coin.png", 10, 10);
		look();
		assertTrue(look());
		assertNotEquals(first.hash(), pack.pack().hash());
		Files.delete(folder.resolve("coin.png"));
		look();
		assertTrue(look());
		assertNull(pack.pack());
		assertEquals("There's no resource pack for players any more.", logged.getLast());
	}

	private boolean look() throws InterruptedException {
		// It waits a while between two looks.
		Thread.sleep(200);
		return pack.lookForChanges();
	}
}
