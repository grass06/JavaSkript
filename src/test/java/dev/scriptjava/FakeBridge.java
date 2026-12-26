package dev.scriptjava;

import com.destroystokyo.paper.SkinParts;
import io.papermc.paper.InternalAPIBridge;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.entity.poi.PoiType;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.world.damagesource.CombatEntry;
import io.papermc.paper.world.damagesource.FallLocationType;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import org.bukkit.GameRule;
import org.bukkit.NamespacedKey;
import org.bukkit.Statistic;
import org.bukkit.attribute.Attributable;
import org.bukkit.block.Biome;
import org.bukkit.command.CommandSender;
import org.bukkit.damage.DamageEffect;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Pose;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/** What Paper's own classes ask the server for, in tests without one. Only the first two are needed there. */
public final class FakeBridge implements InternalAPIBridge {
	private static UnsupportedOperationException noServer() {
		return new UnsupportedOperationException("There's no server in tests.");
	}

	@Override
	@SuppressWarnings("removal")
	public Biome constructLegacyCustomBiome() {
		return null;
	}

	@Override
	public SpawnCategory getSpawnCategory(EntityType type) {
		return switch (type) {
			case ZOMBIE, HUSK, SKELETON -> SpawnCategory.MONSTER;
			case COW, SHEEP -> SpawnCategory.ANIMAL;
			case VILLAGER -> SpawnCategory.MISC;
			default -> throw noServer();
		};
	}

	@Override
	public CombatEntry createCombatEntry(LivingEntity entity, DamageSource source, float damage) {
		throw noServer();
	}

	@Override
	public CombatEntry createCombatEntry(DamageSource source, float damage, FallLocationType location, float distance) {
		throw noServer();
	}

	@Override
	public Predicate<CommandSourceStack> restricted(Predicate<CommandSourceStack> predicate) {
		throw noServer();
	}

	@Override
	public ResolvableProfile defaultMannequinProfile() {
		throw noServer();
	}

	@Override
	public SkinParts.Mutable allSkinParts() {
		throw noServer();
	}

	@Override
	public Component defaultMannequinDescription() {
		throw noServer();
	}

	@Override
	public <MODERN, LEGACY> GameRule<LEGACY> legacyGameRuleBridge(GameRule<MODERN> rule, Function<LEGACY, MODERN> toModern,
			Function<MODERN, LEGACY> toLegacy, Class<LEGACY> legacy) {
		throw noServer();
	}

	@Override
	public Set<Pose> validMannequinPoses() {
		throw noServer();
	}

	@Override
	public PoiType.Occupancy createOccupancy(String name) {
		throw noServer();
	}

	@Override
	public DamageSource.Builder createDamageSourceBuilder(DamageType type) {
		throw noServer();
	}

	@Override
	public DamageEffect getDamageEffect(String key) {
		throw noServer();
	}

	@Override
	public String getTranslationKey(EntityType type) {
		throw noServer();
	}

	@Override
	public ItemStack deserializeItem(byte[] data) {
		throw noServer();
	}

	@Override
	public boolean hasDefaultEntityAttributes(NamespacedKey entity) {
		throw noServer();
	}

	@Override
	public Attributable getDefaultEntityAttributes(NamespacedKey entity) {
		throw noServer();
	}

	@Override
	public String getStatisticCriteriaKey(Statistic statistic) {
		throw noServer();
	}

	@Override
	public LifecycleEventManager<Plugin> createPluginLifecycleEventManager(JavaPlugin plugin, BooleanSupplier check) {
		throw noServer();
	}

	@Override
	public ItemStack createEmptyStack() {
		throw noServer();
	}

	@Override
	public Component resolveWithContext(Component component, CommandSender context, Entity subject, boolean bypass) {
		throw noServer();
	}

	@Override
	public ComponentFlattener componentFlattener() {
		throw noServer();
	}
}
