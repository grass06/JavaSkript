package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.GrindstoneInventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Enchantments that scripts made up. */
class EnchantTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	private final Player player = steve.player();
	private final FakeItem sword = item("sword", Material.DIAMOND_SWORD);
	private ScriptEnchant fire;
	private ScriptEnchant ice;

	@BeforeEach
	void startWithTwo() throws Throwable {
		start(script -> {
			fire = script.customEnchant("Fire", "Fire", 3);
			ice = script.customEnchant("ice", "<aqua>Ice", 1);
		});
		steve.hand = sword;
		platform.online.addAll(List.of(player, alex.player()));
	}

	@AfterEach
	void close() {
		runtime.close();
	}

	private static FakeItem item(String name, Material type) {
		FakeItem item = new FakeItem(name);
		item.type = type;
		return item;
	}

	private static List<String> lore(ItemStack item) {
		return item.lore() == null ? List.of() : item.lore().stream().map(FakeSender::plain).toList();
	}

	@Test
	void itemsKeepTheirLevels() {
		assertEquals(0, fire.level(sword));
		sword.lore(List.of(Component.text("Old and sharp")));
		assertSame(sword, fire.add(sword, 2));
		ice.add(sword, 1);
		assertEquals(List.of("Fire II", "Ice", "Old and sharp"), lore(sword));
		assertEquals(NamedTextColor.GRAY, sword.lore().getFirst().color());
		assertEquals(TextDecoration.State.FALSE, sword.lore().getFirst().decoration(TextDecoration.ITALIC));
		fire.add(sword, 14);
		assertEquals(List.of(14, 1), List.of(fire.level(sword), ice.level(sword)));
		assertEquals(List.of("Fire XIV", "Ice", "Old and sharp"), lore(sword));
		assertSame(sword, fire.remove(sword));
		fire.remove(sword);
		assertEquals(List.of(0, 1), List.of(fire.level(sword), ice.level(sword)));
		assertEquals(List.of("Ice", "Old and sharp"), lore(sword));
		sword.lore(List.of(Component.text("New"), sword.lore().getFirst()));
		ice.add(sword, 2);
		assertEquals(List.of("New", "Ice II"), lore(sword));
		sword.lore(null);
		ice.remove(sword);
		assertNull(sword.lore());
		assertTrue(sword.getPersistentDataContainer().isEmpty());
		assertEquals(0, fire.level((ItemStack) null));
	}

	@Test
	void whatSomeoneHoldsAndWearsCounts() {
		assertEquals(0, fire.level(player));
		fire.add(sword, 1);
		assertEquals(1, fire.level(player));
		steve.armor.addAll(List.of(new FakeItem("boots"), fire.add(new FakeItem("helmet"), 3)));
		assertEquals(3, fire.level(player));
		assertEquals(0, ice.level(player));
	}

	/** Someone in creative mode can write anything in an item. */
	@Test
	void strangeDataIsIgnored() {
		NamespacedKey key = new NamespacedKey("script.java", "enchants");
		sword.getPersistentDataContainer().set(key, PersistentDataType.STRING, "fire x ice 1 gone 4 fire");
		assertEquals(0, fire.level(sword));
		assertEquals(1, ice.level(sword));
		fire.add(sword, 2);
		assertEquals("ice 1 gone 4 fire 2", sword.getPersistentDataContainer().get(key, PersistentDataType.STRING));
	}

	private EntityDamageByEntityEvent hit(Entity attacker, Entity target, DamageCause cause) {
		EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(attacker, target, cause, null,
				new HashMap<>(Map.of(DamageModifier.BASE, 1.0)), new HashMap<>(Map.of(DamageModifier.BASE, _ -> -0.0)), false);
		platform.fire(event);
		return event;
	}

	@Test
	void hitsRunCode() {
		fire.add(sword, 2);
		fire.onHit((who, target, level) -> {
			heard.add(who.getName() + " hit " + ((Player) target).getName() + " with " + level);
			// What the code does isn't another hit.
			hit(player, alex.player(), DamageCause.ENTITY_ATTACK);
		});
		hit(player, alex.player(), DamageCause.ENTITY_ATTACK);
		hit(player, alex.player(), DamageCause.THORNS);
		hit(player, alex.player(), DamageCause.ENTITY_SWEEP_ATTACK);
		hit(alex.player(), alex.player(), DamageCause.ENTITY_ATTACK);
		assertEquals(List.of("Steve hit Alex with 2"), heard);
		fire.onHit((who, target, level, event) -> event.setDamage(10 * level));
		assertEquals(20, hit(player, alex.player(), DamageCause.ENTITY_ATTACK).getDamage());

		// When one says no, the next ones have nothing to do.
		fire.onHit((who, target, level, event) -> event.setCancelled(true));
		ice.add(sword, 1);
		ice.onHit((who, target, level) -> heard.add("ice"));
		hit(player, alex.player(), DamageCause.ENTITY_ATTACK);
		assertEquals(1, heard.size());
		fire.remove(sword);
		hit(player, alex.player(), DamageCause.ENTITY_ATTACK);
		assertEquals("ice", heard.getLast());
	}

	@Test
	void arrowsHaveTheEnchantmentsOfTheBow() {
		fire.add(sword, 2);
		fire.onHit((who, target, level) -> heard.add("hit " + level)).onLand((who, arrow, level) -> heard.add(arrow + " landed " + level));
		Projectile arrow = projectile("arrow", player);
		Projectile trident = projectile("trident", player);
		Projectile other = projectile("other", player);
		platform.fire(new EntityShootBowEvent(player, sword, null, arrow, EquipmentSlot.HAND, 1, true));
		platform.fire(new PlayerLaunchProjectileEvent(player, sword, trident));
		platform.fire(new EntityShootBowEvent(player, new FakeItem("bow"), null, other, EquipmentSlot.HAND, 1, true));
		// What they hold later doesn't matter.
		steve.hand = new FakeItem("bread");
		for (Projectile shot : List.of(arrow, trident, other)) {
			hit(shot, alex.player(), DamageCause.PROJECTILE);
			platform.fire(new ProjectileHitEvent(shot, null, null, BlockFace.UP));
		}
		assertEquals(List.of("hit 2", "arrow landed 2", "hit 2", "trident landed 2"), heard);
		fire.onLand((who, shot, level, event) -> event.setCancelled(true));
		ProjectileHitEvent event = new ProjectileHitEvent(arrow, null, null, BlockFace.UP);
		platform.fire(event);
		assertTrue(event.isCancelled());
	}

	private EntityDeathEvent kill(Player killer, Entity with) {
		LivingEntity cow = FakeWorld.proxy(LivingEntity.class, (_, method, _) -> switch (method.getName()) {
			case "getKiller" -> killer;
			case "toString" -> "cow";
			default -> throw new UnsupportedOperationException(method.toString());
		});
		DamageSource source = FakeWorld.proxy(DamageSource.class, (_, method, _) -> {
			if (method.getName().equals("getDirectEntity")) return with;
			throw new UnsupportedOperationException(method.toString());
		});
		EntityDeathEvent event = new EntityDeathEvent(cow, source, new ArrayList<>(), 5);
		platform.fire(event);
		return event;
	}

	@Test
	void killsRunCode() {
		fire.add(sword, 3);
		fire.onKill((who, target, level) -> heard.add(who.getName() + " killed " + target + " with " + level));
		kill(player, player);
		kill(null, null);
		kill(alex.player(), alex.player());
		// It hit with the arrow of another bow.
		kill(player, projectile("arrow", player));
		assertEquals(List.of("Steve killed cow with 3"), heard);
		fire.onKill((who, target, level, event) -> event.getDrops().add(new FakeItem("head")));
		assertEquals("[head]", kill(player, player).getDrops().toString());
	}

	@Test
	void breakingBlocksRunsCode() {
		fire.add(sword, 1);
		Block block = FakeWorld.proxy(Block.class, (_, _, _) -> "stone");
		fire.onBreak((who, broken, level) -> {
			heard.add(broken + " " + level);
			platform.fire(new BlockBreakEvent(block, who));
		});
		platform.fire(new BlockBreakEvent(block, player));
		BlockBreakEvent refused = new BlockBreakEvent(block, player);
		refused.setCancelled(true);
		platform.fire(refused);
		platform.fire(new BlockBreakEvent(block, alex.player()));
		assertEquals(List.of("stone 1"), heard);
		fire.onBreak((who, broken, level, event) -> event.setDropItems(false));
		BlockBreakEvent event = new BlockBreakEvent(block, player);
		platform.fire(event);
		assertFalse(event.isDropItems());
	}

	private PlayerInteractEvent click(Action action, ItemStack item, EquipmentSlot hand) {
		PlayerInteractEvent event = new PlayerInteractEvent(player, action, item, null, BlockFace.UP, hand);
		platform.fire(event);
		return event;
	}

	/** The item still does what it always does. */
	@Test
	void rightClicksRunCode() {
		fire.add(sword, 2);
		fire.onRightClick((who, level) -> heard.add(who.getName() + " " + level));
		click(Action.LEFT_CLICK_AIR, sword, EquipmentSlot.HAND);
		click(Action.RIGHT_CLICK_AIR, null, EquipmentSlot.HAND);
		assertSame(PlayerInteractEvent.Result.DEFAULT, click(Action.RIGHT_CLICK_AIR, sword, EquipmentSlot.OFF_HAND).useItemInHand());
		assertEquals(List.of("Steve 2"), heard);
		fire.onRightClick((who, level, event) -> event.setCancelled(true));
		assertSame(PlayerInteractEvent.Result.DENY, click(Action.RIGHT_CLICK_AIR, sword, EquipmentSlot.HAND).useItemInHand());
	}

	@Test
	void whoWearsItCanBeSafe() {
		steve.armor.addAll(List.of(fire.add(new FakeItem("boots"), 1), fire.add(new FakeItem("helmet"), 3), ice.add(new FakeItem("shirt"), 1)));
		fire.onHurt((who, level) -> heard.add(who.getName() + " " + level));
		ice.onHurt((who, level, event) -> event.setDamage(0));
		assertEquals(0, hit(alex.player(), player, DamageCause.ENTITY_ATTACK).getDamage());
		assertEquals(1, hit(player, alex.player(), DamageCause.ENTITY_ATTACK).getDamage());
		assertEquals(List.of("Steve 3"), heard);
	}

	@Test
	void itWorksAsLongAsSomeoneWearsIt() {
		steve.armor.add(fire.add(new FakeItem("boots"), 2));
		fire.every(20, (who, level) -> heard.add(who.getName() + " " + level));
		platform.tick(40);
		assertEquals(List.of("Steve 2", "Steve 2"), heard);
		steve.armor.clear();
		platform.tick(40);
		assertEquals(2, heard.size());
	}

	private EnchantItemEvent enchant(ItemStack item, int button) {
		InventoryView view = FakeWorld.proxy(InventoryView.class, (_, method, _) -> null);
		EnchantItemEvent event = new EnchantItemEvent(player, view, null, item, 30, Map.of(), null, 1, button);
		platform.fire(event);
		return event;
	}

	@SuppressWarnings("unchecked")
	private static Tag<Material> tag(Material... materials) {
		return FakeWorld.proxy(Tag.class, (_, method, args) -> {
			if (method.getName().equals("isTagged")) return List.of(materials).contains(args[0]);
			throw new UnsupportedOperationException(method.toString());
		});
	}

	@Test
	void enchantingTablesGiveThem() {
		fire.onlyFor(tag(Material.DIAMOND_SWORD, Material.IRON_SWORD), tag(Material.DIAMOND_AXE)).inTable(100);
		for (int i = 0; i < 50; i++) {
			heard.add("" + fire.level(enchant(item("sword", Material.IRON_SWORD), 0).getItem()));
		}
		assertEquals(50, heard.stream().filter("1"::equals).count());
		heard.clear();
		for (int i = 0; i < 200; i++) heard.add("" + fire.level(enchant(item("axe", Material.DIAMOND_AXE), 2).getItem()));
		assertEquals(List.of("1", "2", "3"), heard.stream().distinct().sorted().toList());
		assertTrue(fire.level(enchant(item("book", Material.BOOK), 1).getItem()) > 0);
		assertEquals(0, fire.level(enchant(item("bow", Material.BOW), 2).getItem()));
		assertEquals(0, ice.level(enchant(item("sword", Material.IRON_SWORD), 2).getItem()));
	}

	/** An anvil with two items in it, and what it says without script.java. */
	private final class Anvil {
		private final ItemStack first;
		private final ItemStack second;
		private ItemStack result;
		private int cost;
		private int itemCost;

		Anvil(ItemStack first, ItemStack second, ItemStack result, int cost) {
			this.first = first;
			this.second = second;
			this.result = result;
			this.cost = cost;
			AnvilInventory inventory = FakeWorld.proxy(AnvilInventory.class, (_, method, _) -> switch (method.getName()) {
				case "getFirstItem" -> first;
				case "getSecondItem" -> second;
				default -> throw new UnsupportedOperationException(method.toString());
			});
			PrepareAnvilEvent event = new PrepareAnvilEvent(FakeWorld.proxy(AnvilView.class, (_, method, args) -> switch (method.getName()) {
				case "getTopInventory" -> inventory;
				case "getRepairCost" -> this.cost;
				case "getRepairItemCountCost" -> itemCost;
				case "setRepairCost" -> this.cost = (int) args[0];
				case "setRepairItemCountCost" -> itemCost = (int) args[0];
				default -> throw new UnsupportedOperationException(method.toString());
			}), result);
			platform.fire(event);
			this.result = event.getResult();
		}

		@Override
		public String toString() {
			return result + " fire " + fire.level(result) + " ice " + ice.level(result) + " for " + cost + ", " + itemCost;
		}
	}

	private static ItemStack book() {
		return item("book", Material.ENCHANTED_BOOK);
	}

	@Test
	void anvilsPutBooksOnItems() {
		fire.onlyFor(Material.DIAMOND_SWORD);
		assertEquals("sword fire 2 ice 0 for 4, 1", new Anvil(sword, fire.add(book(), 2), null, 0).toString());
		assertEquals("sword fire 2 ice 1 for 6, 1", new Anvil(sword, ice.add(fire.add(book(), 2), 1), null, 0).toString());
		assertEquals(0, fire.level(sword));
		// Two of the same level are one more, but there's a highest one.
		fire.add(sword, 2);
		assertEquals("sword fire 3 ice 0 for 6, 1", new Anvil(sword, fire.add(book(), 2), null, 0).toString());
		assertEquals("null fire 0 ice 0 for 0, 0", new Anvil(sword, fire.add(book(), 1), null, 0).toString());
		assertEquals("null fire 0 ice 0 for 0, 0", new Anvil(fire.add(sword, 3), fire.add(book(), 3), null, 0).toString());
		assertEquals("sword fire 5 ice 0 for 10, 1", new Anvil(sword, fire.add(book(), 5), null, 0).toString());
		assertEquals("book fire 2 ice 0 for 4, 1", new Anvil(fire.add(book(), 1), fire.add(book(), 1), null, 0).toString());
	}

	@Test
	void anvilsKeepWhatTheyDoAnyway() {
		fire.add(sword, 1);
		FakeItem other = item("other", Material.DIAMOND_SWORD);
		FakeItem repaired = sword.clone();
		// It gets repaired and named too.
		assertEquals("sword fire 3 ice 0 for 9, 1", new Anvil(sword, fire.add(other, 3), repaired.clone(), 3).toString());
		assertEquals("sword fire 1 ice 0 for 3, 0", new Anvil(sword, item("plain", Material.DIAMOND_SWORD), repaired.clone(), 3).toString());
		// Too expensive.
		assertEquals("null fire 0 ice 0 for 40, 0", new Anvil(sword, fire.add(other, 3), null, 40).toString());
		assertEquals("null fire 0 ice 0 for 0, 0", new Anvil(sword, fire.add(item("diamond", Material.DIAMOND), 2), null, 0).toString());
		assertEquals("null fire 0 ice 0 for 0, 0", new Anvil(sword, null, null, 0).toString());
		assertEquals("null fire 0 ice 0 for 0, 0", new Anvil(new FakeItem("stick", 5), fire.add(book(), 1), null, 0).toString());
		ice.onlyFor(Material.BOW);
		assertEquals("null fire 0 ice 0 for 0, 0", new Anvil(sword, ice.add(book(), 1), null, 0).toString());
	}

	private String grind(ItemStack upper, ItemStack lower, ItemStack result) {
		GrindstoneInventory inventory = FakeWorld.proxy(GrindstoneInventory.class, (_, method, _) -> switch (method.getName()) {
			case "getUpperItem" -> upper;
			case "getLowerItem" -> lower;
			default -> throw new UnsupportedOperationException(method.toString());
		});
		PrepareGrindstoneEvent event = new PrepareGrindstoneEvent(FakeWorld.proxy(InventoryView.class, (_, _, _) -> inventory), result);
		platform.fire(event);
		return event.getResult() == null ? "nothing" : event.getResult() + " " + lore(event.getResult());
	}

	@Test
	void grindstonesTakeThemOff() {
		FakeItem plain = item("plain", Material.DIAMOND_SWORD);
		sword.lore(List.of(Component.text("Old")));
		ItemStack enchanted = ice.add(fire.add(sword.clone(), 2), 1);
		assertEquals("sword [Old]", grind(enchanted, null, null));
		assertEquals("sword [Old]", grind(null, enchanted, null));
		assertEquals("sword [Old]", grind(enchanted, plain, enchanted.clone()));
		assertEquals("nothing", grind(enchanted, new FakeItem("stone"), null));
		assertEquals("nothing", grind(plain, null, null));
		assertEquals("plain []", grind(plain, null, plain));
		assertEquals(2, fire.level(enchanted));
	}

	@Test
	void theyBelongToTheScriptThatRuns() throws Throwable {
		fire.add(sword, 1);
		fire.onRightClick((who, level) -> heard.add("first"));
		assertSame(fire, Script.customEnchant("FIRE"));
		assertEquals(List.of("fire", "ice"), runtime.parts().get("Enchantments"));
		ScriptRuntime other = runtime(null);
		start(other, script -> script.customEnchant("fire", "Fire", 1).onRightClick((who, level) -> heard.add("second")));
		click(Action.RIGHT_CLICK_AIR, sword, EquipmentSlot.HAND);
		other.close();
		click(Action.RIGHT_CLICK_AIR, sword, EquipmentSlot.HAND);
		runtime.close();
		click(Action.RIGHT_CLICK_AIR, sword, EquipmentSlot.HAND);
		assertEquals(List.of("second", "first"), heard);
		assertNull(Script.customEnchant("fire"));
	}

	@Test
	void mistakesAreExplained() {
		FakeItem air = new FakeItem("air") {
			@Override
			public boolean isEmpty() {
				return true;
			}
		};
		assertEquals("Air can't have an enchantment. Look first if there is an item: if (!item.isEmpty()) ...", problem(() -> fire.add(air, 1)));
		assertEquals("Level 0 doesn't exist, only 1 to 255.", problem(() -> fire.add(sword, 0)));
		assertEquals("An enchantment has 1 to 255 levels, not 0.", problem(() -> runtime.customEnchant("none", "None", 0)));
		assertEquals("'my fire' can't be the name of an enchantment. Use one word, like \"lightning\".",
				problem(() -> runtime.customEnchant("my fire", "Fire", 1)));
		assertSame(air, fire.remove(air));
	}

	private static String problem(Runnable code) {
		return assertThrows(IllegalArgumentException.class, code::run).getMessage();
	}

	private static Projectile projectile(String name, Player shooter) {
		FakeData data = new FakeData();
		return FakeWorld.proxy(Projectile.class, (_, method, _) -> switch (method.getName()) {
			case "toString" -> name;
			case "getPersistentDataContainer" -> data.container();
			case "getShooter" -> shooter;
			default -> throw new UnsupportedOperationException(method.toString());
		});
	}
}
