package dev.scriptjava;

import static dev.scriptjava.Script.circle;
import static dev.scriptjava.Script.line;
import static dev.scriptjava.Script.particles;
import static dev.scriptjava.Script.sphere;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

/** Places in a row, and what's shown there. */
class ShapesTest {
	private final FakeWorld world = new FakeWorld("world");
	private final Location middle = world.at(10, 64, -5);

	/** Like "13 64 -5", without what's left of numbers that a computer can't write exactly. */
	private static List<String> texts(List<Location> places) {
		return places.stream().map(place -> text(place.getX()) + " " + text(place.getY()) + " " + text(place.getZ())).toList();
	}

	private static String text(double number) {
		return String.valueOf(Math.round(number * 100) / 100.0).replaceFirst("\\.0$", "");
	}

	private static String errorOf(Runnable code) {
		return assertThrows(IllegalArgumentException.class, code::run).getMessage();
	}

	@Test
	void aLineHasBothEnds() {
		assertEquals(List.of("10 64 -5", "10.25 64 -5", "10.5 64 -5", "10.75 64 -5", "11 64 -5"), texts(line(middle, world.at(11, 64, -5), 0.25)));
		// When it doesn't fit exactly, they're a bit closer to each other or further away.
		assertEquals(List.of("10 64 -5", "10 65 -4", "10 66 -3", "10 67 -2"), texts(line(middle, world.at(10, 67, -2), 1.3)));
		assertEquals(List.of("10 64 -5", "10 64.1 -5"), texts(line(middle, world.at(10, 64.1, -5), 1)));
		assertEquals(List.of("10 64 -5"), texts(line(middle, middle, 1)));
	}

	@Test
	void aCircleIsFlatOrFacesSomewhere() {
		assertEquals(List.of("13 64 -5", "10 64 -2", "7 64 -5", "10 64 -8"), texts(circle(middle, 3, 4)));
		assertEquals(new HashSet<>(texts(circle(middle, 3, 4))), new HashSet<>(texts(circle(middle, 3, 4, new Vector(0, 1, 0)))));
		assertEquals(new HashSet<>(List.of("10 64 -2", "10 67 -5", "10 64 -8", "10 61 -5")), new HashSet<>(texts(circle(middle, 3, 4, new Vector(5, 0, 0)))));
		Vector facing = new Vector(1, 2, 3);
		List<Location> tilted = circle(middle, 3, 40, facing);
		assertEquals(40, new HashSet<>(texts(tilted)).size());
		for (Location place : tilted) {
			assertEquals(3, place.distance(middle), 0.0001);
			assertEquals(0, place.toVector().subtract(middle.toVector()).dot(facing), 0.0001);
		}
		assertEquals(List.of(), circle(middle, 3, 0));
	}

	/** Every part of the ball has about the same number of them. */
	@Test
	void aSphereIsAllAround() {
		List<Location> places = sphere(middle, 3, 200);
		assertEquals(200, places.size());
		for (Location place : places) {
			assertEquals(3, place.distance(middle), 0.0001);
			double nearest = places.stream().filter(other -> other != place).mapToDouble(place::distance).min().orElseThrow();
			assertTrue(nearest > 0.55 && nearest < 0.85, "The next one is " + nearest + " away");
		}
		assertTrue(places.getFirst().getY() > 66.9 && places.getLast().getY() < 61.1);
		assertEquals(List.of("13 64 -5"), texts(sphere(middle, 3, 1)));
	}

	@Test
	void whatCantBeAShape() {
		assertEquals("Those places are in different worlds: world and nether.", errorOf(() -> line(middle, new FakeWorld("nether").at(0, 0, 0), 1)));
		assertEquals("The distance has to be more than 0.", errorOf(() -> line(middle, world.at(0, 0, 0), 0)));
		assertEquals("That would be 1,000,001 places. More than 100,000 are too many.", errorOf(() -> line(middle, world.at(11, 64, -5), 0.000001)));
		assertEquals("That would be 100,001 places. More than 100,000 are too many.", errorOf(() -> circle(middle, 1, 100_001)));
		assertEquals("There can't be -1 places.", errorOf(() -> sphere(middle, 1, -1)));
		assertEquals("0,0,0 isn't a direction.", errorOf(() -> circle(middle, 1, 5, new Vector())));
	}

	@Test
	void particlesShowThere() {
		particles(Particle.FLAME, line(middle, world.at(11, 64, -5), 1));
		particles(Particle.HEART, middle);
		assertEquals(List.of("FLAME 1 10.0 64.0 -5.0 null", "FLAME 1 11.0 64.0 -5.0 null", "HEART 1 10.0 64.0 -5.0 null"), world.particles);
		world.particles.clear();
		particles("#ff5500", middle);
		particles("Red", List.of(middle));
		assertEquals(List.of("DUST 1 10.0 64.0 -5.0 " + Color.fromRGB(0xff5500), "DUST 1 10.0 64.0 -5.0 " + Color.fromRGB(0xff5555)), world.particles);
		assertEquals("'reed' isn't a color. Write it like \"#3b1c78\" or \"dark_purple\".", errorOf(() -> particles("reed", middle)));
	}

	/** Some have a color or a strength, and Bukkit wants to know it. */
	@Test
	void someParticlesHaveMore() {
		for (Particle particle : List.of(Particle.FLASH, Particle.DRAGON_BREATH, Particle.SHRIEK, Particle.EFFECT)) particles(particle, middle);
		assertEquals(List.of("FLASH 1 10.0 64.0 -5.0 " + Color.WHITE, "DRAGON_BREATH 1 10.0 64.0 -5.0 1.0", "SHRIEK 1 10.0 64.0 -5.0 0",
				"EFFECT 1 10.0 64.0 -5.0 " + Color.WHITE), world.particles);
		assertEquals("For DUST write its color instead, like particles(\"#ff5555\", place).", errorOf(() -> particles(Particle.DUST, middle)));
		assertEquals("ITEM also needs an ItemStack. For this one use world.spawnParticle(Particle.ITEM, place, 1, data).",
				errorOf(() -> particles(Particle.ITEM, middle)));
		assertEquals("BLOCK also needs a BlockData. For this one use world.spawnParticle(Particle.BLOCK, place, 1, data).",
				errorOf(() -> particles(Particle.BLOCK, List.of(middle))));
	}
}
