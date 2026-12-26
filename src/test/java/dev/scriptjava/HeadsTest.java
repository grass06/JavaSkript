package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Heads with a picture from a website. */
class HeadsTest {
	private static final String PICTURE = "b1dd4fe4a429abd665dfdb3e21321d6efa6a6b5e7b956db9c5d59c9efab25";
	private static final String SKIN = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + PICTURE + "\"}}}";
	private static final String VALUE = base64(SKIN);

	private static String base64(String text) {
		return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void everythingFromTheWebsiteWorks() {
		assertEquals(VALUE, Heads.texture(VALUE));
		assertEquals(VALUE, Heads.texture(" " + VALUE + "\n"));
		assertEquals(VALUE, Heads.texture(PICTURE));
		assertEquals(VALUE, Heads.texture("http://textures.minecraft.net/texture/" + PICTURE));
		assertEquals(VALUE, Heads.texture("https://textures.minecraft.net/texture/" + PICTURE));
	}

	@Test
	void namesOfPlayersHaveNoTexture() {
		for (String name : List.of("Notch", "jeb_", "x")) assertNull(Heads.texture(name));
	}

	@Test
	void somethingElseIsAMistake() {
		for (String wrong : List.of("", "a globe", base64("{}"), VALUE.substring(0, 60), "https://minecraft-heads.com/custom-heads/head/2984-globe")) {
			assertEquals("'" + wrong + "' isn't a head. Use the name of a player, or what minecraft-heads.com says at \"Value\".",
					assertThrows(IllegalArgumentException.class, () -> Heads.texture(wrong)).getMessage());
		}
	}
}
