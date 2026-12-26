package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;

/** Titles, action bars, boss bars and the text around the tab list. */
class ScreenTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	private final Player player = steve.player();

	private void leaves(FakeSender who) {
		platform.fire(new PlayerQuitEvent(who.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		who.online = false;
	}

	@Test
	void titlesAndActionBars() throws Throwable {
		start(script -> {
			script.placeholder("me", one -> one.getName());
			Audience both = Audience.audience(player, alex.player());
			Script.title(both, "<gold>Hi %script_me%", "<gray>there");
			Script.title(player, "<red>3", "", 20);
			Script.actionBar(both, "%script_me%'s");
			Script.actionBar(player, "<gray>Height: 64");
		});
		assertEquals(List.of("title Hi Steve|there 10+70+20", "title 3| 0+20+10", "action bar Steve's", "action bar Height: 64"), steve.shown);
		assertEquals(List.of("title Hi Alex|there 10+70+20", "action bar Alex's"), alex.shown);
	}

	@Test
	void booksAndSounds() throws Throwable {
		FakeWorld world = new FakeWorld("world");
		start(script -> {
			script.placeholder("me", one -> one.getName());
			Script.book(player, "<red>Rules<newline>Be nice, %script_me%", "The end");
			Script.sound(Audience.audience(player, alex.player()), Sound.ENTITY_PLAYER_LEVELUP);
			Script.sound(player, Sound.BLOCK_ANVIL_LAND, 0.5, 2);
			Script.sound(world.at(1, 2, 3), Sound.BLOCK_ANVIL_LAND);
			Script.sound(world.at(1, 2, 3), Sound.BLOCK_ANVIL_LAND, 3, 0.5);
		});
		assertEquals(List.of("book [Rules\nBe nice, Steve, The end]", "sound entity.player.levelup 1.0 1.0 from Steve", "sound block.anvil.land 0.5 2.0 from Steve"),
				steve.shown);
		assertEquals(List.of("sound entity.player.levelup 1.0 1.0 from Alex"), alex.shown);
		assertEquals(List.of("minecraft:block.anvil.land 1.0 1.0 at 1 2 3", "minecraft:block.anvil.land 3.0 0.5 at 1 2 3"), world.sounds);
	}

	@Test
	void aBossBarChanges() throws Throwable {
		TestScript script = start(it -> it.bossBar(player, "<red>Raid", 0.25));
		BossBar bar = steve.bossBars.getFirst();
		assertEquals("Raid", FakeSender.plain(bar.name()));
		assertEquals(0.25f, bar.progress());
		assertEquals(BossBar.Color.WHITE, bar.color());
		script.bossBar(player, "Almost", 7, BossBar.Color.RED);
		assertEquals(List.of(bar), steve.bossBars);
		assertEquals("Almost", FakeSender.plain(bar.name()));
		assertEquals(1, bar.progress());
		assertEquals(BossBar.Color.RED, bar.color());
		for (double nothing : new double[] {-1, Double.NaN}) {
			script.bossBar(player, "Empty", nothing);
			assertEquals(0, bar.progress());
		}
	}

	@Test
	void bossBarsGoAway() throws Throwable {
		TestScript script = start(it -> {
			it.bossBar(player, "a", 1);
			it.bossBar(alex.player(), "b", 1);
		});
		script.hideBossBar(player);
		script.hideBossBar(player);
		assertEquals(List.of(), steve.bossBars);
		script.bossBar(player, "again", 1);
		assertEquals(1, steve.bossBars.size());
		leaves(steve);
		assertEquals(List.of(), steve.bossBars);
		// A timer can still have them.
		script.bossBar(player, "late", 1);
		assertEquals(List.of(), steve.bossBars);
		runtime.close();
		assertEquals(List.of(), alex.bossBars);
		script.bossBar(alex.player(), "late", 1);
		assertEquals(List.of(), alex.bossBars);
	}

	@Test
	void theTabListIsOnlySentWhenItsDifferent() throws Throwable {
		TestScript script = start(it -> it.tabList(player, "<gold>Server", "a<newline>b"));
		script.tabList(player, "<gold>Server", "a<newline>b");
		script.tabList(player, "<gold>Server", "c");
		script.tabList(alex.player(), "x", "y");
		leaves(alex);
		script.tabList(alex.player(), "x", "y");
		runtime.close();
		script.tabList(player, "late", "");
		assertEquals(List.of("tab list Server|a\nb", "tab list Server|c", "tab list |"), steve.shown);
		assertEquals(List.of("tab list x|y", "tab list |"), alex.shown);
	}
}
