package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import dev.scriptjava.internal.ScriptClassLoader;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Items that do something when players use them. */
class ItemTest extends RunningScriptTest {
	private static final String WAND = "script.java:item/wand";

	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	private final Player player = steve.player();
	private final Block block = fake(Block.class, "block");
	private ScriptItem wand;

	private void startWithWand() throws Throwable {
		start(script -> wand = script.customItem("Wand", new FakeItem("stick")));
		steve.hand = wand.item();
	}

	@AfterEach
	void close() {
		runtime.close();
	}

	private PlayerInteractEvent click(Action action, ItemStack item, EquipmentSlot hand) {
		PlayerInteractEvent event = new PlayerInteractEvent(player, action, item,
				action == Action.RIGHT_CLICK_BLOCK || action == Action.LEFT_CLICK_BLOCK ? block : null, BlockFace.UP, hand);
		platform.fire(event);
		return event;
	}

	private PlayerInteractEvent click(Action action) {
		return click(action, steve.hand, EquipmentSlot.HAND);
	}

	@Test
	void rightAndLeftClicksRunCode() throws Throwable {
		startWithWand();
		wand.onRightClick(who -> heard.add("right by " + who.getName())).onLeftClick((who, event) -> heard.add("left on " + event.getClickedBlock()));
		assertSame(Event.Result.DENY, click(Action.RIGHT_CLICK_AIR).useItemInHand());
		assertSame(Event.Result.DENY, click(Action.RIGHT_CLICK_BLOCK).useInteractedBlock());
		click(Action.LEFT_CLICK_AIR);
		click(Action.LEFT_CLICK_BLOCK);
		assertNotNull(click(Action.PHYSICAL).getItem());
		assertEquals(List.of("right by Steve", "right by Steve", "left on null", "left on block"), heard);
	}

	@Test
	void onlyThisItemAndTheseClicksCount() throws Throwable {
		startWithWand();
		wand.onRightClick(who -> heard.add("wand"));
		for (ItemStack other : new ItemStack[] {null, new FakeItem("stick")}) {
			assertSame(Event.Result.DEFAULT, click(Action.RIGHT_CLICK_BLOCK, other, EquipmentSlot.HAND).useItemInHand());
		}
		assertSame(Event.Result.DEFAULT, click(Action.LEFT_CLICK_BLOCK).useItemInHand());
		assertEquals(List.of(), heard);
		assertTrue(wand.is(steve.hand));
		assertTrue(wand.is(wand.item()));
		assertTrue(wand.is(wand.item(5)));
		assertEquals(5, wand.item(5).getAmount());
		assertEquals(1, wand.item().getAmount());
		assertFalse(wand.is(new FakeItem("stick")));
		assertFalse(wand.is(null));
	}

	@Test
	void othersCanSayNoFirst() throws Throwable {
		startWithWand();
		wand.onRightClick(who -> heard.add("wand"));
		runtime.listen(PlayerInteractEvent.class, EventPriority.NORMAL, event -> event.setCancelled(true));
		click(Action.RIGHT_CLICK_BLOCK);
		assertEquals(List.of(), heard);
	}

	@Test
	void oneClickUsesOneHand() throws Throwable {
		startWithWand();
		wand.onRightClick(who -> heard.add("wand"));
		steve.otherHand = wand.item();
		for (ItemStack other : List.of(steve.otherHand, new FakeItem("bread"))) {
			click(Action.RIGHT_CLICK_AIR);
			assertSame(Event.Result.DENY, click(Action.RIGHT_CLICK_AIR, other, EquipmentSlot.OFF_HAND).useItemInHand());
		}
		assertEquals(List.of("wand", "wand"), heard);
		steve.hand = new FakeItem("bread");
		click(Action.RIGHT_CLICK_AIR, steve.otherHand, EquipmentSlot.OFF_HAND);
		assertEquals(3, heard.size());
	}

