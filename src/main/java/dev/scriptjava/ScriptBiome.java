package dev.scriptjava;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Keyed;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.SpawnCategory;

/**
 * A biome of your own, with its own sky, fog, water, weather, sounds and mobs. Make one with {@code customBiome("moon")}, and
 * say what's different from the plains: {@code .sky("#000000").stars().noMobs()}. Colors are written like {@code "#3b1c78"}
 * or {@code "dark_purple"}.
 *
 * <p>Minecraft only reads biomes when the server starts. So a new one needs one restart, and changes show after one.
 */
public final class ScriptBiome {
	static final Marks<ScriptBiome> ALL = new Marks<>("biome");
	/** Since 26.3 the mobs are in here. Before, they had their own place. */
	private static final String NEW_MOBS = "minecraft:gameplay/natural_mob_spawns";
	/** At this temperature, Minecraft lets it snow everywhere. */
	private static final double COLD = 0;
	/** Below this one it snows instead of raining. */
	private static final double WARM = 0.15;
	private static final double USUAL = 0.8;

	private enum Weather { RAIN, SNOW, DRY }

	private final ScriptRuntime script;
	final String name;
	private final NamespacedKey key;
	/** The file of Minecraft for the biome that it's like. Null for the plains. */
	private String like;
	/** What's different, with the names that Minecraft has for it. */
	private final JsonObject attributes = new JsonObject();
	private final JsonObject effects = new JsonObject();
	private final JsonArray particles = new JsonArray();
	private Weather weather;
	/** Null for the ones that the other biome has. */
	private Map<SpawnCategory, List<String>> mobs;

	ScriptBiome(ScriptRuntime script, String name) {
		if (!name.matches("[\\w-]+")) {
			throw new IllegalArgumentException("'" + name + "' can't be the name of a biome. Use letters, numbers, - and _, like \"moon\".");
		}
		this.script = script;
		this.name = name.toLowerCase(Locale.ROOT);
		key = new NamespacedKey(Marks.NAMESPACE, this.name);
	}

	/** Starts from another biome of Minecraft than the plains: {@code like(Biome.SWAMP)}. What you don't change is like there. */
	public ScriptBiome like(Biome biome) {
		NamespacedKey other = biome.getKey();
		like = other.getNamespace().equals(NamespacedKey.MINECRAFT) ? file(other.getKey()) : null;
		if (like == null) throw new IllegalArgumentException("A biome can only be like one of Minecraft itself, and " + other + " isn't one.");
		return this;
	}

	private String file(String biome) {
		return script.platform().gameFile("data/minecraft/worldgen/biome/" + biome + ".json");
	}

	/** The color of the sky. At night it's still dark. */
	public ScriptBiome sky(String color) {
		return look("sky_color", color(color));
	}

	/** The color of the fog far away, and of the sky just above the ground. */
	public ScriptBiome fog(String color) {
		return look("fog_color", color(color));
	}

	/** Thick fog, for example {@code fog("#8a9a8a", 40)}. Nobody can see farther than this many blocks. */
	public ScriptBiome fog(String color, double blocks) {
		if (!(blocks > 0)) throw new IllegalArgumentException("It has to be more than 0 blocks.");
		look("fog_start_distance", new JsonPrimitive(0));
		// Without these two, the sky would still be clear above it.
		for (String end : List.of("fog_end_distance", "sky_fog_end_distance", "cloud_fog_end_distance")) look(end, new JsonPrimitive(blocks));
		return fog(color);
	}

	/** The color of the water. From inside it's darker. */
	public ScriptBiome water(String color) {
		TextColor water = Colors.parse(color);
		effects.add("water_color", color(water));
		TextColor inside = TextColor.color(water.red() / 3, water.green() / 3, water.blue() / 3);
		return look("water_fog_color", color(inside));
	}

	/** The color of the grass. */
	public ScriptBiome grass(String color) {
		effects.add("grass_color", color(color));
		return this;
	}

	/** The color of leaves and vines. */
	public ScriptBiome leaves(String color) {
		effects.add("foliage_color", color(color));
		effects.add("dry_foliage_color", color(color));
		return this;
	}

	public ScriptBiome clouds(String color) {
		return look("cloud_color", new JsonPrimitive("#cc" + Colors.parse(color).asHexString().substring(1).toLowerCase(Locale.ROOT)));
	}

	public ScriptBiome noClouds() {
		return look("cloud_color", new JsonPrimitive("#00000000"));
	}

	/** Shows the stars all the time, not just at night. With {@code sky("#000000")} it looks like in space. */
	public ScriptBiome stars() {
		return look("star_brightness", new JsonPrimitive(1));
	}

	/** The color of the light that comes from the sky. */
	public ScriptBiome light(String color) {
		return look("sky_light_color", color(color));
	}

