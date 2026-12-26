package dev.scriptjava;

import java.util.function.Supplier;
import org.bukkit.OfflinePlayer;

/**
 * The money of one player: {@code if (money(player).take(50)) player.give(sword)}. The player doesn't have to be online.
 *
 * <p>In a message it looks like $1,250: {@code send(player, "You have " + money(player))}.
 *
 * <p>When the server has a plugin for money and Vault, it's the money of that plugin. Otherwise script.java has its own,
 * in the player's variable "money".
 */
public final class PlayerMoney {
	static final Supplier<Bank> NO_OTHERS = () -> null;

	/** What another plugin has, or null when there's none. */
	static volatile Supplier<Bank> others = NO_OTHERS;
	static volatile Bank own = new OwnBank(() -> "$<amount>");

	private final OfflinePlayer player;

	PlayerMoney(OfflinePlayer player) {
		this.player = player;
	}

	static Bank bank() {
		Bank other = others.get();
		return other == null ? own : other;
	}

	/** How much it is. */
	public double get() {
		return bank().get(player);
	}

	/** Whether the player has this much, or more. */
	public boolean has(double amount) {
		return bank().has(player, check(amount));
	}

	/** Gives the player this much. */
	public void add(double amount) {
		bank().add(player, check(amount));
	}

	/**
	 * Takes this much away from the player.
	 *
	 * @return false when the player doesn't have that much. Then they keep what they have.
	 */
	public boolean take(double amount) {
		return bank().take(player, check(amount));
	}

	/** From now on the player has exactly this much. */
	public void set(double amount) {
		bank().set(player, check(amount));
	}

	/**
	 * Takes this much away from the player and gives it to someone else.
	 *
	 * @return false when the player doesn't have that much. Then nothing changes.
	 */
	public boolean pay(OfflinePlayer other, double amount) {
		if (!take(amount)) return false;
		new PlayerMoney(other).add(amount);
		return true;
	}

	/** A player who pays -100 would get 100. */
	private static double check(double amount) {
		if (amount >= 0 && amount < Double.POSITIVE_INFINITY) return amount;
		throw new IllegalArgumentException(OwnBank.number(amount) + " can't be an amount of money. It has to be 0 or more.");
	}

	/** How it looks in a message, like $1,250. */
	@Override
	public String toString() {
		return bank().text(get());
	}
}
