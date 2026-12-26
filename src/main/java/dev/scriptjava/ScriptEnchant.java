package dev.scriptjava;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Your own enchantment. Chain what it does: {@code customEnchant("lightning", "Lightning", 3).onHit((player, target, level)
 * -> ...)}. It's a line in the description of an item, and a mark that players can't see, so it's still there after a
 * restart.
 */
public final class ScriptEnchant {
	/** Of all scripts. */
	static final Marks<ScriptEnchant> ALL = new Marks<>("enchant");
	static final int MOST_LEVELS = 255;
	/** Hidden in the lines in descriptions, to find them again. */
	private static final String LINE = Marks.NAMESPACE + ":enchant/";
	private static final String[] ROMAN = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
	private static final int[] ROMAN_VALUES = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};

	final ScriptRuntime script;
	final String name;
	private final String title;
	final int levels;
	/** Any item when it's empty. */
	private final List<Predicate<Material>> allowed = new ArrayList<>();
	/** How often an enchanting table gives it, 0 for never. */
	double tablePercent;
	/** While its code runs. When that breaks a block or hits something, it doesn't run again. */
	private boolean busy;

	/** Null for what it doesn't do. */
	PlayerThreeThingsCallback<LivingEntity, Integer, EntityDamageByEntityEvent> hit;
	PlayerThreeThingsCallback<LivingEntity, Integer, EntityDeathEvent> kill;
	PlayerThreeThingsCallback<Block, Integer, BlockBreakEvent> breakBlock;
	PlayerThreeThingsCallback<Projectile, Integer, ProjectileHitEvent> land;
	PlayerTwoThingsCallback<Integer, PlayerInteractEvent> rightClick;
	PlayerTwoThingsCallback<Integer, EntityDamageEvent> hurt;

	ScriptEnchant(ScriptRuntime script, String name, String title, int levels) {
		if (levels < 1 || levels > MOST_LEVELS) throw new IllegalArgumentException("An enchantment has 1 to " + MOST_LEVELS + " levels, not " + levels + ".");
		this.script = script;
		this.name = Marks.name(name, "an enchantment", "lightning");
		this.title = title;
		this.levels = levels;
	}

	/**
	 * Puts it on an item, and gives that item back: {@code lightning.add(player.getInventory().getItemInMainHand(), 2)}. When
	 * it's there already, it gets this level.
	 */
	public ItemStack add(ItemStack item, int level) {
		if (item == null || item.isEmpty()) {
			throw new IllegalArgumentException("Air can't have an enchantment. Look first if there is an item: if (!item.isEmpty()) ...");
		}
		if (level < 1 || level > MOST_LEVELS) throw new IllegalArgumentException("Level " + level + " doesn't exist, only 1 to " + MOST_LEVELS + ".");
		write(item, level);
		return item;
	}

	/** Takes it off an item, and gives that item back. */
	public ItemStack remove(ItemStack item) {
		if (level(item) > 0) write(item, 0);
		return item;
	}

	/** Which level an item has. 0 when it doesn't have it: {@code if (lightning.level(item) > 0) ...}. */
	public int level(ItemStack item) {
		return item == null || item.isEmpty() ? 0 : EnchantLevels.of(item.getPersistentDataContainer()).getOrDefault(name, 0);
	}

	/** The highest level on what a player holds and wears, or 0. */
	public int level(Player player) {
		return script.platform().itemsInUse(player).stream().mapToInt(this::level).max().orElse(0);
	}

	/** An enchanted book with it. Players can put it on an item in an anvil. */
	public ItemStack book(int level) {
		return add(ItemStack.of(Material.ENCHANTED_BOOK), level);
	}

	/** Which items can get it in an anvil or an enchanting table: {@code .onlyFor(Tag.ITEMS_SWORDS, Tag.ITEMS_AXES)}. */
	@SafeVarargs
	public final ScriptEnchant onlyFor(Tag<Material>... kinds) {
		for (Tag<Material> kind : kinds) allowed.add(kind::isTagged);
		return this;
	}

	/** The same with single items: {@code .onlyFor(Material.BOW, Material.CROSSBOW)}. */
	public ScriptEnchant onlyFor(Material... materials) {
		allowed.add(List.of(materials)::contains);
		return this;
	}

	boolean fits(ItemStack item) {
		Material type = item.getType();
		return allowed.isEmpty() || type == Material.ENCHANTED_BOOK || allowed.stream().anyMatch(kind -> kind.test(type));
	}

	/**
	 * Lets players also get it in an enchanting table, next to what they get anyway: with 10, that happens one of ten times.
	 * The lowest button there gives the highest levels.
	 */
	public ScriptEnchant inTable(double percent) {
		tablePercent = percent;
		return this;
	}

	/** Runs when a player hits a mob or another player with it, also with an arrow: {@code (player, target, level) -> ...}. */
	public ScriptEnchant onHit(PlayerTwoThingsCallback<LivingEntity, Integer> code) {
		return onHit((player, target, level, _) -> code.run(player, target, level));
	}

	/** Like the other one, and it can change the damage: {@code (player, target, level, event) -> event.setDamage(...)}. */
	public ScriptEnchant onHit(PlayerThreeThingsCallback<LivingEntity, Integer, EntityDamageByEntityEvent> code) {
		hit = code;
		return this;
	}

	/** Runs when a player kills a mob or another player with it: {@code (player, target, level) -> player.heal(level)}. */
	public ScriptEnchant onKill(PlayerTwoThingsCallback<LivingEntity, Integer> code) {
		return onKill((player, target, level, _) -> code.run(player, target, level));
	}

	/** Like the other one, and it can change what drops: {@code event.getDrops()}. */
	public ScriptEnchant onKill(PlayerThreeThingsCallback<LivingEntity, Integer, EntityDeathEvent> code) {
		kill = code;
		return this;
	}

	/** Runs when a player breaks a block with it: {@code (player, block, level) -> ...}. Blocks that the code breaks don't count. */
	public ScriptEnchant onBreak(PlayerTwoThingsCallback<Block, Integer> code) {
		return onBreak((player, block, level, _) -> code.run(player, block, level));
	}

	/** Like the other one, for code that wants to know more: {@code (player, block, level, event) -> event.setDropItems(false)}. */
	public ScriptEnchant onBreak(PlayerThreeThingsCallback<Block, Integer, BlockBreakEvent> code) {
		breakBlock = code;
		return this;
	}

	/** Runs when an arrow from a bow with it hits something, or a trident with it: {@code (player, arrow, level) -> ...}. */
	public ScriptEnchant onLand(PlayerTwoThingsCallback<Projectile, Integer> code) {
		return onLand((player, shot, level, _) -> code.run(player, shot, level));
	}

	/** Like the other one, for code that wants to know what it hit: {@code event.getHitEntity()}. */
	public ScriptEnchant onLand(PlayerThreeThingsCallback<Projectile, Integer, ProjectileHitEvent> code) {
		land = code;
		return this;
	}

	/** Runs when a player right clicks with it: {@code (player, level) -> ...}. The item still does what it always does. */
	public ScriptEnchant onRightClick(PlayerThingCallback<Integer> code) {
		return onRightClick((player, level, _) -> code.run(player, level));
	}

	/** Like the other one, for code that wants to know more: {@code (player, level, event) -> ... event.getClickedBlock() ...}. */
	public ScriptEnchant onRightClick(PlayerTwoThingsCallback<Integer, PlayerInteractEvent> code) {
		rightClick = code;
		return this;
	}

	/** Runs when something hurts a player who wears or holds it: {@code (player, level) -> ...}. */
	public ScriptEnchant onHurt(PlayerThingCallback<Integer> code) {
		return onHurt((player, level, _) -> code.run(player, level));
	}

	/** Like the other one, and it can change the damage: {@code (player, level, event) -> event.setCancelled(chance(5 * level))}. */
	public ScriptEnchant onHurt(PlayerTwoThingsCallback<Integer, EntityDamageEvent> code) {
		hurt = code;
		return this;
	}

	/** Runs again and again for everyone who wears or holds it: {@code .every(seconds(1), (player, level) -> ...)}. */
	public ScriptEnchant every(long ticks, PlayerThingCallback<Integer> code) {
		script.every(name, ticks, _ -> {
			for (Player player : script.platform().players()) {
				int level = level(player);
				if (level > 0) script.run(name, () -> code.run(player, level));
			}
		});
		return this;
	}

	/** Runs some of its code. */
	void run(TaskCallback code) {
		if (busy) return;
		busy = true;
		script.run(name, code);
		busy = false;
	}

	/** Like "Lightning II". */
	Component title(int level) {
		return Script.text(levels == 1 && level == 1 ? title : title + " " + roman(level));
	}

	/** @param level 0 takes it off */
	private void write(ItemStack item, int level) {
		Map<String, Integer> levels = EnchantLevels.of(item.getPersistentDataContainer());
		if (level > 0) levels.put(name, level);
		else levels.remove(name);
		item.editPersistentDataContainer(data -> EnchantLevels.put(data, levels));

		List<Component> lines = new ArrayList<>(Objects.requireNonNullElse(item.lore(), List.of()));
		List<String> names = lines.stream().map(ScriptEnchant::nameIn).toList();
		int place = names.indexOf(name);
		if (place >= 0) lines.remove(place);
		// The ones of enchantments go first, like Minecraft's own.
		else place = (int) names.stream().takeWhile(Objects::nonNull).count();
		if (level > 0) lines.add(place, line(level));
		item.lore(lines.isEmpty() ? null : lines);

		item.editMeta(meta -> {
			if (levels.isEmpty()) meta.setEnchantmentGlintOverride(null);
			else if (!meta.hasEnchantmentGlintOverride()) meta.setEnchantmentGlintOverride(true);
		});
	}

	private Component line(int level) {
		return Component.text().color(NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false).insertion(LINE + name).append(title(level)).build();
	}

	/** Which enchantment a line in a description is about, or null. */
	private static String nameIn(Component line) {
		String mark = line.insertion();
		return mark != null && mark.startsWith(LINE) ? mark.substring(LINE.length()) : null;
	}

	private static String roman(int number) {
		StringBuilder text = new StringBuilder();
		int left = number;
		for (int i = 0; i < ROMAN.length; i++) {
			for (; left >= ROMAN_VALUES[i]; left -= ROMAN_VALUES[i]) text.append(ROMAN[i]);
		}
		return text.toString();
	}
}
