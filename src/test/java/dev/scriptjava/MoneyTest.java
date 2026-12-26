package dev.scriptjava;

import static dev.scriptjava.Script.money;
import static dev.scriptjava.Script.vars;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What players have to buy things with. */
class MoneyTest {
	private final OfflinePlayer steve = FakeSender.player("Steve").player();
	private final OfflinePlayer alex = FakeSender.player("Alex").player();

	@AfterEach
	void forget() {
		vars.delete("money");
		PlayerMoney.others = PlayerMoney.NO_OTHERS;
		PlayerMoney.own = new OwnBank(() -> "$<amount>");
	}

	@Test
	void itComesAndGoes() {
		assertEquals(0, money(steve).get());
		money(steve).add(50);
		assertTrue(money(steve).take(20));
		assertEquals(30, money(steve).get());
		assertEquals(0, money(alex).get());
		money(steve).set(12.5);
		assertEquals(12.5, money(steve).get());
		assertTrue(money(steve).has(12.5));
		assertFalse(money(steve).has(12.51));
		money(steve).set(0);
		assertEquals(0, money(steve).get());
	}

	@Test
	void whoHasntEnoughKeepsIt() {
		money(steve).add(30);
		assertFalse(money(steve).take(30.01));
		assertFalse(money(steve).pay(alex, 31));
		assertEquals(30, money(steve).get());
		assertEquals(0, money(alex).get());
		assertTrue(money(steve).pay(alex, 30));
		assertEquals(0, money(steve).get());
		assertEquals(30, money(alex).get());
	}

	/** Scripts from before that have it in the variable "money" go on working. */
	@Test
	void itsAVariable() {
		vars.of(steve).set("money", 100);
		money(steve).add(5);
		money(alex).add(0.5);
		assertEquals(105, vars.of(steve).getLong("money"));
		assertEquals("105", vars.of(steve).getString("money", ""));
		assertEquals(List.of("105", "0.5"), vars.top("money", 10).stream().map(top -> top.value().toString()).toList());
		vars.of(steve).delete("money");
		assertEquals(0, money(steve).get());
	}

	/** In a computer, 0.1 + 0.2 is a tiny bit more than 0.3. */
	@Test
	void centsStayCents() {
		for (int i = 0; i < 3; i++) money(steve).add(0.1);
		assertEquals("0.3", vars.of(steve).getString("money", ""));
		assertTrue(money(steve).has(0.1 + 0.2));
		assertTrue(money(steve).take(0.1 + 0.2));
		assertEquals(0, money(steve).get());
		money(steve).set(1e15);
		money(steve).add(1);
		assertEquals(1_000_000_000_000_001L, vars.of(steve).getLong("money"));
	}

	/** Otherwise /pay Alex -100 takes money from Alex. */
	@Test
	void nobodyPaysLessThanNothing() {
		money(steve).set(30);
		PlayerMoney money = money(steve);
		for (DoubleConsumer code : List.<DoubleConsumer>of(money::add, money::take, money::has, money::set, amount -> money.pay(alex, amount))) {
			assertEquals("-5 can't be an amount of money. It has to be 0 or more.",
					assertThrows(IllegalArgumentException.class, () -> code.accept(-5)).getMessage());
			assertThrows(IllegalArgumentException.class, () -> code.accept(Double.NaN));
			assertThrows(IllegalArgumentException.class, () -> code.accept(Double.POSITIVE_INFINITY));
		}
		assertEquals(30, money(steve).get());
	}

	@Test
	void howItLooks() {
		assertEquals("$1,250", money(1250));
		assertEquals("$0.50", money(0.5));
		assertEquals("-$3", money(-3));
		assertEquals("$1,000,000", money(1_000_000L));
		assertEquals("$0", money(0.001));
		money(steve).add(1250.5);
		assertEquals("You have $1,250.50.", "You have " + money(steve) + ".");
		PlayerMoney.own = new OwnBank(() -> "<gold><amount> coins");
		assertEquals("<gold>5 coins", money(5));
		PlayerMoney.own = new OwnBank(() -> "€");
		assertEquals("€5", money(5));
	}

	/** Another plugin that has money, like EssentialsX. */
	private static final class OtherPlugin {
		private final Map<OfflinePlayer, Double> accounts = new HashMap<>();
		private final List<String> calls = new ArrayList<>();
		private String refusal;

		private Economy economy() {
			return (Economy) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Economy.class}, (_, method, args) -> {
				OfflinePlayer player = args != null && args[0] instanceof OfflinePlayer it ? it : null;
				return switch (method.getName()) {
					case "getName" -> "Essentials";
					case "hasAccount" -> accounts.containsKey(player);
					case "createPlayerAccount" -> accounts.putIfAbsent(player, 0.0) == null;
					case "getBalance" -> accounts.getOrDefault(player, 0.0);
					case "has" -> accounts.getOrDefault(player, 0.0) >= (double) args[1];
					case "format" -> "\u00a7a" + args[0] + " <Dollars>";
					case "depositPlayer" -> change(player, (double) args[1]);
					case "withdrawPlayer" -> change(player, -(double) args[1]);
					default -> throw new UnsupportedOperationException(method.getName());
				};
			});
		}

		private EconomyResponse change(OfflinePlayer player, double amount) {
			calls.add(player.getName() + " " + amount);
			if (refusal != null) return new EconomyResponse(0, accounts.get(player), ResponseType.FAILURE, refusal);
			return new EconomyResponse(amount, accounts.merge(player, amount, Double::sum), ResponseType.SUCCESS, null);
		}
	}

	@Test
	void whenAnotherPluginHasMoneyItsThat() {
		OtherPlugin plugin = new OtherPlugin();
		PlayerMoney.others = () -> new VaultBank(plugin.economy());
		vars.of(steve).set("money", 1);
		money(steve).add(50);
		assertFalse(money(steve).take(51));
		assertTrue(money(steve).pay(alex, 20));
		assertEquals(30, money(steve).get());
		assertTrue(money(steve).has(30));
		money(steve).set(100);
		money(alex).set(5);
		assertEquals(Map.of(steve, 100.0, alex, 5.0), plugin.accounts);
		assertEquals(List.of("Steve 50.0", "Steve -20.0", "Alex 20.0", "Steve 70.0", "Alex -15.0"), plugin.calls);
		assertEquals(1, vars.of(steve).getInt("money"));
		// Its colors work in a message, and what looks like a tag isn't one.
		assertEquals("<green>5.0 \\<Dollars></green>", money(5));
	}

	@Test
	void theOtherPluginCanRefuse() {
		OtherPlugin plugin = new OtherPlugin();
		PlayerMoney.others = () -> new VaultBank(plugin.economy());
		plugin.accounts.put(steve, 100.0);
		plugin.refusal = "That's too much";
		assertFalse(money(steve).take(5));
		assertEquals("Essentials didn't give Steve anything: That's too much",
				assertThrows(IllegalStateException.class, () -> money(steve).add(5)).getMessage());
		assertEquals("Essentials didn't take anything from Steve: That's too much",
				assertThrows(IllegalStateException.class, () -> money(steve).set(5)).getMessage());
	}
}
