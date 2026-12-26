package dev.scriptjava;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;

/** The window that villagers have, with your own trades in it. Players pay with items. */
public final class Trades {
	/** What someone can buy, and what happens then. */
	record Trade(MerchantRecipe recipe, PlayerCallback code) {}

	private static final PlayerCallback NOTHING = _ -> {};

	private final ScriptRuntime runtime;
	private final Component title;
	private final List<Trade> trades = new ArrayList<>();

	Trades(ScriptRuntime runtime, Component title) {
		this.runtime = runtime;
		this.title = title;
	}

	/** Adds a trade: {@code trade(ItemStack.of(Material.EMERALD, 5), ItemStack.of(Material.DIAMOND))} costs 5 emeralds. */
	public Trades trade(ItemStack price, ItemStack item) {
		return trade(price, item, NOTHING);
	}

	/** Adds a trade with code that runs every time someone does it: {@code player -> send(player, "Thanks!")}. */
	public Trades trade(ItemStack price, ItemStack item, PlayerCallback code) {
		return add(List.of(price), item, code);
	}

	/** Adds a trade that costs two different things. The last one is what the player gets. */
	public Trades trade(ItemStack price, ItemStack secondPrice, ItemStack item) {
		return trade(price, secondPrice, item, NOTHING);
	}

	/** Adds a trade that costs two different things, with code that runs every time someone does it. */
	public Trades trade(ItemStack price, ItemStack secondPrice, ItemStack item, PlayerCallback code) {
		return add(List.of(price, secondPrice), item, code);
	}

	private Trades add(List<ItemStack> prices, ItemStack item, PlayerCallback code) {
		MerchantRecipe recipe = new MerchantRecipe(item, Integer.MAX_VALUE);
		recipe.setExperienceReward(false);
		recipe.setIngredients(prices);
		trades.add(new Trade(recipe, code));
		return this;
	}

	/** Shows them to a player. */
	public void open(Player player) {
		if (trades.isEmpty()) throw new IllegalStateException("There's nothing to trade yet. Put something in with .trade(price, item).");
		runtime.tradeWindows().open(player, title, trades);
	}
}
