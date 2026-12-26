package dev.scriptjava;

import java.util.UUID;
import java.util.regex.Pattern;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.components.UseCooldownComponent;
import org.bukkit.persistence.PersistentDataHolder;

/**
 * An item that does something. Chain what: {@code customItem("wand", item(Material.STICK, "<gold>Wand")).onRightClick(player
 * -> ...).cooldown(seconds(3))}. It has a mark that players can't see or fake, so it also works after a restart, and with
 * another name.
 */
public final class ScriptItem {
	/** Of all scripts. */
	static final Marks<ScriptItem> ALL = new Marks<>("item");
	private static final Pattern NOT_IN_KEYS = Pattern.compile("[^a-z0-9._-]");

	final ScriptRuntime script;
	final String name;
	private final ItemStack item;
	/** In ticks, 0 for none. */
	private long cooldown;
	/** While its code runs. When that breaks a block or hits something, it doesn't run again. */
	private boolean busy;

	/** Null for what it doesn't do. */
	PlayerThingCallback<PlayerInteractEvent> rightClick;
	PlayerThingCallback<PlayerInteractEvent> leftClick;
	PlayerThingCallback<PlayerItemConsumeEvent> eat;
	PlayerThingCallback<Projectile> shoot;
	PlayerTwoThingsCallback<LivingEntity, EntityDamageByEntityEvent> hit;
	PlayerTwoThingsCallback<Block, BlockBreakEvent> breakBlock;
	PlayerTwoThingsCallback<Projectile, ProjectileHitEvent> land;

	ScriptItem(ScriptRuntime script, String name, ItemStack item) {
		this.script = script;
		this.name = Marks.name(name, "an item", "wand");
		if (item.isEmpty()) throw new IllegalArgumentException("Air can't be an item.");
		this.item = item.clone();
		this.item.editPersistentDataContainer(data -> ALL.mark(data, this.name));
	}

	/** @param item may be null. The answer is null when it's a normal one */
	static ScriptItem of(ItemStack item) {
		return item == null ? null : ALL.of(item.getPersistentDataContainer());
	}

	/** For what it shoots, to know where that came from when it lands. */
	void mark(PersistentDataHolder shot) {
		ALL.mark(shot.getPersistentDataContainer(), name);
	}

	/** A new one, to give to someone: {@code player.give(wand.item())}. */
	public ItemStack item() {
		ItemStack copy = item.clone();
		if (cooldown > 0) {
			copy.editMeta(meta -> {
				UseCooldownComponent shown = meta.getUseCooldown();
				shown.setCooldownSeconds(cooldown / 20f);
				shown.setCooldownGroup(cooldownGroup());
				meta.setUseCooldown(shown);
			});
		}
		return copy;
	}

	/** Some new ones: {@code player.give(coin.item(5))}. */
	public ItemStack item(int amount) {
		ItemStack items = item();
		items.setAmount(amount);
		return items;
	}

	/** Whether an item is one of these: {@code wand.is(player.getInventory().getItemInMainHand())}. */
	public boolean is(ItemStack item) {
		ScriptItem found = of(item);
		return found != null && found.name.equals(name);
	}

	/** Runs when a player right clicks with it. It doesn't do anything else then, so nobody can eat or place it. */
	public ScriptItem onRightClick(PlayerCallback code) {
		return onRightClick((player, _) -> code.run(player));
	}

	/** Like the other one, for code that wants to know more: {@code (player, event) -> ... event.getClickedBlock() ...}. */
	public ScriptItem onRightClick(PlayerThingCallback<PlayerInteractEvent> code) {
		rightClick = code;
		return this;
	}

	/** Runs when a player left clicks with it, in the air or on a block. It doesn't break the block then. */
	public ScriptItem onLeftClick(PlayerCallback code) {
		return onLeftClick((player, _) -> code.run(player));
	}

	/** Like the other one, for code that wants to know more: {@code (player, event) -> ... event.getClickedBlock() ...}. */
	public ScriptItem onLeftClick(PlayerThingCallback<PlayerInteractEvent> code) {
		leftClick = code;
		return this;
	}

	/** Runs when a player hits a mob or another player with it: {@code (player, target) -> target.setFireTicks(100)}. */
	public ScriptItem onHit(PlayerThingCallback<LivingEntity> code) {
		return onHit((player, target, _) -> code.run(player, target));
	}

	/** Like the other one, and it can change the damage: {@code (player, target, event) -> event.setDamage(20)}. */
	public ScriptItem onHit(PlayerTwoThingsCallback<LivingEntity, EntityDamageByEntityEvent> code) {
		hit = code;
		return this;
	}

