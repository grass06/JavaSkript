package dev.scriptjava;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

/** Everything about a player that a game changes, and how it gets into their own data and back. */
final class PlayerThings {
	private static final NamespacedKey ITEMS = new NamespacedKey(Marks.NAMESPACE, "put_away_items");
	private static final NamespacedKey REST = new NamespacedKey(Marks.NAMESPACE, "put_away");
	/** There when what they have now are prizes. */
	private static final NamespacedKey PRIZES = new NamespacedKey(Marks.NAMESPACE, "put_away_prizes");
	private static final float WALK_SPEED = 0.2f;
	private static final float FLY_SPEED = 0.1f;
	private static final int FOOD = 20;
	private static final float SATURATION = 5;

	/** @param place null when its world isn't there any more */
	private record State(Location place, GameMode mode, boolean canFly, boolean flies, float walkSpeed, float flySpeed,
			double health, double absorption, int food, float saturation, float exhaustion, int air, int fire,
			int level, float progress, int experience, int slot, List<PotionEffect> effects) {
		static State of(Player player) {
			return new State(player.getLocation(), player.getGameMode(), player.getAllowFlight(), player.isFlying(), player.getWalkSpeed(),
					player.getFlySpeed(), player.getHealth(), player.getAbsorptionAmount(), player.getFoodLevel(), player.getSaturation(),
					player.getExhaustion(), player.getRemainingAir(), player.getFireTicks(), player.getLevel(), player.getExp(),
					player.getTotalExperience(), player.getInventory().getHeldItemSlot(), List.copyOf(player.getActivePotionEffects()));
		}

		/** Like someone who's new on the server. */
		static State fresh(Player player) {
			return new State(player.getLocation(), GameMode.SURVIVAL, false, false, WALK_SPEED, FLY_SPEED, Double.MAX_VALUE, 0, FOOD, SATURATION, 0,
					player.getMaximumAir(), 0, 0, 0, 0, player.getInventory().getHeldItemSlot(), List.of());
		}

		void give(Player player) {
			player.setGameMode(mode);
			player.setAllowFlight(canFly);
			player.setFlying(flies);
			player.setWalkSpeed(walkSpeed);
			player.setFlySpeed(flySpeed);
			player.clearActivePotionEffects();
			player.addPotionEffects(effects);
			player.setHealth(Math.min(health, player.getAttribute(Attribute.MAX_HEALTH).getValue()));
			player.setAbsorptionAmount(absorption);
			player.setFoodLevel(food);
			player.setSaturation(saturation);
			player.setExhaustion(exhaustion);
			player.setRemainingAir(air);
			player.setFireTicks(fire);
			player.setFreezeTicks(0);
			player.setFallDistance(0);
			player.setVelocity(new Vector());
			player.getInventory().setHeldItemSlot(slot);
			giveLevels(player);
		}

		void giveLevels(Player player) {
			player.setLevel(level);
			player.setExp(progress);
			player.setTotalExperience(experience);
		}

		boolean hasMoreLevelsThan(State other) {
			return level + progress > other.level + other.progress;
		}
	}

	private PlayerThings() {}

	static boolean arePutAway(Player player) {
		return player.getPersistentDataContainer().has(ITEMS);
	}

	/** They still have everything after it. */
	static void putAway(Player player) {
		// What's on the mouse goes back to the inventory.
		player.closeInventory();
		PersistentDataContainer data = player.getPersistentDataContainer();
		ThingVariables.of(player, REST).set("state", State.of(player));
		data.set(ITEMS, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(player.getInventory().getContents()));
	}

	static void clear(Player player) {
		player.closeInventory();
		player.getInventory().clear();
		State.fresh(player).give(player);
	}

	private static State putAwayOf(Player player) {
		return ThingVariables.of(player, REST).get("state", State.class);
	}

	/** They already have their own levels again, so that a prize can be some more. */
	static void clearForPrizes(Player player) {
		boolean watches = player.getGameMode() == GameMode.SPECTATOR;
		clear(player);
		if (watches) player.setGameMode(GameMode.SPECTATOR);
		putAwayOf(player).giveLevels(player);
		player.getPersistentDataContainer().set(PRIZES, PersistentDataType.BOOLEAN, true);
	}

	static void giveBack(Player player) {
		PersistentDataContainer data = player.getPersistentDataContainer();
		State state = putAwayOf(player);
		boolean hasPrizes = data.has(PRIZES);
		ItemStack[] items = ItemStack.deserializeItemsFromBytes(data.get(ITEMS, PersistentDataType.BYTE_ARRAY));
		player.closeInventory();
		State now = State.of(player);
		List<ItemStack> prizes = Stream.of(player.getInventory().getContents()).filter(Objects::nonNull).map(ItemStack::clone).toList();
		player.leaveVehicle();
		player.eject();
		// First the place, because other plugins can have an inventory for each world.
		player.teleport(state.place != null ? state.place : Bukkit.getWorlds().getFirst().getSpawnLocation());
		PlayerInventory inventory = player.getInventory();
		inventory.setContents(Arrays.copyOf(items, Math.min(items.length, inventory.getSize())));
		state.give(player);
		data.remove(ITEMS);
		data.remove(REST);
		data.remove(PRIZES);
		if (!hasPrizes) return;
		player.give(prizes);
		if (now.hasMoreLevelsThan(state)) now.giveLevels(player);
		player.addPotionEffects(now.effects);
	}
}
