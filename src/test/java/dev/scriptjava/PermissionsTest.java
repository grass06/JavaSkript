package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.scriptjava.internal.ScriptClassLoader;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What a script allows players. */
class PermissionsTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");

	@AfterEach
	void close() {
		runtime.close();
	}

	private List<Map<String, Boolean>> given() {
		return platform.permissions.getOrDefault(steve.player(), List.of());
	}

	@Test
	void theyHaveExactlyTheOnesFromTheLastTime() throws Throwable {
		TestScript script = start(it -> it.permissions(steve.player(), "My.Fly", "-my.build"));
		assertEquals(List.of(Map.of("my.fly", true, "my.build", false)), given());
		script.permissions(steve.player(), List.of("my.speed"));
		assertEquals(List.of(Map.of("my.speed", true)), given());
		script.permissions(steve.player());
		assertEquals(List.of(), given());
	}

	/** The server has to work out all of them again, and tell the player which commands there are. */
	@Test
	void theSameOnesArentGivenAgain() throws Throwable {
		TestScript script = start(it -> it.permissions(steve.player(), "my.fly", "my.build"));
		List<Map<String, Boolean>> before = given();
		script.permissions(steve.player(), "my.build", "my.fly");
		assertEquals(1, before.size());
		before.clear();
		script.permissions(steve.player(), "my.fly", "my.build");
		assertEquals(List.of(), given());
	}

	@Test
	void everyScriptHasItsOwn() throws Throwable {
		TestScript script = start(it -> it.permissions(steve.player(), "my.fly"));
		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(other, it -> it.permissions(steve.player(), "my.build"));
		assertEquals(List.of(Map.of("my.fly", true), Map.of("my.build", true)), given());
		script.permissions(steve.player());
		assertEquals(List.of(Map.of("my.build", true)), given());
		other.close();
		assertEquals(List.of(), given());
	}

	@Test
	void theyGoWithThePlayerAndTheScript() throws Throwable {
		FakeSender alex = FakeSender.player("Alex");
		TestScript script = start(it -> it.permissions(steve.player(), "my.fly"));
		script.permissions(alex.player(), "my.fly");
		// Other code that runs when someone leaves can still look at them. After that the server forgets them.
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		assertEquals(List.of(Map.of("my.fly", true)), given());
		platform.permissions.remove(steve.player());
		runtime.close();
		assertEquals(Map.of(), platform.permissions);
		script.permissions(alex.player(), "my.fly");
		assertEquals(Map.of(), platform.permissions);
	}

	@Test
	void aNameHasToBeOne() throws Throwable {
		TestScript script = start(it -> {});
		for (String wrong : List.of("", " ", "-", "my fly", "my.fly, my.build")) {
			assertEquals("\"" + wrong + "\" can't be a permission. They look like my.fly, or -my.fly to take one away.",
					assertThrows(IllegalArgumentException.class, () -> script.permissions(steve.player(), wrong)).getMessage());
		}
		assertEquals(List.of(), given());
	}
}