	@Test
	void aCooldownShowsAndLasts() throws Throwable {
		startWithWand();
		wand.onRightClick(who -> heard.add("wand")).cooldown(60);
		click(Action.RIGHT_CLICK_AIR);
		assertSame(Event.Result.DENY, click(Action.RIGHT_CLICK_AIR).useItemInHand());
		assertEquals(List.of("wand"), heard);
		platform.tick(20);
		platform.fire(new PlayerJoinEvent(player, Component.empty()));
		platform.fire(new PlayerJoinEvent(alex.player(), Component.empty()));
		assertEquals(List.of("cooldown " + WAND + " 60", "cooldown " + WAND + " 40"), steve.shown);
		assertEquals(List.of(), alex.shown);
		platform.tick(40);
		click(Action.RIGHT_CLICK_AIR);
		assertEquals(2, heard.size());
		wand.resetCooldown(player);
		assertEquals("cooldown " + WAND + " 0", steve.shown.getLast());
		click(Action.RIGHT_CLICK_AIR);
		assertEquals(3, heard.size());
	}

	@Test
	void aUseThatFailsOrDoesNothingHasNoCooldown() throws Throwable {
		startWithWand();
		wand.cooldown(60).onRightClick(who -> Integer.parseInt("x"));
		click(Action.RIGHT_CLICK_AIR);
		assertTrue(platform.logged().getFirst().startsWith("Error in Test.java (wand): NumberFormatException"), platform.logged().toString());
		wand.onRightClick(who -> {
			heard.add("too far");
			wand.resetCooldown(who);
		});
		click(Action.RIGHT_CLICK_AIR);
		click(Action.RIGHT_CLICK_AIR);
		assertEquals(List.of("too far", "too far"), heard);
	}

	private EntityDamageByEntityEvent hit(DamageCause cause) {
		EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(player, alex.player(), cause, null,
				new HashMap<>(Map.of(DamageModifier.BASE, 1.0)), new HashMap<>(Map.of(DamageModifier.BASE, damage -> -0.0)), false);
		platform.fire(event);
		return event;
	}

	@Test
	void hitsRunCode() throws Throwable {
		startWithWand();
		wand.onHit((who, target) -> {
			heard.add(who.getName() + " hit " + ((Player) target).getName());
			// What the code does isn't another hit.
			hit(DamageCause.ENTITY_ATTACK);
		});
		hit(DamageCause.ENTITY_ATTACK);
		hit(DamageCause.THORNS);
		hit(DamageCause.ENTITY_SWEEP_ATTACK);
		assertEquals(List.of("Steve hit Alex"), heard);
		wand.onHit((who, target, event) -> event.setDamage(20));
		assertEquals(20, hit(DamageCause.ENTITY_ATTACK).getDamage());
		steve.hand = new FakeItem("stick");
		assertEquals(1, hit(DamageCause.ENTITY_ATTACK).getDamage());
	}

	@Test
	void breakingBlocksRunsCode() throws Throwable {
		startWithWand();
		wand.onBreak((who, broken) -> {
			heard.add(who.getName() + " broke " + broken);
			platform.fire(new BlockBreakEvent(fake(Block.class, "the next one"), who));
		});
		platform.fire(new BlockBreakEvent(block, player));
		BlockBreakEvent refused = new BlockBreakEvent(block, player);
		refused.setCancelled(true);
		platform.fire(refused);
		assertEquals(List.of("Steve broke block"), heard);
		wand.onBreak((who, broken, event) -> event.setDropItems(false));
		BlockBreakEvent event = new BlockBreakEvent(block, player);
		platform.fire(event);
		assertFalse(event.isDropItems());
	}

	@Test
	void eatingRunsCode() throws Throwable {
		startWithWand();
		wand.onEat(who -> heard.add("eaten by " + who.getName()));
		platform.fire(new PlayerItemConsumeEvent(player, steve.hand, EquipmentSlot.HAND));
		platform.fire(new PlayerItemConsumeEvent(player, new FakeItem("bread"), EquipmentSlot.HAND));
		assertEquals(List.of("eaten by Steve"), heard);
		wand.onEat((who, event) -> event.setCancelled(true));
		PlayerItemConsumeEvent event = new PlayerItemConsumeEvent(player, steve.hand, EquipmentSlot.HAND);
		platform.fire(event);
		assertTrue(event.isCancelled());
	}

