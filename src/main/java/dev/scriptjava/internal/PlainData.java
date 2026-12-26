package dev.scriptjava.internal;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.time.temporal.TemporalAccessor;
import java.time.temporal.TemporalAmount;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.SequencedSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Keyed;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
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
 * own types become a map with the type's name under "==", like in Bukkit's config files. What becomes text or a map
 * without a type, like ids and records, needs {@link TypedValue} to get back.
 */
public final class PlainData {
	private static final String TYPE = ConfigurationSerialization.SERIALIZED_TYPE_KEY;
	/** For sets and maps without an order. The ones of Set.of and Map.of would have another one after each restart. */
	private static final Comparator<Object> SORTED = Comparator
			.<Object>comparingDouble(value -> value instanceof Number number ? number.doubleValue() : Double.POSITIVE_INFINITY)
			.thenComparing(String::valueOf);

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
			case Enum<?> constant -> constant.name();
			case UUID id -> id.toString();
			case World world -> world.getName();
			case OfflinePlayer player -> player.getUniqueId().toString();
			case Entity entity -> entity.getUniqueId().toString();
			case Block block -> of(block.getLocation(), name);
			case Component text -> MiniMessage.miniMessage().serialize(text);
			case TemporalAccessor time when isBasic(time) -> time.toString();
			case TemporalAmount time when isBasic(time) -> time.toString();
			case Record record -> of(parts(record), name);
			case Collection<?> items -> {
				List<Object> list = new ArrayList<>();
				for (Object item : items) list.add(of(item, name));
				if (items instanceof Set && !(items instanceof SequencedSet || items instanceof EnumSet)) list.sort(SORTED);
				yield list;
			}
			case Map<?, ?> items -> {
				Map<Object, Object> map = new LinkedHashMap<>();
				items.forEach((key, item) -> map.put(of(key, name), of(item, name)));
				yield items instanceof SequencedMap || items instanceof EnumMap ? map : sorted(map);
			}
			case ConfigurationSerializable object when canBeReadBack(object) -> {
				Map<Object, Object> map = new LinkedHashMap<>();
				map.put(TYPE, ConfigurationSerialization.getAlias(object.getClass()));
				object.serialize().forEach((key, item) -> map.put(key, of(item, name)));
				yield map;
			}
			case Keyed thing when Registries.keyOf(thing) != null -> Registries.keyOf(thing);
			case Object array when array.getClass().isArray() ->
					IntStream.range(0, Array.getLength(array)).mapToObj(i -> of(Array.get(array, i), name)).toList();
			default -> throw new IllegalArgumentException("Can't save a " + value.getClass().getSimpleName()
					+ " in variable '" + name + "'. Save numbers, text, true/false, lists, maps, records, enums, ids, players,"
					+ " times or Bukkit types like Location and ItemStack, or start the name with - to keep it in memory only.");
		};
	}

	private static Map<Object, Object> sorted(Map<Object, Object> map) {
		Map<Object, Object> sorted = new LinkedHashMap<>();
		map.keySet().stream().sorted(SORTED).forEach(key -> sorted.put(key, map.get(key)));
		return sorted;
	}

	/** The ones in java.time can all read back what they write. */
	private static boolean isBasic(Object time) {
		return time.getClass().getPackageName().equals("java.time");
	}

	/** The values in a record by their names, without the ones that are null. */
	static Map<String, Object> parts(Record record) {
		Map<String, Object> parts = new LinkedHashMap<>();
		for (RecordComponent component : record.getClass().getRecordComponents()) {
			try {
				Field part = record.getClass().getDeclaredField(component.getName());
				part.setAccessible(true);
				Object value = part.get(record);
				if (value != null) parts.put(component.getName(), value);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}
		return parts;
	}

	/** Loading a file gives the smallest type that fits, so this does too. */
	private static Object whole(long number) {
		if (number == (int) number) return (int) number;
		return number;
	}

	/** Types from plugins and scripts may be gone after a restart. */
	private static boolean canBeReadBack(ConfigurationSerializable object) {
		return object.getClass().getClassLoader() == ConfigurationSerializable.class.getClassLoader();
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

	static Yaml yaml() {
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
