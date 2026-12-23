package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

class CommandNamesTest {
	private final Map<String, Command> known = new HashMap<>();
	private final CommandNames names = new CommandNames(known);

	private static final class TestCommand extends Command {
		TestCommand(String name, String... aliases) {
			super(name, "", "", List.of(aliases));
		}

		@Override
		public boolean execute(CommandSender sender, String label, String[] args) {
			return true;
		}
	}

	@Test
	void aCommandGetsItsNamesAndLosesThemAgain() {
		Command spawn = new TestCommand("spawn", "hub");
		names.take(spawn);
		assertEquals(Map.of("spawn", spawn, "hub", spawn, "script.java:spawn", spawn, "script.java:hub", spawn), known);
		names.giveBack(spawn);
		assertEquals(Map.of(), known);
	}

	@Test
	void takenNamesGoBackToTheirOwner() {
		Command plugins = new TestCommand("spawn");
		known.put("spawn", plugins);
		Command scripts = new TestCommand("spawn");
		names.take(scripts);
		assertSame(scripts, known.get("spawn"));
		names.giveBack(scripts);
		assertEquals(Map.of("spawn", plugins), known);
	}

	@Test
	void aNameSomeoneElseTookSinceIsLeftAlone() {
		Command script = new TestCommand("spawn");
		names.take(script);
		Command newer = new TestCommand("spawn");
		known.put("spawn", newer);
		names.giveBack(script);
		assertEquals(Map.of("spawn", newer), known);
	}

	@Test
	void twoScriptsCanHaveTheSameCommand() {
		Command plugins = new TestCommand("spawn");
		for (boolean firstGoesFirst : List.of(true, false)) {
			known.clear();
			known.put("spawn", plugins);
			Command first = new TestCommand("spawn");
			Command second = new TestCommand("spawn");
			names.take(first);
			names.take(second);
			assertSame(second, known.get("spawn"));
			names.giveBack(firstGoesFirst ? first : second);
			assertSame(firstGoesFirst ? second : first, known.get("spawn"));
			names.giveBack(firstGoesFirst ? second : first);
			assertEquals(Map.of("spawn", plugins), known);
		}
	}

	@Test
	void anAliasThatRepeatsTheNameIsFine() {
		Command plugins = new TestCommand("spawn");
		known.put("spawn", plugins);
		Command script = new TestCommand("spawn", "spawn");
		names.take(script);
		names.giveBack(script);
		assertEquals(Set.of("spawn"), known.keySet());
		assertSame(plugins, known.get("spawn"));
	}
}
