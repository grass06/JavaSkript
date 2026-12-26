package dev.scriptjava;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import io.papermc.paper.persistence.PersistentDataContainerView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.view.AnvilView;

/** Sees what players do with items that have an enchantment of one script, and runs the code for it. */
final class ScriptEnchants {
	/** What a level of one costs in an anvil, in levels of the player. */
	private static final int ANVIL_COST = 2;
	/** An enchanting table has three. */
	private static final int BUTTONS = 3;

	private record Found(ScriptEnchant enchant, int level) {}

	/** Runs the code of one that an item has. */
	private interface Use {
		void run(ScriptEnchant enchant, int level) throws Exception;
	}

	private final ScriptRuntime script;

	ScriptEnchants(ScriptRuntime script) {
		this.script = script;
		// Late, so that other scripts and plugins can say no first.
		script.listen(EntityDamageByEntityEvent.class, EventPriority.HIGH, this::hit);
		script.listen(EntityDamageEvent.class, EventPriority.HIGH, this::hurt);
		script.listen(EntityDeathEvent.class, EventPriority.HIGH, this::kill);
		script.listen(BlockBreakEvent.class, EventPriority.HIGH, event -> use(event, inHand(event.getPlayer()), enchant -> enchant.breakBlock != null,
				(enchant, level) -> enchant.breakBlock.run(event.getPlayer(), event.getBlock(), level, event)));
		script.listen(PlayerInteractEvent.class, EventPriority.HIGH, this::click);
		script.listen(EntityShootBowEvent.class, EventPriority.HIGH, event -> {
			if (!event.isCancelled() && event.getEntity() instanceof Player && event.getProjectile() instanceof Projectile shot) mark(shot, event.getBow());
		});
		script.listen(PlayerLaunchProjectileEvent.class, EventPriority.HIGH, event -> {
			if (!event.isCancelled()) mark(event.getProjectile(), event.getItemStack());
		});
		script.listen(ProjectileHitEvent.class, EventPriority.HIGH, event -> {
			Projectile shot = event.getEntity();
			if (shot.getShooter() instanceof Player player) {
				use(event, on(shot), enchant -> enchant.land != null, (enchant, level) -> enchant.land.run(player, shot, level, event));
			}
		});
		script.listen(EnchantItemEvent.class, EventPriority.HIGH, this::enchant);
		script.listen(PrepareAnvilEvent.class, EventPriority.HIGH, this::combine);
		script.listen(PrepareGrindstoneEvent.class, EventPriority.HIGH, this::grind);
	}

	/** The ones of this script. */
	private List<Found> on(PersistentDataContainerView data) {
		List<Found> found = new ArrayList<>();
		EnchantLevels.of(data).forEach((name, level) -> {
			ScriptEnchant enchant = ScriptEnchant.ALL.named(name);
			if (enchant != null && enchant.script == script) found.add(new Found(enchant, level));
		});
		return found;
	}

	private List<Found> on(ItemStack item) {
		return item == null || item.isEmpty() ? List.of() : on(item.getPersistentDataContainer());
	}

	private List<Found> on(Projectile shot) {
		return on(shot.getPersistentDataContainer());
	}

	private List<Found> inHand(Player player) {
		return on(player.getInventory().getItemInMainHand());
	}

	private static void use(Cancellable event, List<Found> found, Predicate<ScriptEnchant> does, Use code) {
		for (Found each : found) {
			if (!event.isCancelled() && does.test(each.enchant)) each.enchant.run(() -> code.run(each.enchant, each.level));
		}
	}

	/** An arrow has the enchantments of the bow. */
	private void mark(Projectile shot, ItemStack with) {
		if (!on(with).isEmpty()) EnchantLevels.put(shot.getPersistentDataContainer(), EnchantLevels.of(with.getPersistentDataContainer()));
	}

	private void hit(EntityDamageByEntityEvent event) {
		if (!(event.getEntity() instanceof LivingEntity target)) return;
		Player player;
		List<Found> found;
		// Thorns and the wide swing of a sword aren't what the player hit.
		if (event.getDamager() instanceof Player hitting && event.getCause() == DamageCause.ENTITY_ATTACK) {
			player = hitting;
			found = inHand(player);
		} else if (event.getDamager() instanceof Projectile shot && shot.getShooter() instanceof Player shooter) {
			player = shooter;
			found = on(shot);
		} else {
			return;
		}
		use(event, found, enchant -> enchant.hit != null, (enchant, level) -> enchant.hit.run(player, target, level, event));
	}

