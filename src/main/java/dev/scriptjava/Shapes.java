package dev.scriptjava;

import java.util.Collection;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** Places in a row, for particles, blocks and mobs. */
final class Shapes {
	/** More only happen by accident, and then the server runs out of memory. */
	private static final int MOST = 100_000;
	/** With this turn from one to the next, they never end up above each other. */
	private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
	private static final Vector UP = new Vector(0, 1, 0);
	private static final Vector EAST = new Vector(1, 0, 0);

	private Shapes() {}

	static List<Location> line(Location from, Location to, double distance) {
		if (!from.getWorld().equals(to.getWorld())) {
			throw new IllegalArgumentException(
					"Those places are in different worlds: " + from.getWorld().getName() + " and " + to.getWorld().getName() + ".");
		}
		if (!(distance > 0)) throw new IllegalArgumentException("The distance has to be more than 0.");
		double length = from.distance(to);
		long parts = length == 0 ? 0 : Math.max(1, Math.round(length / distance));
		return places(parts + 1, i -> between(from, to, parts == 0 ? 0 : i / (double) parts));
	}

	private static Location between(Location from, Location to, double part) {
		return from.clone().add(to.clone().subtract(from).multiply(part));
	}

	static List<Location> circle(Location middle, double radius, int count) {
		return circle(middle, radius, count, EAST, new Vector(0, 0, 1));
	}

	static List<Location> circle(Location middle, double radius, int count, Vector facing) {
		if (facing.lengthSquared() == 0) throw new IllegalArgumentException("0,0,0 isn't a direction.");
		boolean flat = facing.getX() == 0 && facing.getZ() == 0;
		Vector side = facing.getCrossProduct(flat ? EAST : UP).normalize();
		return circle(middle, radius, count, side, side.getCrossProduct(facing).normalize());
	}

	/** Goes from the end of the first direction to that of the second one, and on. */
	private static List<Location> circle(Location middle, double radius, int count, Vector first, Vector second) {
		return places(count, i -> {
			double angle = 2 * Math.PI * i / count;
			return middle.clone().add(first.clone().multiply(Math.cos(angle) * radius)).add(second.clone().multiply(Math.sin(angle) * radius));
		});
	}

	/** Goes around and down a bit with every place. */
	static List<Location> sphere(Location middle, double radius, int count) {
		return places(count, i -> {
			double height = 1 - (2 * i + 1.0) / count;
			double around = Math.sqrt(1 - height * height);
			double angle = i * GOLDEN_ANGLE;
			return middle.clone().add(Math.cos(angle) * around * radius, height * radius, Math.sin(angle) * around * radius);
		});
	}

	private static List<Location> places(long count, IntFunction<Location> place) {
		if (count < 0) throw new IllegalArgumentException("There can't be " + count + " places.");
		if (count > MOST) {
			throw new IllegalArgumentException("That would be " + OwnBank.number(count) + " places. More than " + OwnBank.number(MOST) + " are too many.");
		}
		return IntStream.range(0, (int) count).mapToObj(place).toList();
	}

	static void particles(Particle particle, Collection<Location> places) {
		show(particle, data(particle), places);
	}

	static void particles(String color, Collection<Location> places) {
		show(Particle.DUST, new Particle.DustOptions(Color.fromRGB(Colors.parse(color).value()), 1), places);
	}

	/** One at every place, and they don't fly away. */
	private static <T> void show(Particle particle, T data, Collection<Location> places) {
		for (Location place : places) place.getWorld().spawnParticle(particle, place, 1, 0, 0, 0, 0, data);
	}

	/** What a particle needs to know. */
	private static Object data(Particle particle) {
		Class<?> type = particle.getDataType();
		if (type == Void.class) return null;
		if (type == Color.class) return Color.WHITE;
		if (type == Float.class) return 1f;
		if (type == Integer.class) return 0;
		if (type == Particle.Spell.class) return new Particle.Spell(Color.WHITE, 1);
		if (particle == Particle.DUST) {
			throw new IllegalArgumentException("For DUST write its color instead, like particles(\"#ff5555\", place).");
		}
		String thing = (type == ItemStack.class ? "an " : "a ") + type.getSimpleName();
		throw new IllegalArgumentException(
				particle + " also needs " + thing + ". For this one use world.spawnParticle(Particle." + particle + ", place, 1, data).");
	}
}
