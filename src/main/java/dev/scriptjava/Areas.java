package dev.scriptjava;

import io.papermc.paper.event.player.PlayerFlowerPotManipulateEvent;
import io.papermc.paper.event.player.PlayerOpenSignEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/** Looks who goes in and out of the areas of one script, and keeps the protected ones as they are. */
final class Areas {
	private final ScriptRuntime script;
	private final Platform platform;
	private final List<Area> watched = new ArrayList<>();
	private final List<Area> guarded = new ArrayList<>();
	private final List<Area> peaceful = new ArrayList<>();
	/** The ones that not everyone can go in. */
	private final List<Area> restricted = new ArrayList<>();
	/** Where players were when they were still in the right place. */
	private final Map<Player, Location> lastPlaces = new HashMap<>();
	/** The ones that get another biome. */
	final SlowWork biomes;
	private boolean watches;
	private boolean guards;
	private boolean calms;

	Areas(ScriptRuntime script, Platform platform) {
		this.script = script;
		this.platform = platform;
		biomes = new SlowWork(script, "biome");
	}

	void watch(Area area) {
		if (!watched.contains(area)) watched.add(area);
		if (watches) return;
		watches = true;
		// Every tick, because someone who runs is through a finish line in two.
		script.every("areas", 1, _ -> look());
		script.onQuit(player -> {
			List.copyOf(watched).forEach(each -> each.left(player));
			lastPlaces.remove(player);
		});
	}

	void restrict(Area area) {
		if (!restricted.contains(area)) restricted.add(area);
		watch(area);
	}

	void forget(Area area) {
		for (List<Area> areas : List.of(watched, guarded, peaceful, restricted)) areas.remove(area);
	}

	/** The ones that do something by themselves. */
	int count() {
		return (int) Stream.of(watched, guarded, peaceful).flatMap(List::stream).distinct().count();
	}

	private void look() {
		List<Area> areas = List.copyOf(watched);
		List<Player> players = platform.players();
		if (!restricted.isEmpty()) players.forEach(this::sendBack);
		// Out goes first, so that what the next area does to a player stays.
		for (Area area : areas) players.forEach(area::lookWhoLeft);
		for (Area area : areas) players.forEach(area::lookWhoEntered);
	}

	/** Whoever is somewhere they can't be goes back to where they were before. */
	private void sendBack(Player player) {
		Location here = player.getLocation();
		Area wrong = refusing(player, here);
		if (wrong == null) {
			lastPlaces.put(player, here);
			return;
		}
		Location spawn = player.getWorld().getSpawnLocation();
		for (Location back : List.of(lastPlaces.getOrDefault(player, spawn), spawn)) {
			if (refusing(player, back) != null) continue;
			back.setYaw(here.getYaw());
			back.setPitch(here.getPitch());
			player.teleport(back);
			if (!wrong.refusal().isEmpty()) Script.actionBar(player, wrong.refusal());
			return;
		}
	}

	/** The area that this player can't be in, or null when it's a good place. */
	private Area refusing(Player player, Location place) {
		return restricted.stream().filter(area -> area.refuses(player, place)).findFirst().orElse(null);
	}

	void calm(Area area) {
		if (!peaceful.contains(area)) peaceful.add(area);
		if (calms) return;
		calms = true;
		script.listen(EntityDamageEvent.class, EventPriority.LOWEST, event -> {
			if (!(event.getEntity() instanceof Player player) || event.getCause() == DamageCause.VOID || event.getCause() == DamageCause.KILL) return;
			Player attacker = event instanceof EntityDamageByEntityEvent by ? player(by.getDamager()) : null;
			if (isPeaceful(player) || isPeaceful(attacker)) event.setCancelled(true);
		});
		script.listen(FoodLevelChangeEvent.class, EventPriority.LOWEST, event -> {
			if (event.getFoodLevel() < event.getEntity().getFoodLevel() && isPeaceful(event.getEntity())) event.setCancelled(true);
		});
		script.listen(EntityTargetEvent.class, EventPriority.LOWEST, event -> {
			if (event.getTarget() instanceof Player player && isPeaceful(player)) event.setCancelled(true);
		});
		script.listen(CreatureSpawnEvent.class, EventPriority.LOWEST, event -> {
			boolean isAskedFor = switch (event.getSpawnReason()) {
				case COMMAND, CUSTOM, SPAWNER_EGG -> true;
				default -> false;
			};
			if (event.getEntity() instanceof Enemy && !isAskedFor && isPeaceful(event.getEntity())) event.setCancelled(true);
		});
	}

	/** @param who may be null */
	private boolean isPeaceful(Entity who) {
		return who != null && peaceful.stream().anyMatch(area -> area.contains(who));
	}

