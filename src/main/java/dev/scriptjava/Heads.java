package dev.scriptjava;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;

/** What heads look like. */
final class Heads {
	private static final Pattern PLAYER = Pattern.compile("\\w{1,16}");
	private static final Pattern PICTURE = Pattern.compile("(?:https?://textures\\.minecraft\\.net/texture/)?([0-9a-f]{32,64})");
	private static final Pattern TEXTURE = Pattern.compile("textures\\.minecraft\\.net/texture/[0-9a-f]+");

	private Heads() {}

	/** @param look the name of a player, or a picture from a website */
	static PlayerProfile profile(String look) {
		String texture = texture(look);
		if (texture == null) return Bukkit.createProfile(look);
		// The same picture always gets the same id. Otherwise two of these heads wouldn't stack.
		PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(texture.getBytes(StandardCharsets.UTF_8)));
		profile.setProperty(new ProfileProperty("textures", texture));
		return profile;
	}

	/** How Minecraft writes the picture. Null for the name of a player. */
	static String texture(String look) {
		String text = look.strip();
		if (PLAYER.matcher(text).matches()) return null;
		Matcher picture = PICTURE.matcher(text);
		if (picture.matches()) {
			String skin = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + picture.group(1) + "\"}}}";
			return Base64.getEncoder().encodeToString(skin.getBytes(StandardCharsets.UTF_8));
		}
		if (isTexture(text)) return text;
		throw new IllegalArgumentException("'" + look + "' isn't a head. Use the name of a player, or what minecraft-heads.com says at \"Value\".");
	}

	private static boolean isTexture(String text) {
		try {
			return TEXTURE.matcher(new String(Base64.getDecoder().decode(text), StandardCharsets.UTF_8)).find();
		} catch (IllegalArgumentException e) {
			return false;
		}
	}
}
