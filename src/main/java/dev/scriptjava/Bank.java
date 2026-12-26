package dev.scriptjava;

import org.bukkit.OfflinePlayer;

/** What knows how much money every player has. The amounts are never below 0. */
interface Bank {
	double get(OfflinePlayer player);

	boolean has(OfflinePlayer player, double amount);

	void add(OfflinePlayer player, double amount);

	/** @return false when the player doesn't have that much, and then nothing happened */
	boolean take(OfflinePlayer player, double amount);

	void set(OfflinePlayer player, double amount);

	/** How it looks in a message. This one can be below 0. */
	String text(double amount);
}
