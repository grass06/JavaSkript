package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CommandNamesTest {
	private final FakePlatform platform = new FakePlatform();
	private final FakePlatform.KnownCommands known = new FakePlatform.KnownCommands();
	private final CommandNames names = new CommandNames(known);
	private final CommandNode<CommandSourceStack> plugins = LiteralArgumentBuilder.<CommandSourceStack>literal("spawn").build();

	private CommandTree script(String name, String... aliases) {
		ScriptCommand command = ScriptCommand.withWords(name, (CommandCallback) (sender, args) -> {}).aliases(aliases);
		return new CommandTree(name, List.of(new RunningCommand(command, null, platform)), platform);
	}

	@Test
	void aCommandGetsItsNamesAndLosesThemAgain() {
		CommandTree spawn = script("spawn", "hub");
		names.take(spawn);
		assertEquals(Set.of("spawn", "hub", "script.java:spawn", "script.java:hub"), known.keySet());
		known.forEach((name, command) -> assertEquals(name, command.getName()));
		names.giveBack(spawn);
		assertEquals(Map.of(), known);
	}

	@Test
	void takenNamesGoBackToTheirOwner() {
		known.put(plugins);
		CommandTree script = script("spawn");
		names.take(script);
		assertNotSame(plugins, known.get("spawn"));
		names.giveBack(script);
		assertEquals(Set.of("spawn"), known.keySet());
		assertSame(plugins, known.get("spawn"));
	}

	@Test
	void aNameSomeoneElseTookSinceIsLeftAlone() {
		CommandTree script = script("spawn");
		names.take(script);
		known.put(plugins);
		names.giveBack(script);
		assertEquals(Set.of("spawn"), known.keySet());
		assertSame(plugins, known.get("spawn"));
	}

	@Test
	void twoScriptsCanHaveTheSameCommand() {
		for (boolean firstGoesFirst : List.of(true, false)) {
			known.clear();
			known.put(plugins);
			CommandTree first = script("spawn");
			CommandTree second = script("spawn");
			names.take(first);
			CommandNode<CommandSourceStack> firsts = known.get("spawn");
			names.take(second);
			CommandNode<CommandSourceStack> seconds = known.get("spawn");
			assertNotSame(firsts, seconds);
			names.giveBack(firstGoesFirst ? first : second);
			assertSame(firstGoesFirst ? seconds : firsts, known.get("spawn"));
			names.giveBack(firstGoesFirst ? second : first);
			assertEquals(Set.of("spawn"), known.keySet());
			assertSame(plugins, known.get("spawn"));
		}
	}

	@Test
	void anAliasThatRepeatsTheNameIsFine() {
		known.put(plugins);
		CommandTree script = script("spawn", "spawn");
		names.take(script);
		names.giveBack(script);
		assertEquals(Set.of("spawn"), known.keySet());
		assertSame(plugins, known.get("spawn"));
	}

	@Test
	void aServerThatForgotThemGetsThemAgain() {
		known.put(plugins);
		CommandTree first = script("spawn", "hub");
		CommandTree second = script("spawn");
		names.take(first);
		names.take(second);
		// A reload keeps what plugins have. The rest is gone, and plugins may have something new.
		known.clear();
		CommandNode<CommandSourceStack> newOne = LiteralArgumentBuilder.<CommandSourceStack>literal("spawn").build();
		known.put(newOne);
		names.takeAgain();
		assertEquals(List.of(first, second), names.all());
		assertEquals(Set.of("spawn", "hub", "script.java:spawn", "script.java:hub"), known.keySet());
		names.giveBack(second);
		assertNotSame(newOne, known.get("spawn"));
		names.giveBack(first);
		assertEquals(Set.of("spawn"), known.keySet());
		assertSame(newOne, known.get("spawn"));
	}
}