	/** How bright the light from the sky looks, in percent: {@code brightness(30)}. 100 is normal. */
	public ScriptBiome brightness(double percent) {
		return look("sky_light_factor", new JsonPrimitive(share(percent)));
	}

	/** Light that's everywhere, also at night and in caves: {@code glow("#404040")}. */
	public ScriptBiome glow(String color) {
		return look("ambient_light_color", color(color));
	}

	/**
	 * Lets something float in the air: {@code particles(Particle.ASH, 1)}.
	 *
	 * @param percent how much of it there is. In the forests of the nether it's between 1 and 3
	 */
	public ScriptBiome particles(Particle particle, double percent) {
		if (particle.getDataType() != Void.class) {
			throw new IllegalArgumentException("Particle." + particle + " needs more than its name. For colored dust, write particles(\"#ff5555\", 1).");
		}
		JsonObject type = new JsonObject();
		type.addProperty("type", particle.getKey().toString());
		return particles(type, percent);
	}

	/** Lets colored dust float in the air: {@code particles("#ff5555", 1)}. */
	public ScriptBiome particles(String color, double percent) {
		JsonObject type = new JsonObject();
		type.addProperty("type", "minecraft:dust");
		type.addProperty("color", Colors.parse(color).value());
		type.addProperty("scale", 1);
		return particles(type, percent);
	}

	private ScriptBiome particles(JsonObject type, double percent) {
		JsonObject particle = new JsonObject();
		particle.add("particle", type);
		particle.addProperty("probability", share(percent));
		particles.add(particle);
		return look("ambient_particles", particles);
	}

	/** A sound that goes on all the time: {@code sound(Sound.AMBIENT_WARPED_FOREST_LOOP)}. The ones for this end with LOOP. */
	public ScriptBiome sound(Sound sound) {
		// Without this one, there would be no scary sounds in caves any more.
		JsonObject mood = new JsonObject();
		mood.addProperty("sound", "minecraft:ambient.cave");
		mood.addProperty("tick_delay", 6000);
		mood.addProperty("block_search_extent", 8);
		mood.addProperty("offset", 2);
		JsonObject sounds = new JsonObject();
		sounds.addProperty("loop", key(sound));
		sounds.add("mood", mood);
		attributes.add("minecraft:audio/ambient_sounds", sounds);
		return this;
	}

	/** The music: {@code music(Sound.MUSIC_NETHER_WARPED_FOREST)}. There's a pause of about a minute between two songs. */
	public ScriptBiome music(Sound song) {
		JsonObject usual = new JsonObject();
		usual.addProperty("sound", key(song));
		usual.addProperty("min_delay", 600);
		usual.addProperty("max_delay", 1800);
		usual.addProperty("replace_current_music", true);
		JsonObject music = new JsonObject();
		music.add("default", usual);
		attributes.add("minecraft:audio/background_music", music);
		return this;
	}

	/** Lets it rain sometimes. */
	public ScriptBiome rain() {
		weather = Weather.RAIN;
		return this;
	}

	/** Lets it snow instead of raining. Water freezes there. */
	public ScriptBiome snow() {
		weather = Weather.SNOW;
		return this;
	}

	/** Never lets it rain or snow. */
	public ScriptBiome dry() {
		weather = Weather.DRY;
		return this;
	}

	/**
	 * Says which mobs appear there by themselves: {@code mobs(EntityType.SHEEP, EntityType.HUSK)}. They still need what they
	 * always need, for example grass or darkness.
	 */
	public ScriptBiome mobs(EntityType... types) {
		if (types.length == 0) throw new IllegalArgumentException("Which mobs? When there should be none, write noMobs().");
		Map<SpawnCategory, List<String>> chosen = new EnumMap<>(SpawnCategory.class);
		for (EntityType type : types) {
			SpawnCategory category = type.getSpawnCategory();
			if (category == SpawnCategory.MISC) {
				throw new IllegalArgumentException("EntityType." + type + " never appears by itself. Only animals and monsters do.");
			}
			chosen.computeIfAbsent(category, _ -> new ArrayList<>()).add(type.getKey().toString());
		}
		mobs = chosen;
		return this;
	}

	/** Lets no animals and monsters appear there by themselves. */
	public ScriptBiome noMobs() {
		mobs = Map.of();
		return this;
	}

	/** Whether the server knows it already. After you made it, it has to restart first. */
	public boolean isReady() {
		return script.platform().biome(key) != null;
	}

	/** For everything of Minecraft that wants a biome. While the server doesn't know it yet, this is an error that says so. */
	public Biome biome() {
		Biome biome = script.platform().biome(key);
		if (biome == null) throw script.biomeMissing(this);
		return biome;
	}

