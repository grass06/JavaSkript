package dev.scriptjava.internal;

import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * Turns what was saved into the type that a script asks for. {@link PlainData} saves an id as text and a record as a map,
 * and this is the way back.
 */
public final class TypedValue {
	/** What has the value, for errors. */
	private final String holder;
	/** Whether everything in it is text, also numbers and true or false. */
	private final boolean onlyText;
	/** What can be missing in records that someone wrote by hand. */
	private final Set<Part> optional = new HashSet<>();

	private record Part(Class<?> of, String name) {}

	private TypedValue(String holder, boolean onlyText) {
		this.holder = holder;
		this.onlyText = onlyText;
	}

	public static TypedValue ofVariable(String name) {
		return new TypedValue("Variable '" + name + "'", false);
	}

	/** For what {@link SettingsText} gives. */
	public static TypedValue ofSetting(String name, String file) {
		return new TypedValue("'" + name + "' in " + file, true);
	}

	/** For JSON that was read already. */
	public static TypedValue ofAnswer(String website) {
		return new TypedValue("The answer of " + website, false);
	}

	/**
	 * The value as this type. Null when it isn't there now, like a player who's offline.
	 *
	 * @throws IllegalStateException when it's something else
	 */
	public Object to(Type type, Object value) {
		if (value == null) return type instanceof Class<?> one && one.isPrimitive() ? zero(one) : null;
		Class<?> wanted = classOf(type);
		if (type instanceof Class<?> && wanted.isInstance(value)) return value;
		Object converted = switch (value) {
			case Number number when Number.class.isAssignableFrom(wanted) -> toNumber(number, wanted);
			case String one when onlyText && isList(wanted) -> to(type, List.of(one));
			case String text when !wanted.isInstance(text) -> fromText(text, wanted);
			// Of the same enum or record before the script was reloaded.
			case Enum<?> constant when wanted.isEnum() -> fromText(constant.name(), wanted);
			case Record old when wanted.isRecord() -> toRecord(PlainData.parts(old), wanted, Map.of());
			case Map<?, ?> parts when wanted.isRecord() -> toRecord(parts, wanted, Map.of());
			case Map<?, ?> items when type instanceof ParameterizedType of -> convertMap(partOf(of, 0), partOf(of, 1), items);
			case Collection<?> items when wanted.isArray() -> toArray(wanted.getComponentType(), items);
			case Collection<?> items when type instanceof ParameterizedType of -> convertAll(wanted, partOf(of, 0), items);
			case Collection<?> items when isList(wanted) -> convertAll(wanted, Object.class, items);
			case Location place when wanted == Block.class -> place.getBlock();
			default -> value;
		};
		if (converted != null && !wanted.isInstance(converted)) throw wrongType(value, wanted);
		return converted;
	}

	/**
	 * The value as the same type as another one. Parts of a record that aren't there come from that one. In other records in
	 * it only those can be missing that are null in one of the same type in the example.
	 */
	public Object toTypeOf(Object example, Object value) {
		findOptional(example);
		return switch (example) {
			case Set<?> set -> convertAll(Set.class, typeOf(set), listed(value));
			case Collection<?> list -> convertAll(List.class, typeOf(list), listed(value));
			case Map<?, ?> map -> {
				if (!(value instanceof Map<?, ?> items)) throw wrongType(value, Map.class);
				yield convertMap(typeOf(map.keySet()), typeOf(map.values()), items);
			}
			case Record record when value instanceof Map<?, ?> parts -> toRecord(parts, record.getClass(), PlainData.parts(record));
			default -> to(typeOf(example), value);
		};
	}

	private void findOptional(Object example) {
		switch (example) {
			case Collection<?> items -> items.forEach(this::findOptional);
			case Map<?, ?> items -> items.values().forEach(this::findOptional);
			case Record record -> {
				Map<String, Object> parts = PlainData.parts(record);
				parts.values().forEach(this::findOptional);
				for (RecordComponent part : record.getClass().getRecordComponents()) {
					if (!parts.containsKey(part.getName())) optional.add(new Part(record.getClass(), part.getName()));
				}
			}
			case null, default -> {}
		}
	}

	/** A single thing also counts as a list. */
	private Collection<?> listed(Object value) {
		if (value instanceof Collection<?> items) return items;
		if (value instanceof Map<?, ?>) throw wrongType(value, List.class);
		return List.of(value);
	}

