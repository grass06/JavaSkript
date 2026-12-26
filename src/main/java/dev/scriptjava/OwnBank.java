package dev.scriptjava;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.function.Supplier;
import org.bukkit.OfflinePlayer;

/** script.java's own money, for servers without another plugin for it. It's in the variable "money" of every player. */
final class OwnBank implements Bank {
	private static final String NAME = "money";
	private static final String AMOUNT = "<amount>";

	private final Supplier<String> look;

	/** @param look how it looks, like $&lt;amount> */
	OwnBank(Supplier<String> look) {
		this.look = look;
	}

	@Override
	public double get(OfflinePlayer player) {
		return Script.vars.of(player).getDouble(NAME);
	}

	@Override
	public boolean has(OfflinePlayer player, double amount) {
		return cents(get(player)) >= cents(amount);
	}

	@Override
	public void add(OfflinePlayer player, double amount) {
		synchronized (Script.vars) {
			set(player, get(player) + amount);
		}
	}

	@Override
	public boolean take(OfflinePlayer player, double amount) {
		synchronized (Script.vars) {
			if (!has(player, amount)) return false;
			set(player, get(player) - amount);
			return true;
		}
	}

	@Override
	public void set(OfflinePlayer player, double amount) {
		double rounded = cents(amount);
		if (rounded == (long) rounded) Script.vars.of(player).set(NAME, (long) rounded);
		else Script.vars.of(player).set(NAME, rounded);
	}

	/** Computers can't write 0.1 exactly, so without this, 0.1 + 0.2 is more than 0.3. */
	private static double cents(double amount) {
		return BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP).doubleValue();
	}

	@Override
	public String text(double amount) {
		double rounded = cents(amount);
		String number = number(Math.abs(rounded));
		String text = look.get().contains(AMOUNT) ? look.get().replace(AMOUNT, number) : look.get() + number;
		return rounded < 0 ? "-" + text : text;
	}

	/** Like 1,250 or 1,250.50. */
	static String number(double amount) {
		return String.format(Locale.ROOT, amount == Math.rint(amount) ? "%,.0f" : "%,.2f", amount);
	}
}
