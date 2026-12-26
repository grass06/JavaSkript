package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.papermc.paper.event.player.PlayerPurchaseEvent;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantRecipe;
import org.junit.jupiter.api.Test;

/** The window of a villager, with trades of a script. */
class TradesTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	private final ItemStack emeralds = new FakeItem("emerald", 5);
	private final ItemStack diamond = new FakeItem("diamond");
	private final ItemStack sword = new FakeItem("sword");
	private Trades trades;

	private void startWithTrades() throws Throwable {
		start(script -> trades = script.trades("<gold>Bob")
				.trade(emeralds, diamond)
				.trade(emeralds, diamond, sword, player -> heard.add(player.getName() + " has a sword"))
				.trade(diamond, emeralds, player -> heard.add(player.getName() + " has emeralds")));
	}

	/** What the server says when someone takes what's on the right side. */
	private PlayerPurchaseEvent take(Player player, Merchant merchant, int trade) {
		PlayerPurchaseEvent event = new PlayerPurchaseEvent(player, merchant, merchant.getRecipes().get(trade), false, true);
		platform.fire(event);
		return event;
	}

	private static String describe(MerchantRecipe trade) {
		return trade.getIngredients() + " -> " + trade.getResult() + " " + trade.getMaxUses() + " " + trade.hasExperienceReward();
	}

	@Test
	void showsAllTrades() throws Throwable {
		startWithTrades();
		trades.open(steve.player());
		assertEquals(Component.text("Bob", NamedTextColor.GOLD), steve.open.title);
		assertEquals(List.of("[5 emerald] -> diamond 2147483647 false", "[5 emerald, diamond] -> sword 2147483647 false",
				"[diamond] -> 5 emerald 2147483647 false"), platform.merchants.getFirst().getRecipes().stream().map(TradesTest::describe).toList());

		trades.open(alex.player());
		assertNotSame(platform.merchants.get(0), platform.merchants.get(1), "only one player can use one");
		assertNotSame(platform.merchants.get(0).getRecipes().getFirst(), platform.merchants.get(1).getRecipes().getFirst());
	}

	@Test
	void tellsWhenSomeoneTrades() throws Throwable {
		startWithTrades();
		trades.open(steve.player());
		Merchant bob = platform.merchants.getFirst();
		take(steve.player(), bob, 0);
		take(steve.player(), bob, 1);
		assertEquals(List.of(), heard, "in the next tick they can open something else");
		platform.tick(1);
		assertEquals(List.of("Steve has a sword"), heard);
		take(steve.player(), bob, 2);
		take(steve.player(), bob, 2);
		platform.tick(1);
		assertEquals(List.of("Steve has a sword", "Steve has emeralds", "Steve has emeralds"), heard);
	}

	@Test
	void otherTradesAreLeftAlone() throws Throwable {
		startWithTrades();
		trades.open(steve.player());
		trades.open(alex.player());
		take(steve.player(), platform.merchants.get(1), 1);
		platform.fire(new InventoryCloseEvent(steve.player().getOpenInventory()));
		take(steve.player(), platform.merchants.get(0), 1);
		platform.tick(1);
		assertEquals(List.of(), heard);
	}

	@Test
	void closesWhenTheScriptGoes() throws Throwable {
		startWithTrades();
		trades.open(steve.player());
		assertNotNull(steve.open.title);
		runtime.close();
		assertNull(steve.open.title);
		trades.open(steve.player());
		assertNull(steve.open.title);
	}

	@Test
	void needsTrades() throws Throwable {
		start(script -> trades = script.trades("Bob"));
		assertEquals("There's nothing to trade yet. Put something in with .trade(price, item).",
				assertThrows(IllegalStateException.class, () -> trades.open(steve.player())).getMessage());
	}
}