	/** What all of these are. When they're different, or when there are none, they stay what they are. */
	private static Class<?> typeOf(Collection<?> things) {
		List<Class<?>> types = new ArrayList<>();
		for (Object thing : things) {
			if (thing != null && !types.contains(typeOf(thing))) types.add(typeOf(thing));
		}
		return types.size() == 1 ? types.getFirst() : Object.class;
	}

	/** The type that scripts know it by. The server has classes of its own for items and worlds. */
	private static Class<?> typeOf(Object thing) {
		if (thing instanceof Enum<?> constant) return constant.getDeclaringClass();
		return Stream.of(OfflinePlayer.class, Entity.class, World.class, Block.class, Component.class)
				.<Class<?>>map(type -> type).filter(type -> type.isInstance(thing)).findFirst().or(() -> Registries.typeOf(thing))
				.orElseGet(() -> {
					Class<?> type = thing.getClass();
					while (thing instanceof ConfigurationSerializable && !type.getName().startsWith("org.bukkit.")) type = type.getSuperclass();
					return type;
				});
	}

	/** A new list, where everything has this type. It leaves out what isn't there now. */
	@SuppressWarnings("unchecked")
	public <T> List<T> toList(Class<T> type, Object value) {
		if (value == null) return new ArrayList<>();
		if (!(value instanceof Collection<?> items)) throw wrongType(value, List.class);
		return (List<T>) convertAll(List.class, type, items);
	}

	/** A new map, where every key and value has these types. It leaves out what isn't there now. */
	@SuppressWarnings("unchecked")
	public <K, V> Map<K, V> toMap(Class<K> keys, Class<V> values, Object value) {
		if (value == null) return new LinkedHashMap<>();
		if (!(value instanceof Map<?, ?> items)) throw wrongType(value, Map.class);
		return (Map<K, V>) convertMap(keys, values, items);
	}

	public IllegalStateException wrongType(Object value, Class<?> wanted) {
		if (onlyText && value instanceof String text) return notA(describe(wanted), text);
		return new IllegalStateException(holder + verb() + describe(value.getClass()) + ", not " + describe(wanted) + ".");
	}

	private IllegalStateException notA(String wanted, String text) {
		return new IllegalStateException(holder + verb() + "\"" + text + "\", and that isn't " + wanted + ".");
	}

	private String verb() {
		return onlyText ? " is " : " holds ";
	}

	private static String describe(Class<?> type) {
		if (Number.class.isAssignableFrom(type)) return "a number";
		if (Collection.class.isAssignableFrom(type)) return "a list";
		if (Map.class.isAssignableFrom(type)) return "a map";
		if (type == String.class) return "text";
		if (type == Boolean.class) return "true/false";
		String name = type.getSimpleName();
		return ("AEIO".indexOf(name.charAt(0)) < 0 ? "a " : "an ") + name;
	}

	/** What a number, letter or true/false is when nobody set it. */
	private static Object zero(Class<?> primitive) {
		return Array.get(Array.newInstance(primitive, 1), 0);
	}

	private static Class<?> classOf(Type type) {
		return switch (type) {
			// An Integer for an int.
			case Class<?> one -> MethodType.methodType(one).wrap().returnType();
			case ParameterizedType of -> classOf(of.getRawType());
			case WildcardType any -> classOf(any.getUpperBounds()[0]);
			default -> Object.class;
		};
	}

	private static boolean isList(Class<?> type) {
		return Iterable.class.isAssignableFrom(type) && !Component.class.isAssignableFrom(type);
	}

	/** The String or the Integer of a {@code Map<String, Integer>}. */
	private static Type partOf(ParameterizedType type, int index) {
		Type[] parts = type.getActualTypeArguments();
		return index < parts.length ? parts[index] : Object.class;
	}

	private Object toNumber(Number number, Class<?> wanted) {
		if (wanted == Integer.class) {
			if (isWhole(number) && number.longValue() != number.intValue()) {
				throw new IllegalStateException(holder + " is too big for an int: " + number + ". Use getLong, or long instead of int.");
			}
			return number.intValue();
		}
		if (wanted == Long.class) return number.longValue();
		if (wanted == Double.class) return number.doubleValue();
		if (wanted == Float.class) return number.floatValue();
		if (wanted == Short.class) return number.shortValue();
		if (wanted == Byte.class) return number.byteValue();
		return number;
	}

	public static boolean isWhole(Number number) {
		return number instanceof Integer || number instanceof Long || number instanceof Short || number instanceof Byte;
	}

