package dev.scriptjava;

import dev.scriptjava.internal.Registries;
import dev.scriptjava.internal.ScriptSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Keyed;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

/** One kind of event, like BlockBreakEvent, and what code can do with it. */
final class EventKind {
	/** They happen all the time. For PlayerHandshakeEvent, the server works in another way when someone listens. */
	private static final Set<String> NOT_WORTH_IT = Set.of("ServerTickStartEvent", "ServerTickEndEvent", "ClientTickEndEvent", "PlayerHandshakeEvent");
	/** These don't tell anything about what happened, or do something. */
	private static final Set<String> NO_GETTERS = Set.of("getHandlers", "getEventName", "isAsynchronous", "callEvent", "iterator");
	private static final int MOST_LETTERS = 60;
	private static final int MOST_THINGS = 3;

	/** Null as long as nobody asked. */
	private static List<EventKind> all;

	final Class<? extends Event> type;
	/** Methods that say something about it, the player first. */
	private final List<Method> getters;
	private final List<Method> setters;

	private EventKind(Class<? extends Event> type) {
		this.type = type;
		List<Method> methods = Stream.of(type.getMethods())
				.filter(method -> !method.isBridge() && !Modifier.isStatic(method.getModifiers()) && !isOld(method)
						&& method.getDeclaringClass() != Object.class && !NO_GETTERS.contains(method.getName()))
				.sorted(Comparator.comparing(Method::getName)).toList();
		getters = methods.stream().filter(method -> method.getParameterCount() == 0 && method.getReturnType() != void.class)
				.sorted(Comparator.comparing(method -> !method.getName().equals("getPlayer"))).toList();
		Set<String> names = getters.stream().map(Method::getName).collect(Collectors.toSet());
		setters = methods.stream().filter(method -> method.getParameterCount() == 1 && method.getReturnType() == void.class
				&& (method.getName().startsWith("set") || names.contains(method.getName()))).toList();
	}

	static EventKind of(Class<? extends Event> type) {
		return new EventKind(type);
	}

	private static boolean isOld(AnnotatedElement thing) {
		return thing.isAnnotationPresent(Deprecated.class);
	}

	/** Every kind that the server has and that's good for something. The first time it takes a moment. */
	static synchronized List<EventKind> all() {
		if (all == null) all = find();
		return all;
	}

