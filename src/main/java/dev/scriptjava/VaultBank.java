package dev.scriptjava;

import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

/** The money of another plugin, like EssentialsX. Vault knows which one that is. Only use this class when Vault is there. */
final class VaultBank implements Bank {
	/** Closes every color, so that what's behind the money doesn't have it too. */
	private static final MiniMessage TAGS = MiniMessage.builder().strict(true).build();

	private final Economy economy;

	VaultBank(Economy economy) {
		this.economy = economy;
	}

	/** Lets scripts use the money of whatever plugin has some. Those can also come later. */
	static void connect() {
		PlayerMoney.others = () -> {
			Economy economy = Bukkit.getServicesManager().load(Economy.class);
			return economy == null || !economy.isEnabled() ? null : new VaultBank(economy);
		};
	}

	@Override
	public double get(OfflinePlayer player) {
		return economy.getBalance(player);
	}

	@Override
	public boolean has(OfflinePlayer player, double amount) {
		return economy.has(player, amount);
	}

	@Override
	public void add(OfflinePlayer player, double amount) {
		if (!economy.hasAccount(player)) economy.createPlayerAccount(player);
		check(economy.depositPlayer(player, amount), "give " + player.getName() + " anything");
	}

	@Override
	public boolean take(OfflinePlayer player, double amount) {
		return economy.has(player, amount) && economy.withdrawPlayer(player, amount).transactionSuccess();
	}

	@Override
	public void set(OfflinePlayer player, double amount) {
		double missing = amount - economy.getBalance(player);
		if (missing > 0) add(player, missing);
		else if (missing < 0) check(economy.withdrawPlayer(player, -missing), "take anything from " + player.getName());
	}

	private void check(EconomyResponse response, String what) {
		if (response.transactionSuccess()) return;
		throw new IllegalStateException(economy.getName() + " didn't " + what
				+ (response.errorMessage == null ? "." : ": " + response.errorMessage));
	}

	/** Some plugins color it with codes like &sect;a, and MiniMessage refuses those. */
	@Override
	public String text(double amount) {
		return TAGS.serialize(LegacyComponentSerializer.legacySection().deserialize(economy.format(amount)));
	}

	@Override
	public String toString() {
		return economy.getName();
	}
}
