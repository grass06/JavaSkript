package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What scripts do with the files in the folder "pack". */
class TextureTest extends RunningScriptTest {
	@TempDir
	Path folder;
	private final FakeSender steve = FakeSender.player("Steve");
	private final Player player = steve.player();

	@BeforeEach
	void setUpPack() throws IOException {
		picture("ruby.png", 16, 16);
		picture("suit.png", 64, 32);
		picture("shop.png", 176, 168);
		Files.writeString(folder.resolve("tada.ogg"), "OggS ...");
		PackFolder.current = new PackFolder(folder, _ -> {});
		PackFolder.current.read();
	}

	@AfterEach
	void close() {
		runtime.close();
		PackFolder.current = null;
	}

	private void picture(String name, int width, int height) throws IOException {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		for (int x = 0; x < width; x++) image.setRGB(x, 0, 0xffff0000);
		ImageIO.write(image, "png", folder.resolve(name).toFile());
	}

	private static String error(Runnable code) {
		return assertThrows(RuntimeException.class, code::run).getMessage();
	}

	@Test
	void itemsHaveTheirOwnLook() throws IOException {
		FakeItem ruby = new FakeItem("ruby");
		assertSame(ruby, Script.texture(ruby, "ruby.png"));
		assertEquals("script.java:flat/ruby", ruby.look.toString());
		ruby.type = Material.IRON_SWORD;
		assertEquals("script.java:held/ruby", ((FakeItem) Script.texture(ruby, "ruby.png")).look.toString());
		// From a pack that someone made with something else.
		assertEquals("mypack:swords/ruby", ((FakeItem) Script.texture(ruby, "mypack:swords/ruby")).look.toString());
		assertEquals("Nothing in a resource pack can be called \"My Pack:ruby\". It looks like mypack:ruby, with small letters.",
				error(() -> Script.texture(ruby, "My Pack:ruby")));
		assertEquals("There's no \"rubin.png\" in the folder plugins/script.java/pack. It has ruby.png, shop.png, suit.png, tada.ogg.",
				error(() -> Script.texture(ruby, "rubin.png")));
		assertEquals("tada.ogg isn't a picture.", error(() -> Script.texture(ruby, "tada.ogg")));
		// It's there at once, also when nobody has it yet.
		picture("new.png", 16, 16);
		assertEquals("script.java:flat/new", ((FakeItem) Script.texture(new FakeItem("new"), "new.png")).look.toString());
	}

	@Test
	void ownItemsCanBeWorn() throws Throwable {
		start(script -> {
			FakeItem crown = (FakeItem) script.customItem("crown", new FakeItem("gold")).texture("ruby.png").wearable(EquipmentSlot.HEAD).item();
			assertEquals("script.java:flat/ruby", crown.look.toString());
			assertEquals(EquipmentSlot.HEAD, crown.slot);
			assertNull(crown.armor);
			FakeItem suit = (FakeItem) script.customItem("suit", new FakeItem("paper")).wearable(EquipmentSlot.CHEST).armor("suit.png").item();
			assertEquals("script.java:suit", suit.armor.toString());
			assertEquals("Nobody can wear a STONE. Take a piece of armor, or use .wearable(EquipmentSlot.CHEST) first.",
					error(() -> script.customItem("pants", new FakeItem("paper")).armor("suit.png")));
			assertEquals("ruby.png is 16 x 16 pixels. What players wear needs a picture of 64 x 32 pixels, or 128 x 64 and so on, painted like Minecraft's own armor.",
					error(() -> script.customItem("pants", new FakeItem("paper")).armor("ruby.png")));
		});
	}

	@Test
	void picturesAreInTexts() throws Throwable {
		Script.send(player, Script.icon("ruby.png") + " 5 rubies");
		assertEquals(List.of(" 5 rubies"), steve.messages());
		assertEquals("", Script.plain(Script.text(Script.bigIcon("ruby.png"))));
		start(script -> script.menu(Script.background("shop.png") + "Shop", 3).open(player));
		assertEquals("Shop", FakeSender.plain(steve.open.title));
	}

	@Test
	void soundsPlay() {
		Script.sound(player, "tada.ogg");
		Script.sound(player, "tada.ogg", 0.5, 2);
		Script.sound(player, "mypack:boom");
		Script.sound(player, Sound.ENTITY_PLAYER_LEVELUP);
		assertEquals(List.of("sound tada 1.0 1.0 from Steve", "sound tada 0.5 2.0 from Steve", "sound boom 1.0 1.0 from Steve",
				"sound entity.player.levelup 1.0 1.0 from Steve"), steve.shown);
		FakeWorld world = new FakeWorld("world");
		Script.sound(world.at(1, 2, 3), "tada.ogg");
		Script.sound(world.at(1, 2, 3), "tada.ogg", 2, 0.5);
		assertEquals(List.of("script.java:tada 1.0 1.0 at 1 2 3", "script.java:tada 2.0 0.5 at 1 2 3"), world.sounds);
		assertEquals("ruby.png isn't a sound. Minecraft plays OGG files.", error(() -> Script.sound(player, "ruby.png")));
	}
}