	private void hurt(EntityDamageEvent event) {
		if (!(event.getEntity() instanceof Player player)) return;
		Map<ScriptEnchant, Integer> highest = new LinkedHashMap<>();
		for (ItemStack item : script.platform().itemsInUse(player)) {
			for (Found each : on(item)) if (each.enchant.hurt != null) highest.merge(each.enchant, each.level, Math::max);
		}
		highest.forEach((enchant, level) -> {
			if (!event.isCancelled()) enchant.run(() -> enchant.hurt.run(player, level, event));
		});
	}

	private void kill(EntityDeathEvent event) {
		LivingEntity target = event.getEntity();
		Player player = target.getKiller();
		if (player == null) return;
		List<Found> found = event.getDamageSource().getDirectEntity() instanceof Projectile shot ? on(shot) : inHand(player);
		use(event, found, enchant -> enchant.kill != null, (enchant, level) -> enchant.kill.run(player, target, level, event));
	}

	private void click(PlayerInteractEvent event) {
		if (!event.getAction().isRightClick()) return;
		for (Found each : on(event.getItem())) {
			if (each.enchant.rightClick == null || event.useItemInHand() == Event.Result.DENY) continue;
			each.enchant.run(() -> each.enchant.rightClick.run(event.getPlayer(), each.level, event));
		}
	}

	private void enchant(EnchantItemEvent event) {
		if (event.isCancelled()) return;
		for (ScriptEnchant enchant : ScriptEnchant.ALL.of(script)) {
			ItemStack item = event.getItem();
			if (item.getType() != Material.BOOK && !enchant.fits(item) || !Script.chance(enchant.tablePercent)) continue;
			int most = Math.ceilDiv(enchant.levels * (event.whichButton() + 1), BUTTONS);
			enchant.add(item, Script.random(1, most));
		}
	}

	/** Two of the same level make a higher one, like with Minecraft's own. */
	private void combine(PrepareAnvilEvent event) {
		ItemStack first = event.getInventory().getFirstItem();
		ItemStack second = event.getInventory().getSecondItem();
		if (first == null || first.isEmpty() || first.getAmount() > 1 || second == null || second.isEmpty()) return;
		if (second.getType() != Material.ENCHANTED_BOOK && second.getType() != first.getType()) return;
		AnvilView anvil = event.getView();
		ItemStack result = event.getResult();
		boolean isNew = result == null || result.isEmpty();
		// It's too expensive.
		if (isNew && anvil.getRepairCost() > 0) return;
		if (isNew) result = first.clone();
		int cost = 0;
		for (Found each : on(second)) {
			if (!each.enchant.fits(first)) continue;
			int before = each.enchant.level(first);
			int level = before == each.level ? Math.max(before, Math.min(before + 1, each.enchant.levels)) : Math.max(before, each.level);
			if (level == before) continue;
			each.enchant.add(result, level);
			cost += level * ANVIL_COST;
		}
		if (cost == 0) return;
		event.setResult(result);
		anvil.setRepairCost(anvil.getRepairCost() + cost);
		// Otherwise the book stays there when the item also gets a name.
		if (anvil.getRepairItemCountCost() == 0) anvil.setRepairItemCountCost(1);
	}

	private void grind(PrepareGrindstoneEvent event) {
		ItemStack upper = event.getInventory().getUpperItem();
		ItemStack lower = event.getInventory().getLowerItem();
		ItemStack result = event.getResult();
		if (result == null || result.isEmpty()) {
			boolean isUpper = !on(upper).isEmpty();
			// It only does something with a single item then.
			ItemStack other = isUpper ? lower : upper;
			if (other != null && !other.isEmpty()) return;
			result = isUpper ? upper : lower;
		}
		List<Found> found = on(result);
		if (found.isEmpty() || result.getAmount() > 1) return;
		ItemStack clean = result.clone();
		found.forEach(each -> each.enchant.remove(clean));
		event.setResult(clean);
	}
}
