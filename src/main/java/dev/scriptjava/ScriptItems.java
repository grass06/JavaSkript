package dev.scriptjava;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import java.util.stream.Stream;
import org.bukkit.Keyed;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Sees what players do with the items of one script, and runs the code for it. */
final class ScriptItems {
	private final ScriptRuntime script;

	ScriptItems(ScriptRuntime script) {
		this.script = script;
		// Late, so that other scripts and plugins can say no first.
		script.listen(PlayerInteractEvent.class, EventPriority.HIGH, this::click);
		script.listen(EntityDamageByEntityEvent.class, EventPriority.HIGH, this::hit);
		script.listen(BlockBreakEvent.class, EventPriority.HIGH, this::breakBlock);
		script.listen(PlayerItemConsumeEvent.class, EventPriority.HIGH, this::eat);
		script.listen(EntityShootBowEvent.class, EventPriority.HIGH, event -> {
			if (!event.isCancelled() && event.getEntity() instanceof Player player && event.getProjectile() instanceof Projectile shot) {
				shoot(player, event.getBow(), shot);
			}
		});
		script.listen(PlayerLaunchProjectileEvent.class, EventPriority.HIGH, event -> {
			if (!event.isCancelled()) shoot(event.getPlayer(), event.getItemStack(), event.getProjectile());
		});
		script.listen(ProjectileHitEvent.class, EventPriority.HIGH, this::land);
		script.listen(PrepareItemCraftEvent.class, EventPriority.HIGH, this::craft);
		script.listen(PlayerJoinEvent.class, EventPriority.MONITOR,
				event -> ScriptItem.ALL.of(script).forEach(item -> item.showCooldown(event.getPlayer())));
	}

	/** Null when it's no item of this script. */
	private ScriptItem ours(ScriptItem item) {
		return item != null && item.script == script ? item : null;
	}

	private ScriptItem inHand(Player player) {
		return ours(ScriptItem.of(player.getInventory().getItemInMainHand()));
	}

	private void click(PlayerInteractEvent event) {
		if (event.useItemInHand() == Event.Result.DENY) return;
		Player player = event.getPlayer();
		boolean right = event.getAction().isRightClick();
		if (right && event.getHand() == EquipmentSlot.OFF_HAND) {
			// The game tries the other hand too when it thinks that the first one did nothing.
			ScriptItem main = ScriptItem.of(player.getInventory().getItemInMainHand());
			if (main != null && main.rightClick != null) {
				event.setCancelled(true);
				return;
			}
		}
		ScriptItem item = ours(ScriptItem.of(event.getItem()));
		if (item == null || !right && !event.getAction().isLeftClick()) return;
		PlayerThingCallback<PlayerInteractEvent> code = right ? item.rightClick : item.leftClick;
		if (code == null) return;
		event.setCancelled(true);
		item.use(player, () -> code.run(player, event));
	}

	private void hit(EntityDamageByEntityEvent event) {
		// Thorns and the wide swing of a sword aren't what the player hit.
		if (event.isCancelled() || event.getCause() != DamageCause.ENTITY_ATTACK) return;
		if (!(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof LivingEntity target)) return;
		ScriptItem item = inHand(player);
		if (item != null && item.hit != null) item.use(player, () -> item.hit.run(player, target, event));
	}

	private void breakBlock(BlockBreakEvent event) {
		if (event.isCancelled()) return;
		Player player = event.getPlayer();
		Block block = event.getBlock();
		ScriptItem item = inHand(player);
		if (item != null && item.breakBlock != null) item.use(player, () -> item.breakBlock.run(player, block, event));
	}

	private void eat(PlayerItemConsumeEvent event) {
		if (event.isCancelled()) return;
		ScriptItem item = ours(ScriptItem.of(event.getItem()));
		if (item != null && item.eat != null) item.use(event.getPlayer(), () -> item.eat.run(event.getPlayer(), event));
	}

	private void shoot(Player player, ItemStack with, Projectile shot) {
		ScriptItem item = ours(ScriptItem.of(with));
		if (item == null) return;
		if (item.land != null) item.mark(shot);
		if (item.shoot != null) item.use(player, () -> item.shoot.run(player, shot));
	}

	private void land(ProjectileHitEvent event) {
		Projectile shot = event.getEntity();
		if (event.isCancelled() || !(shot.getShooter() instanceof Player player)) return;
		ScriptItem item = ours(ScriptItem.ALL.of(shot.getPersistentDataContainer()));
		if (item != null && item.land != null) item.run(() -> item.land.run(player, shot, event));
	}

	/** A gem that looks like a diamond is no diamond. Only recipes of scripts can use it. */
	private void craft(PrepareItemCraftEvent event) {
		if (event.getRecipe() instanceof Keyed recipe && recipe.getKey().getNamespace().equals(Marks.NAMESPACE)) return;
		if (Stream.of(event.getInventory().getMatrix()).anyMatch(item -> ours(ScriptItem.of(item)) != null)) event.getInventory().setResult(null);
	}
}
