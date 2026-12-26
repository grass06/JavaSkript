package dev.scriptjava.internal;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;

/** Minecraft's own lists of sounds, enchantments, biomes and the like. Everything in them has a key: "minecraft:sharpness". */
public final class Registries {
	private static final Map<Class<?>, RegistryKey<?>> KEYS = readKeys();

	private Registries() {}

	/** Paper has a constant for each list, and its type says what's in there. */
	private static Map<Class<?>, RegistryKey<?>> readKeys() {
		Map<Class<?>, RegistryKey<?>> keys = new HashMap<>();
		for (Field field : RegistryKey.class.getFields()) {
			if (field.getGenericType() instanceof ParameterizedType type && type.getActualTypeArguments()[0] instanceof Class<?> of) {
				try {
					keys.put(of, (RegistryKey<?>) field.get(null));
				} catch (IllegalAccessException e) {
					throw new IllegalStateException(e);
				}
			}
		}
		return keys;
	}

	static boolean has(Class<?> type) {
		return KEYS.containsKey(type);
	}

	/** The type of the list that it's in: Sound for a sound. */
	static Optional<Class<?>> typeOf(Object thing) {
		if (!(thing instanceof Keyed)) return Optional.empty();
		return KEYS.keySet().stream().filter(type -> type.isInstance(thing)).findFirst();
	}

	/** Its key, or null when it's in none of the lists. */
	public static String keyOf(Keyed thing) {
		for (Class<?> type : KEYS.keySet()) {
			if (!type.isInstance(thing)) continue;
			NamespacedKey key = registry(type).getKey(thing);
			if (key != null) return key.toString();
		}
		return null;
	}

	/** @throws IllegalArgumentException when there's nothing with this key */
	static Keyed find(Class<?> type, String key) {
		NamespacedKey parsed = NamespacedKey.fromString(key);
		Keyed found = parsed == null ? null : registry(type).get(parsed);
		if (found == null) throw new IllegalArgumentException(key);
		return found;
	}

	@SuppressWarnings("unchecked")
	private static Registry<Keyed> registry(Class<?> type) {
		return (Registry<Keyed>) RegistryAccess.registryAccess().getRegistry((RegistryKey<? extends Keyed>) KEYS.get(type));
	}
}
