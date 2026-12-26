package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.scriptjava.internal.ScriptClassLoader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Skins of players, and sending them to other servers. */
class SkinTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private TestScript script;

	@BeforeEach
	void setUpScript() throws Throwable {
		platform.skinNames.addAll(List.of("Notch", "Alex"));
		script = start(_ -> {});
	}

	@AfterEach
	void close() {
		runtime.close();
	}

	@Test
	void everyoneSeesTheSkin() {
		script.skin(steve.player(), "Notch");
		platform.tick(1);
		assertEquals(Map.of(steve.player(), "Notch"), platform.skins);
		script.skin(steve.player(), "Alex");
		platform.tick(1);
		assertEquals(Map.of(steve.player(), "Alex"), platform.skins);
		script.resetSkin(steve.player());
		assertEquals(Map.of(), platform.skins);
		script.skin(steve.player(), "Notch");
		platform.tick(1);
		runtime.close();
		assertEquals(Map.of(), platform.skins);
	}

	/** Minecraft's servers can answer in another order. */
	@Test
	void theLastWishCounts() {
		platform.deferAsync = true;
		script.skin(steve.player(), "Notch");
		script.skin(steve.player(), "Alex");
		platform.finishNewestAsyncFirst();
		platform.tick(1);
		assertEquals(Map.of(steve.player(), "Alex"), platform.skins);
		script.skin(steve.player(), "Notch");
		script.resetSkin(steve.player());
		platform.finishAsync();
		platform.tick(1);
		assertEquals(Map.of(), platform.skins);
	}

	@Test
	void theNewestScriptCounts() throws Throwable {
		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		TestScript second = start(other, _ -> {});
		script.skin(steve.player(), "Notch");
		platform.tick(1);
		second.skin(steve.player(), "Alex");
		platform.tick(1);
		assertEquals(Map.of(steve.player(), "Alex"), platform.skins);
		other.close();
		assertEquals(Map.of(steve.player(), "Notch"), platform.skins);
	}

	@Test
	void whoLeavesIsForgotten() {
		script.skin(steve.player(), "Notch");
		platform.tick(1);
		platform.skins.clear();
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		script.resetSkin(steve.player());
		runtime.close();
		assertEquals(Map.of(), platform.skins);
	}

	@Test
	void theConsoleSaysWhenThereIsNoSkin() {
		script.skin(steve.player(), "Nobody");
		platform.tick(1);
		assertEquals(Map.of(), platform.skins);
		assertEquals("Error in Test.java (skin): IllegalArgumentException: There's no skin of Nobody. Is that the name of a player, and do Minecraft's servers work?",
				platform.logged().getFirst().lines().findFirst().orElseThrow());
	}

	@Test
	void playersGoToOtherServers() {
		platform.onNetwork.put(steve.player(), null);
		script.sendToServer(steve.player(), "lobby");
		assertEquals("lobby", platform.onNetwork.get(steve.player()));
		platform.tick(100);
		assertEquals(List.of(), platform.logged());
	}

	/** The proxy needs a moment to say that it's there. */
	@Test
	void whoJustJoinedWaitsForTheProxy() {
		script.sendToServer(steve.player(), "lobby");
		platform.tick(25);
		platform.onNetwork.put(steve.player(), null);
		platform.tick(5);
		assertEquals(new HashMap<>(Map.of(steve.player(), "lobby")), platform.onNetwork);
		platform.onNetwork.put(steve.player(), null);
		platform.tick(100);
		assertEquals(null, platform.onNetwork.get(steve.player()));
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void withoutAProxyTheConsoleSaysWhy() {
		script.sendToServer(steve.player(), "lobby");
		platform.tick(59);
		assertEquals(List.of(), platform.logged());
		platform.tick(100);
		assertEquals(1, platform.logged().size());
		assertEquals("Error in Test.java (sendToServer): IllegalStateException: Can't send Steve to lobby, because they didn't come through a proxy"
				+ " like Velocity. Without one, there's player.transfer(\"play.example.com\", 25565).", platform.logged().getFirst().lines().findFirst().orElseThrow());
	}
}
