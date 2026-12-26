package dev.scriptjava;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.HashMap;
import java.util.Map;
import net.kyori.adventure.key.Key;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.block.Biome;

/** Where constants like {@code Biome.PLAINS} come from in tests without a server. Paper finds it by itself. */
public final class FakeRegistries implements RegistryAccess {
	private static final Map<Key, Object> BIOMES = new HashMap<>();
	private static final Map<Key, Object> SOUNDS = new HashMap<>();

	@Override
	public <T extends Keyed> Registry<T> getRegistry(Class<T> type) {
		return registry(type);
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends Keyed> Registry<T> getRegistry(RegistryKey<T> key) {
		return registry((Class<T>) (key == RegistryKey.BIOME ? Biome.class : key == RegistryKey.SOUND_EVENT ? Sound.class : Keyed.class));
	}

	@SuppressWarnings("unchecked")
	private static <T extends Keyed> Registry<T> registry(Class<T> type) {
		return FakeWorld.proxy(Registry.class, (_, method, args) -> {
			boolean isGet = method.getName().equals("get") || method.getName().equals("getOrThrow");
			if (isGet && type == Biome.class) return thing(BIOMES, type, (Key) args[0]);
			if (isGet && type == Sound.class) return thing(SOUNDS, type, (Key) args[0]);
			throw new UnsupportedOperationException("There's no server in tests: " + type.getSimpleName() + " " + method);
		});
	}

	static Biome biome(String key) {
		return (Biome) thing(BIOMES, Biome.class, Key.key(key));
	}

	private static synchronized Object thing(Map<Key, Object> all, Class<?> type, Key key) {
		Object thing = all.get(key);
		if (thing != null) return thing;
		NamespacedKey name = new NamespacedKey(key.namespace(), key.value());
		thing = FakeWorld.proxy(type, (proxy, method, args) -> switch (method.getName()) {
			case "getKey", "key" -> name;
			case "equals" -> args[0] == proxy;
			case "hashCode" -> name.hashCode();
			case "toString" -> name.toString();
			default -> throw new UnsupportedOperationException(method.toString());
		});
		all.put(key, thing);
		return thing;
	}
}