	private static List<EventKind> find() {
		List<EventKind> kinds = new ArrayList<>();
		try (JarFile api = new JarFile(Path.of(Event.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toFile())) {
			Predicate<String> isEvent = file -> file.contains("/event/") && file.endsWith("Event.class") && !file.contains("/connection/");
			for (String file : api.stream().map(entry -> entry.getName()).filter(isEvent).sorted().toList()) {
				Class<?> type = Class.forName(file.substring(0, file.length() - ".class".length()).replace('/', '.'), false, Event.class.getClassLoader());
				if (!Event.class.isAssignableFrom(type) || !Modifier.isPublic(type.getModifiers()) || isOld(type)
						|| NOT_WORTH_IT.contains(type.getSimpleName()) || listOwner(type) == null) continue;
				kinds.add(new EventKind(type.asSubclass(Event.class)));
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (URISyntaxException | ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
		return List.copyOf(kinds);
	}

	/** Who listens to this one hears about these, because they share a list. */
	static Set<Class<? extends Event>> withOwnList(List<EventKind> kinds) {
		return kinds.stream().<Class<? extends Event>>map(kind -> listOwner(kind.type)).collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/** Null when it's only there for others, like PlayerEvent. */
	private static Class<? extends Event> listOwner(Class<?> type) {
		try {
			Method list = type.getMethod("getHandlerList");
			return list.getReturnType() == HandlerList.class ? list.getDeclaringClass().asSubclass(Event.class) : null;
		} catch (NoSuchMethodException e) {
			return null;
		}
	}

	/** Whether it's something that this player did, or that happened to them. */
	boolean isAbout(Event event, Player player) {
		if (event instanceof EntityDeathEvent death && player.equals(death.getEntity().getKiller())) return true;
		return getters.stream().filter(getter -> couldBeSomeone(getter.getReturnType())).anyMatch(getter -> isAbout(valueOf(getter, event), player));
	}

	private static boolean couldBeSomeone(Class<?> type) {
		return CommandSender.class.isAssignableFrom(type) || type.isInterface() && type.isAssignableFrom(Player.class)
				|| type == DamageSource.class || InventoryView.class.isAssignableFrom(type);
	}

	private static boolean isAbout(Object value, Player player) {
		return switch (value) {
			case Projectile shot -> player.equals(shot.getShooter());
			case DamageSource source -> player.equals(source.getCausingEntity());
			case InventoryView view -> player.equals(view.getPlayer());
			case null -> false;
			default -> value.equals(player);
		};
	}

	/** What it says, and what can be changed, like "event.getPlayer() = Steve" and "event.setCancelled(boolean)". */
	List<String> describe(Event event) {
		List<String> lines = new ArrayList<>();
		for (Method getter : getters) {
			Object value = valueOf(getter, event);
			if (value != FAILED) lines.add("event." + getter.getName() + "() = " + text(value));
		}
		for (Method setter : setters) lines.add("event." + setter.getName() + "(" + setter.getParameterTypes()[0].getSimpleName() + ")");
		return lines;
	}

	private static final Object FAILED = new Object();

	private static Object valueOf(Method getter, Event event) {
		try {
			return getter.invoke(event);
		} catch (IllegalAccessException | InvocationTargetException e) {
			return FAILED;
		}
	}

	/** Short, for people. */
	static String text(Object value) {
		String text = switch (value) {
			case null -> "null";
			case String words -> '"' + words + '"';
			case Component words -> '"' + Script.plain(words) + '"';
			case Block block -> block.getType() + " at " + block.getX() + " " + block.getY() + " " + block.getZ();
			case BlockState block -> block.getType() + " at " + block.getX() + " " + block.getY() + " " + block.getZ();
			case BlockData block -> block.getAsString(true);
			case ItemStack item -> item.isEmpty() ? "no item" : item.getType() + (item.getAmount() == 1 ? "" : " " + item.getAmount());
			case Location place -> number(place.getX()) + " " + number(place.getY()) + " " + number(place.getZ())
					+ (place.getWorld() == null ? "" : " in " + place.getWorld().getName());
			case World world -> world.getName();
			case OfflinePlayer player -> Objects.requireNonNullElse(player.getName(), "someone");
			case Entity thing -> thing.getType().name();
			case Enum<?> constant -> constant.name();
			case Keyed thing when Registries.keyOf(thing) != null -> Registries.keyOf(thing);
			case Collection<?> things -> things.stream().limit(MOST_THINGS).map(EventKind::text).collect(Collectors.joining(", ", "[", ""))
					+ (things.size() > MOST_THINGS ? " and " + (things.size() - MOST_THINGS) + " more]" : "]");
			case Double number -> number(number);
			case Float number -> number(number);
			default -> String.valueOf(value);
		};
		text = text.replaceAll("\\s+", " ");
		return text.length() <= MOST_LETTERS ? text : text.substring(0, MOST_LETTERS) + "...";
	}

	private static String number(double number) {
		return Double.isFinite(number) ? BigDecimal.valueOf(number).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() : "" + number;
	}

	/** To put in load(). */
	String code() {
		boolean isImported = ScriptSource.WILDCARD_IMPORTS.contains(type.getPackageName());
		String who = getters.stream().filter(getter -> List.of("getPlayer", "getEntity").contains(getter.getName())).findFirst()
				.map(getter -> "\t" + getter.getReturnType().getSimpleName() + " " + (getter.getName().equals("getPlayer") ? "player" : "entity")
						+ " = event." + getter.getName() + "();\n").orElse("");
		return "on(" + (isImported ? type.getSimpleName() : type.getName()) + ".class, event -> {\n" + who + "\t\n});";
	}
}
