package dev.scriptjava;

import dev.scriptjava.ArgumentType.Value;
import dev.scriptjava.CommandPattern.Part;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * What someone typed after a command, by the names of the arguments: with {@code command("pay", "<player>
 * <price:number>", ...)} there's {@code args.player("player")} and {@code args.number("price")}.
 *
 * <p>Arguments in [ ] can be left out. Then it's an error to get them without a second value that says what to use instead.
 */
public final class Args {
	private final String command;
	private final List<Part> arguments;
	/** The last arguments don't have one when they were left out. */
	private final List<Value> values;

	/** @param command like "/pay" */
	Args(String command, List<Part> arguments, List<Value> values) {
		this.command = command;
		this.arguments = arguments;
		this.values = values;
	}

	/** Whether this one was typed. Only what's in [ ] can be left out. */
	public boolean has(String name) {
		return indexOf(name) < values.size();
	}

	/** The player of {@code <player>}. */
	public Player player(String name) {
		return get(name, "player", Player.class);
	}

	/** @param fallback what to use when it was left out */
	public Player player(String name, Player fallback) {
		return has(name) ? player(name) : fallback;
	}

	/** The player of {@code <offlineplayer>}: someone who was here before, and may be gone now. */
	public OfflinePlayer offlinePlayer(String name) {
		return get(name, "offlinePlayer", OfflinePlayer.class);
	}

	/** @param fallback what to use when it was left out */
	public OfflinePlayer offlinePlayer(String name, OfflinePlayer fallback) {
		return has(name) ? offlinePlayer(name) : fallback;
	}

	/** The players of {@code <players>}. There's always at least one. */
	public List<Player> players(String name) {
		return list(name, "players", Player.class);
	}

	/** The player, animal, item or other thing of {@code <entity>}. */
	public Entity entity(String name) {
		return get(name, "entity", Entity.class);
	}

	/** @param fallback what to use when it was left out */
	public Entity entity(String name, Entity fallback) {
		return has(name) ? entity(name) : fallback;
	}

	/** Everything that {@code <entities>} or {@code <targets>} found. There's always at least one. */
	public List<Entity> entities(String name) {
		return list(name, "entities", Entity.class);
	}

	/** The number of {@code <amount>}, {@code <number>} or a range like {@code <level:1..64>}. */
	public int number(String name) {
		return get(name, "number", Integer.class);
	}

	/** @param fallback what to use when it was left out */
	public int number(String name, int fallback) {
		return has(name) ? number(name) : fallback;
	}

	/** The number of {@code <decimal>} or a range like {@code <speed:0.5..2.0>}. */
	public double decimal(String name) {
		return get(name, "decimal", Number.class).doubleValue();
	}

	/** @param fallback what to use when it was left out */
	public double decimal(String name, double fallback) {
		return has(name) ? decimal(name) : fallback;
	}

	/** The kind of item of {@code <item>}. */
	public Material item(String name) {
		return get(name, "item", Material.class);
	}

	/** @param fallback what to use when it was left out */
	public Material item(String name, Material fallback) {
		return has(name) ? item(name) : fallback;
	}

	/** The world of {@code <world>}. */
	public World world(String name) {
		return get(name, "world", World.class);
	}

	/** @param fallback what to use when it was left out */
	public World world(String name, World fallback) {
		return has(name) ? world(name) : fallback;
	}

	/** The place of {@code <location>}, in the world of who typed it. */
	public Location location(String name) {
		return get(name, "location", Location.class).clone();
	}

	/** @param fallback what to use when it was left out */
	public Location location(String name, Location fallback) {
		return has(name) ? location(name) : fallback;
	}

	/** The direction of {@code <vector>}. */
	public Vector vector(String name) {
		return get(name, "vector", Vector.class).clone();
	}

	/** @param fallback what to use when it was left out */
	public Vector vector(String name, Vector fallback) {
		return has(name) ? vector(name) : fallback;
	}

	/** The time of {@code <time>}, in ticks. */
	public long time(String name) {
		return get(name, "time", Long.class);
	}

	/** @param fallback what to use when it was left out, like {@code minutes(5)} */
	public long time(String name, long fallback) {
		return has(name) ? time(name) : fallback;
	}

	/** The word of {@code <name>}, the choice of {@code <on|off>} or the text of {@code <message...>}. */
	public String text(String name) {
		return value(name, "text").text();
	}

	/** @param fallback what to use when it was left out */
	public String text(String name, String fallback) {
		return has(name) ? text(name) : fallback;
	}

	private <T> T get(String name, String getter, Class<T> type) {
		Object value = value(name, getter).value();
		if (!type.isInstance(value) || mayBeGone(name) && type != OfflinePlayer.class) throw wrongGetter(name, getter);
		return type.cast(value);
	}

	/** One of them is a list too, so {@code entities} also works for {@code <player>}. */
	private <T> List<T> list(String name, String getter, Class<T> type) {
		Object value = value(name, getter).value();
		List<?> list = value instanceof List<?> several ? several : List.of(value);
		if (!list.stream().allMatch(type::isInstance) || mayBeGone(name)) throw wrongGetter(name, getter);
		return list.stream().map(type::cast).toList();
	}

	/** For these, a mistake shows right away, and not only when it's someone who's offline. */
	private boolean mayBeGone(String name) {
		return arguments.get(indexOf(name)).type() instanceof ArgumentType.KnownPlayer;
	}

	private IllegalArgumentException wrongGetter(String name, String getter) {
		Part argument = arguments.get(indexOf(name));
		return new IllegalArgumentException(argument.shown() + " isn't for args." + getter + ". Use args."
				+ argument.type().getter() + "(\"" + name + "\").");
	}

	private Value value(String name, String getter) {
		int index = indexOf(name);
		if (index < values.size()) return values.get(index);
		throw new IllegalStateException(arguments.get(index).shown() + " was left out. Check it with args.has(\"" + name
				+ "\"), or say what to use then, like args." + getter + "(\"" + name + "\", ...).");
	}

	private int indexOf(String name) {
		for (int i = 0; i < arguments.size(); i++) if (arguments.get(i).name().equals(name)) return i;
		List<String> names = arguments.stream().map(argument -> '"' + argument.name() + '"').toList();
		throw new IllegalArgumentException(command + " has no argument called \"" + name + "\""
				+ (names.isEmpty() ? "." : ", only " + Plural.list(names, "and") + "."));
	}

	/** Like "/pay player=Steve price=5", for {@code log(args)}. */
	@Override
	public String toString() {
		StringBuilder text = new StringBuilder(command);
		for (int i = 0; i < values.size(); i++) text.append(' ').append(arguments.get(i).name()).append('=').append(values.get(i).text());
		return text.toString();
	}
}