	void guard(Area area) {
		if (!guarded.contains(area)) guarded.add(area);
		if (guards) return;
		guards = true;
		guard(BlockBreakEvent.class, BlockBreakEvent::getBlock, BlockBreakEvent::getPlayer);
		guard(BlockPlaceEvent.class, BlockPlaceEvent::getBlock, BlockPlaceEvent::getPlayer);
		guard(PlayerBucketEmptyEvent.class, PlayerBucketEmptyEvent::getBlock, PlayerBucketEmptyEvent::getPlayer);
		guard(PlayerBucketFillEvent.class, PlayerBucketFillEvent::getBlock, PlayerBucketFillEvent::getPlayer);
		guard(BlockFertilizeEvent.class, BlockFertilizeEvent::getBlock, BlockFertilizeEvent::getPlayer);
		guard(PlayerOpenSignEvent.class, event -> event.getSign().getBlock(), PlayerOpenSignEvent::getPlayer);
		guard(PlayerFlowerPotManipulateEvent.class, PlayerFlowerPotManipulateEvent::getFlowerpot, PlayerFlowerPotManipulateEvent::getPlayer);
		// Jumping on fields and turtle eggs. Pressure plates still work.
		guard(PlayerInteractEvent.class, event -> event.getAction() == Action.PHYSICAL && isFragile(event.getClickedBlock())
				? event.getClickedBlock() : null, PlayerInteractEvent::getPlayer);
		guard(EntityChangeBlockEvent.class, event -> event.getEntity() instanceof FallingBlock ? null : event.getBlock(),
				event -> player(event.getEntity()));
		guard(BlockBurnEvent.class, BlockBurnEvent::getBlock, _ -> null);
		guard(BlockIgniteEvent.class, BlockIgniteEvent::getBlock, BlockIgniteEvent::getPlayer);
		guard(BlockFromToEvent.class, event -> isGuarded(event.getBlock()) ? null : event.getToBlock(), _ -> null);

		guard(HangingPlaceEvent.class, event -> block(event.getEntity()), HangingPlaceEvent::getPlayer);
		guard(HangingBreakEvent.class, event -> block(event.getEntity()),
				event -> event instanceof HangingBreakByEntityEvent by ? player(by.getRemover()) : null);
		guard(PlayerArmorStandManipulateEvent.class, event -> block(event.getRightClicked()), PlayerArmorStandManipulateEvent::getPlayer);
		guard(PlayerInteractEntityEvent.class, event -> event.getRightClicked() instanceof ItemFrame frame ? block(frame) : null,
				PlayerInteractEntityEvent::getPlayer);
		guard(EntityDamageByEntityEvent.class, event -> event.getEntity() instanceof ItemFrame || event.getEntity() instanceof ArmorStand
				? block(event.getEntity()) : null, event -> player(event.getDamager()));

		script.listen(EntityExplodeEvent.class, EventPriority.LOWEST, event -> event.blockList().removeIf(this::isGuarded));
		script.listen(BlockExplodeEvent.class, EventPriority.LOWEST, event -> event.blockList().removeIf(this::isGuarded));
		script.listen(BlockPistonExtendEvent.class, EventPriority.LOWEST, event -> {
			if (reachesIn(event.getBlock(), event.getBlocks(), event.getDirection())) event.setCancelled(true);
		});
		script.listen(BlockPistonRetractEvent.class, EventPriority.LOWEST, event -> {
			if (reachesIn(event.getBlock(), event.getBlocks(), event.getDirection())) event.setCancelled(true);
		});
	}

	/**
	 * First of all, so that other code sees that it's cancelled, and can allow it again.
	 *
	 * @param where the block that would change, or null when it's fine
	 * @param who null when it's not a player
	 */
	private <E extends Event & Cancellable> void guard(Class<E> type, Function<E, Block> where, Function<E, Player> who) {
		script.listen(type, EventPriority.LOWEST, event -> {
			Block block = where.apply(event);
			if (block == null) return;
			for (Area area : guarded) {
				if (area.contains(block) && !area.lets(who.apply(event))) event.setCancelled(true);
			}
		});
	}

	private boolean isGuarded(Block block) {
		return guarded.stream().anyMatch(area -> area.contains(block));
	}

	/** A piston in the area can do what it wants. */
	private boolean reachesIn(Block piston, List<Block> moved, BlockFace direction) {
		return !isGuarded(piston) && Stream.concat(Stream.of(piston.getRelative(direction)),
				moved.stream().flatMap(block -> Stream.of(block, block.getRelative(direction)))).anyMatch(this::isGuarded);
	}

	private static boolean isFragile(Block block) {
		return switch (block.getType()) {
			case FARMLAND, TURTLE_EGG, SNIFFER_EGG -> true;
			default -> false;
		};
	}

	private static Block block(Entity entity) {
		return entity.getLocation().getBlock();
	}

	/** Who did it, also when it was with an arrow. Null when it wasn't a player. */
	private static Player player(Entity entity) {
		if (entity instanceof Projectile shot && shot.getShooter() instanceof Player shooter) return shooter;
		return entity instanceof Player player ? player : null;
	}
}
