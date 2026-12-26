package dev.scriptjava;

import io.papermc.paper.event.player.PlayerPurchaseEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantRecipe;

/** The trades of a script that players have open now. */
final class TradeWindows {
	/** @param merchant the one that the server knows, with a recipe for each of the trades */
	private record Window(Merchant merchant, List<Trades.Trade> trades) {}

	private final ScriptRuntime script;
	private final Map<HumanEntity, Window> open = new HashMap<>();

	TradeWindows(ScriptRuntime script) {
		this.script = script;
		script.listen(PlayerPurchaseEvent.class, EventPriority.MONITOR, event -> {
			Window window = open.get(event.getPlayer());
			if (event.isCancelled() || window == null || !window.merchant.equals(event.getMerchant())) return;
			PlayerCallback code = window.trades.get(window.merchant.getRecipes().indexOf(event.getTrade())).code();
			script.later("trades", 1, () -> code.run(event.getPlayer()));
		});
		script.listen(InventoryCloseEvent.class, EventPriority.MONITOR, event -> open.remove(event.getPlayer()));
	}

	void open(Player player, Component title, List<Trades.Trade> trades) {
		if (!script.isRunning()) return;
		Merchant merchant = script.platform().openTrades(player, title, trades.stream().map(trade -> new MerchantRecipe(trade.recipe())).toList());
		if (merchant != null) open.put(player, new Window(merchant, List.copyOf(trades)));
	}

	void closeAll() {
		List.copyOf(open.keySet()).forEach(HumanEntity::closeInventory);
	}
}