	/** Gives the text itself when this type is never saved as text. */
	private Object fromText(String text, Class<?> wanted) {
		try {
			if (onlyText && wanted == Boolean.class) return toBoolean(text);
			if (onlyText && Number.class.isAssignableFrom(wanted)) return toNumber(text, wanted);
			if (wanted.isEnum()) return toConstant(text, wanted);
			if (wanted == UUID.class) return UUID.fromString(text);
			if (wanted == Character.class && text.length() == 1) return text.charAt(0);
			if (wanted == Component.class) return MiniMessage.miniMessage().deserialize(text);
			if (wanted == World.class) return Bukkit.getWorld(text);
			if (wanted == OfflinePlayer.class) return Bukkit.getOfflinePlayer(UUID.fromString(text));
			if (wanted == Player.class) return Bukkit.getPlayer(UUID.fromString(text));
			if (Entity.class.isAssignableFrom(wanted)) return Bukkit.getEntity(UUID.fromString(text));
			if (wanted.getPackageName().equals("java.time")) return wanted.getMethod("parse", CharSequence.class).invoke(null, text);
			if (Registries.has(wanted)) return Registries.find(wanted, text);
			return text;
		} catch (IllegalArgumentException | ReflectiveOperationException e) {
			throw notA(describe(wanted), text);
		}
	}

	private static boolean toBoolean(String text) {
		return switch (text.toLowerCase(Locale.ROOT)) {
			case "true", "yes", "on" -> true;
			case "false", "no", "off" -> false;
			default -> throw new IllegalArgumentException(text);
		};
	}

	private Object toNumber(String text, Class<?> wanted) {
		String digits = text.replace("_", "");
		if (wanted != Integer.class && wanted != Long.class) return toNumber(Double.valueOf(digits), wanted);
		try {
			return wanted == Integer.class ? (Object) Integer.valueOf(digits) : Long.valueOf(digits);
		} catch (NumberFormatException e) {
			double number = Double.parseDouble(digits);
			throw notA(number == Math.rint(number) ? "a number that fits" : "a whole number", text);
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private Object toConstant(String text, Class<?> type) {
		return Enum.valueOf((Class<? extends Enum>) type, onlyText ? text.toUpperCase(Locale.ROOT).replaceAll("[ -]", "_") : text);
	}

	/** @param missing the parts to use when they aren't there. When they aren't in here either, they're null, 0 or false */
	private Object toRecord(Map<?, ?> parts, Class<?> wanted, Map<String, Object> missing) {
		RecordComponent[] components = wanted.getRecordComponents();
		Object[] values = new Object[components.length];
		for (int i = 0; i < values.length; i++) {
			String name = components[i].getName();
			Object part = parts.get(name);
			if (part == null && missing.containsKey(name)) {
				values[i] = missing.get(name);
			} else if (part == null && onlyText && !optional.contains(new Part(wanted, name))) {
				throw new IllegalStateException(holder + " has " + describe(wanted) + " without \"" + name + "\".");
			} else {
				values[i] = to(components[i].getGenericType(), part);
			}
		}
		try {
			Constructor<?> constructor = wanted.getDeclaredConstructor(
					Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new));
			constructor.setAccessible(true);
			return constructor.newInstance(values);
		} catch (InvocationTargetException e) {
			throw e.getCause() instanceof RuntimeException reason ? reason : new IllegalStateException(e.getCause());
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't make " + describe(wanted), e);
		}
	}

	private Map<Object, Object> convertMap(Type keys, Type values, Map<?, ?> items) {
		Map<Object, Object> map = new LinkedHashMap<>();
		items.forEach((key, item) -> {
			Object newKey = to(keys, key);
			Object newItem = to(values, item);
			if (newKey != null && (newItem != null || item == null)) map.put(newKey, newItem);
		});
		return map;
	}

	private Collection<Object> convertAll(Class<?> wanted, Type type, Collection<?> items) {
		Collection<Object> all = wanted.isAssignableFrom(ArrayList.class) ? new ArrayList<>() : new LinkedHashSet<>();
		for (Object item : items) {
			Object converted = to(type, item);
			if (converted != null || item == null) all.add(converted);
		}
		return all;
	}

	/** Here everything keeps its place, because the slots of an inventory are an array too. */
	private Object toArray(Class<?> type, Collection<?> items) {
		Object array = Array.newInstance(type, items.size());
		int i = 0;
		for (Object item : items) Array.set(array, i++, to(type, item));
		return array;
	}
}