	@Test
	void whatItShootsIsKnownWhereItLands() throws Throwable {
		startWithWand();
		wand.cooldown(60).onShoot((who, arrow) -> heard.add(who.getName() + " shot " + arrow)).onLand((who, arrow) -> heard.add(arrow + " landed"));
		Projectile arrow = projectile("arrow", player);
		Projectile egg = projectile("egg", player);
		Projectile other = projectile("other", player);
		platform.fire(new EntityShootBowEvent(player, steve.hand, null, arrow, EquipmentSlot.HAND, 1, true));
		// It has to wait, but what flies already still lands.
		platform.fire(new PlayerLaunchProjectileEvent(player, steve.hand, egg));
		platform.fire(new EntityShootBowEvent(player, new FakeItem("bow"), null, other, EquipmentSlot.HAND, 1, true));
		platform.fire(new EntityShootBowEvent(fake(LivingEntity.class, "skeleton"), steve.hand, null, projectile("x", null), EquipmentSlot.HAND, 1, true));
		for (Projectile shot : List.of(arrow, egg, other)) platform.fire(new ProjectileHitEvent(shot, null, block, BlockFace.UP));
		assertEquals(List.of("Steve shot arrow", "arrow landed", "egg landed"), heard);
		wand.onLand((who, shot, event) -> heard.add("on " + event.getHitBlock()));
		platform.fire(new ProjectileHitEvent(egg, null, block, BlockFace.UP));
		assertEquals("on block", heard.getLast());
	}

	@Test
	void normalRecipesDontTakeThem() throws Throwable {
		startWithWand();
		for (String recipe : List.of("minecraft:torch", "script.java:test/x")) {
			for (ItemStack item : List.of(new FakeItem("stick"), wand.item())) {
				ItemStack[] result = {new FakeItem("torch")};
				CraftingInventory grid = (CraftingInventory) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {CraftingInventory.class},
						(_, method, args) -> switch (method.getName()) {
							case "getRecipe" -> Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Recipe.class, Keyed.class},
									(_, _, _) -> NamespacedKey.fromString(recipe));
							case "getMatrix" -> new ItemStack[] {null, item};
							case "setResult" -> result[0] = (ItemStack) args[0];
							default -> throw new UnsupportedOperationException(method.toString());
						});
				platform.fire(new PrepareItemCraftEvent(grid, null, false));
				heard.add(recipe + " " + (result[0] != null));
			}
		}
		assertEquals(List.of("minecraft:torch true", "minecraft:torch false", "script.java:test/x true", "script.java:test/x true"), heard);
	}

	@Test
	void theyBelongToTheScriptThatRuns() throws Throwable {
		startWithWand();
		wand.onRightClick(who -> heard.add("first"));
		ItemStack given = steve.hand;
		assertSame(wand, Script.customItem("WAND"));
		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(other, script -> script.customItem("wand", new FakeItem("rod")).onRightClick(who -> heard.add("second")));
		click(Action.RIGHT_CLICK_AIR, given, EquipmentSlot.HAND);
		other.close();
		click(Action.RIGHT_CLICK_AIR, given, EquipmentSlot.HAND);
		runtime.close();
		assertSame(Event.Result.DEFAULT, click(Action.RIGHT_CLICK_AIR, given, EquipmentSlot.HAND).useItemInHand());
		assertEquals(List.of("second", "first"), heard);
		assertNull(Script.customItem("wand"));
	}

	@Test
	void mistakesAreExplained() throws Throwable {
		start(script -> {
			assertEquals("'magic wand' can't be the name of an item. Use one word, like \"wand\".", assertThrows(IllegalArgumentException.class,
					() -> script.customItem("magic wand", new FakeItem("stick"))).getMessage());
			assertEquals("Air can't be an item.", assertThrows(IllegalArgumentException.class, () -> script.customItem("air", new FakeItem("air") {
				@Override
				public boolean isEmpty() {
					return true;
				}
			})).getMessage());
		});
	}

	private static Projectile projectile(String name, Player shooter) {
		FakeData data = new FakeData();
		return (Projectile) Proxy.newProxyInstance(ItemTest.class.getClassLoader(), new Class<?>[] {Projectile.class}, (_, method, _) ->
				switch (method.getName()) {
					case "toString" -> name;
					case "getPersistentDataContainer" -> data.container();
					case "getShooter" -> shooter;
					default -> throw new UnsupportedOperationException(method.toString());
				});
	}

	private static <T> T fake(Class<T> type, String name) {
		return type.cast(Proxy.newProxyInstance(ItemTest.class.getClassLoader(), new Class<?>[] {type}, (_, method, _) -> {
			if (method.getName().equals("toString")) return name;
			throw new UnsupportedOperationException(method.toString());
		}));
	}
}