	/** Runs when a player breaks a block with it. Blocks that the code breaks itself don't count. */
	public ScriptItem onBreak(PlayerThingCallback<Block> code) {
		return onBreak((player, block, _) -> code.run(player, block));
	}

	/** Like the other one, for code that wants to know more: {@code (player, block, event) -> event.setDropItems(false)}. */
	public ScriptItem onBreak(PlayerTwoThingsCallback<Block, BlockBreakEvent> code) {
		breakBlock = code;
		return this;
	}

	/** Runs when a player ate or drank it. */
	public ScriptItem onEat(PlayerCallback code) {
		return onEat((player, _) -> code.run(player));
	}

	/** Like the other one. With {@code event.setCancelled(true)} it isn't used up. */
	public ScriptItem onEat(PlayerThingCallback<PlayerItemConsumeEvent> code) {
		eat = code;
		return this;
	}

	/** Runs when a player shoots or throws something with it: a bow, a snowball, a trident. The code gets the arrow. */
	public ScriptItem onShoot(PlayerThingCallback<Projectile> code) {
		shoot = code;
		return this;
	}

	/** Runs when what a player shot with it hits something: {@code (player, arrow) -> ... arrow.getLocation() ...}. */
	public ScriptItem onLand(PlayerThingCallback<Projectile> code) {
		return onLand((player, shot, _) -> code.run(player, shot));
	}

	/** Like the other one, for code that wants to know what it hit: {@code event.getHitEntity()}. */
	public ScriptItem onLand(PlayerTwoThingsCallback<Projectile, ProjectileHitEvent> code) {
		land = code;
		return this;
	}

	/**
	 * Gives it its own look, with a picture or a 3D model from the folder plugins/script.java/pack: {@code texture("wand.png")}.
	 * See {@link Script#texture(ItemStack, String)}.
	 */
	public ScriptItem texture(String file) {
		Script.texture(item, file);
		return this;
	}

	/**
	 * Lets players wear it, like a hat with {@code EquipmentSlot.HEAD}. On the head they wear the item itself, and somewhere else
	 * only others see it when it has {@link #armor(String)} too.
	 */
	public ScriptItem wearable(EquipmentSlot slot) {
		script.platform().makeWearable(item, slot);
		return this;
	}

	/**
	 * Changes what someone looks like who wears it, with a picture from the folder plugins/script.java/pack: {@code
	 * armor("space_suit.png")}. The picture has 64 x 32 pixels, or twice as many and so on, and is painted like Minecraft's own
	 * armor.
	 */
	public ScriptItem armor(String file) {
		if (script.platform().setArmor(item, PackFolder.current.armor(file))) return this;
		throw new IllegalStateException("Nobody can wear a " + item.getType() + ". Take a piece of armor, or use .wearable(EquipmentSlot.CHEST) first.");
	}

	/** How long players have to wait until they can use it again. They see that on the item, like with an ender pearl. */
	public ScriptItem cooldown(long ticks) {
		cooldown = ticks;
		return this;
	}

	/** Lets a player use it again right away. In its own code it means that this time didn't count. */
	public void resetCooldown(Player player) {
		Cooldown.reset(cooldownName(), player.getUniqueId());
		if (player.isOnline()) player.setCooldown(cooldownGroup(), 0);
	}

	/** The game forgets it when someone leaves. */
	void showCooldown(Player player) {
		long left = Math.ceilDiv(Cooldown.left(cooldownName(), player.getUniqueId()), 50);
		if (left > 0) player.setCooldown(cooldownGroup(), Math.clamp(left, 0, Integer.MAX_VALUE));
	}

	/** Runs some of its code, unless the player still has to wait. */
	void use(Player player, TaskCallback code) {
		if (busy) return;
		if (cooldown <= 0) {
			run(code);
			return;
		}
		UUID id = player.getUniqueId();
		if (new Cooldown(cooldownName(), cooldown).startOrWait(id)) return;
		showCooldown(player);
		if (!run(code)) resetCooldown(player);
	}

	/** @return whether it ran without an error */
	boolean run(TaskCallback code) {
		busy = true;
		try {
			return script.run(name, code);
		} finally {
			busy = false;
		}
	}

	/** A command can have the same name. */
	private String cooldownName() {
		return "item " + name;
	}

	/** Without its own, all sticks would have to wait together. */
	private NamespacedKey cooldownGroup() {
		String clean = NOT_IN_KEYS.matcher(name).replaceAll(found -> "." + Integer.toHexString(found.group().charAt(0)));
		return new NamespacedKey(Marks.NAMESPACE, "item/" + clean);
	}
}
