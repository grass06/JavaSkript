package dev.scriptjava.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.bukkit.configuration.serialization.ConfigurationSerialization;
import org.bukkit.entity.Entity;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.representer.Representer;

/**
 * Turns values into plain data that fits in a YAML file (numbers, text, true/false, lists and maps), and back. Bukkit's
 * own types become a map with the type's name under "==", like in Bukkit's config files.
 */
public final class PlainData {
	private static final String TYPE = ConfigurationSerialization.SERIALIZED_TYPE_KEY;

	private PlainData() {}

	/**
	 * Always makes copies of lists and maps.
	 *
	 * @param name the variable the value is for, to name in the error
	 * @throws IllegalArgumentException when the value, or something in it, can't be saved
	 */
	public static Object of(Object value, String name) {
		return switch (value) {
			case null -> null;
			case String text -> text;
			case Character letter -> letter.toString();
			case Boolean flag -> flag;
			case Double number -> number;
			case Float number -> Double.valueOf(number.toString());
			case Byte _, Short _, Integer _, Long _ -> whole(((Number) value).longValue());
			case Collection<?> items -> {
				List<Object> list = new ArrayList<>();
				for (Object item : items) list.add(of(item, name));
				yield list;
			}
			case Map<?, ?> items -> {
				Map<Object, Object> map = new LinkedHashMap<>();
				items.forEach((key, item) -> map.put(of(key, name), of(item, name)));
				yield map;
			}
			case ConfigurationSerializable object when canBeReadBack(object) -> {
				Map<Object, Object> map = new LinkedHashMap<>();
				map.put(TYPE, ConfigurationSerialization.getAlias(object.getClass()));
				object.serialize().forEach((key, item) -> map.put(key, of(item, name)));
				yield map;
			}
			default -> throw new IllegalArgumentException("Can't save a " + value.getClass().getSimpleName()
					+ " in variable '" + name + "'. Save numbers, text, true/false, lists, maps or Bukkit types like"
					+ " Location and ItemStack, or start the name with - to keep it in memory only.");
		};
	}

	/** Loading a file gives the smallest type that fits, so this does too. */
	private static Object whole(long number) {
		if (number == (int) number) return (int) number;
		return number;
	}

	/** Players have a serialize method too, but no way back. Types from plugins and scripts may be gone after a restart. */
	private static boolean canBeReadBack(ConfigurationSerializable object) {
		return !(object instanceof Entity)
				&& object.getClass().getClassLoader() == ConfigurationSerializable.class.getClassLoader();
	}

	/** The value that plain data stands for. Null when Bukkit can't make it now, like a location in an unloaded world. */
	public static Object toValue(Object plain) {
		if (plain instanceof List<?> items) {
			List<Object> list = new ArrayList<>();
			for (Object item : items) list.add(toValue(item));
			return list;
		}
		if (plain instanceof Map<?, ?> items) {
			Map<Object, Object> map = new LinkedHashMap<>();
			items.forEach((key, item) -> map.put(key, toValue(item)));
			return map.containsKey(TYPE) ? toBukkitType(map) : map;
		}
		return plain;
	}

	private static Object toBukkitType(Map<?, ?> data) {
		Map<String, Object> named = new LinkedHashMap<>();
		data.forEach((key, item) -> named.put(String.valueOf(key), item));
		return ConfigurationSerialization.deserializeObject(named);
	}

	public static String toYaml(Map<String, Object> data) {
		return yaml().dump(data);
	}

	/** @throws YAMLException when the text isn't a list of names and values */
	public static Map<?, ?> fromYaml(String text) {
		Object data = yaml().load(text);
		if (data == null) return Map.of();
		if (data instanceof Map<?, ?> map) return map;
		throw new YAMLException("it has no names and values");
	}

	private static Yaml yaml() {
		LoaderOptions loading = new LoaderOptions();
		loading.setCodePointLimit(Integer.MAX_VALUE);
		loading.setNestingDepthLimit(1000);
		DumperOptions dumping = new DumperOptions();
		dumping.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
		dumping.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
		dumping.setSplitLines(false);
		return new Yaml(new SafeConstructor(loading), new Representer(dumping), dumping, loading);
	}
}