	/** Whether this place is in it: {@code if (moon.is(player.getLocation())) ...}. */
	public boolean is(Location place) {
		World world = place.getWorld();
		// When it isn't loaded, the world only says which biome it would have.
		world.getChunkAt(place.getBlockX() >> 4, place.getBlockZ() >> 4);
		return world.getBiome(place).getKey().equals(key);
	}

	boolean isFrom(ScriptRuntime script) {
		return this.script == script;
	}

	/**
	 * Writes it down for the next start of the server.
	 *
	 * @return whether it's different from the last time
	 */
	boolean save() throws IOException {
		return new BiomePack(script.platform()).write(name, json());
	}

	/** Whether the server could have read it when it started. */
	boolean wasThereAtStart() {
		return new BiomePack(script.platform()).wasThereAtStart(name);
	}

	private JsonObject json() {
		JsonObject biome = JsonParser.parseString(like == null ? file("plains") : like).getAsJsonObject();
		put(attributes, biome, "attributes");
		put(effects, biome, "effects");
		if (weather != null) setWeather(biome);
		if (mobs != null) setMobs(biome);
		return biome;
	}

	private static void put(JsonObject changes, JsonObject biome, String name) {
		JsonObject part = biome.getAsJsonObject(name);
		if (part == null) biome.add(name, part = new JsonObject());
		for (Map.Entry<String, JsonElement> change : changes.entrySet()) part.add(change.getKey(), change.getValue());
	}

	private void setWeather(JsonObject biome) {
		biome.addProperty("has_precipitation", weather != Weather.DRY);
		boolean isCold = biome.get("temperature").getAsDouble() < WARM;
		if (weather == Weather.SNOW) biome.addProperty("temperature", COLD);
		if (weather == Weather.RAIN && isCold) biome.addProperty("temperature", USUAL);
		// It makes some places warmer than others.
		if (weather != Weather.DRY) biome.remove("temperature_modifier");
	}

	private void setMobs(JsonObject biome) {
		boolean isOld = biome.has("spawners");
		JsonObject lists = new JsonObject();
		if (isOld) for (String category : biome.getAsJsonObject("spawners").keySet()) lists.add(category, new JsonArray());
		mobs.forEach((category, types) -> {
			JsonArray list = new JsonArray();
			for (String type : types) list.add(isOld ? oldMob(type) : mob(type));
			lists.add(nameOf(category), list);
		});
		if (isOld) {
			biome.add("spawners", lists);
			biome.add("spawn_costs", new JsonObject());
			return;
		}
		JsonObject spawns = new JsonObject();
		spawns.add("spawn_costs", new JsonObject());
		spawns.add("spawns_by_category", lists);
		JsonObject attribute = new JsonObject();
		attribute.add("argument", spawns);
		attribute.addProperty("modifier", "overlay");
		biome.getAsJsonObject("attributes").add(NEW_MOBS, attribute);
	}

	/** Up to 4 of them at once, and all kinds are equally common. */
	private static JsonObject mob(String type) {
		JsonObject count = new JsonObject();
		count.addProperty("type", "minecraft:uniform");
		count.addProperty("min_inclusive", 1);
		count.addProperty("max_inclusive", 4);
		JsonObject mob = new JsonObject();
		mob.addProperty("type", type);
		mob.add("count", count);
		mob.addProperty("weight", 10);
		return mob;
	}

	private static JsonObject oldMob(String type) {
		JsonObject mob = new JsonObject();
		mob.addProperty("type", type);
		mob.addProperty("minCount", 1);
		mob.addProperty("maxCount", 4);
		mob.addProperty("weight", 10);
		return mob;
	}

	private static String nameOf(SpawnCategory category) {
		return switch (category) {
			case MONSTER -> "monster";
			case ANIMAL -> "creature";
			case WATER_ANIMAL -> "water_creature";
			case WATER_AMBIENT -> "water_ambient";
			case WATER_UNDERGROUND_CREATURE -> "underground_water_creature";
			case AMBIENT -> "ambient";
			case AXOLOTL -> "axolotls";
			case MISC -> "misc";
		};
	}

	private ScriptBiome look(String name, JsonElement value) {
		attributes.add("minecraft:visual/" + name, value);
		return this;
	}

	private static JsonPrimitive color(String text) {
		return color(Colors.parse(text));
	}

	private static JsonPrimitive color(TextColor color) {
		return new JsonPrimitive(color.asHexString().toLowerCase(Locale.ROOT));
	}

	private static double share(double percent) {
		if (!(percent >= 0 && percent <= 100)) throw new IllegalArgumentException("It has to be between 0 and 100 percent.");
		return percent / 100;
	}

	private static String key(Keyed thing) {
		return thing.getKey().toString();
	}
}
