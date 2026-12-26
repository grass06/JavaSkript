package dev.scriptjava;

import dev.scriptjava.ScriptRecipe.Ingredient;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.plugin.Plugin;

/** The recipes of all scripts on a real server. */
final class BukkitRecipes {
	private static final float EXPERIENCE = 0.1f;
	private static final int COOKING_TICKS = 200;

	private final Plugin plugin;
	private final BukkitPlatform platform;
	private final Map<NamespacedKey, Recipe> recipes = new LinkedHashMap<>();
	private boolean refreshing;

	BukkitRecipes(Plugin plugin, BukkitPlatform platform) {
		this.plugin = plugin;
		this.platform = platform;
		Listener listener = new Listener() {};
		// Players see them in the recipe book, like the ones they have the ingredients of.
		platform.listen(listener, PlayerJoinEvent.class, EventPriority.MONITOR, event -> event.getPlayer().discoverRecipes(recipes.keySet()));
		// /minecraft:reload only keeps the ones of data packs.
		platform.listen(listener, ServerResourcesReloadedEvent.class, EventPriority.LOWEST, _ -> {
			recipes.values().forEach(recipe -> Bukkit.addRecipe(recipe, false));
			refresh();
		});
	}

	/** @return what takes it away again */
	Runnable add(String script, ScriptRecipe description) {
		int most = description.result.getMaxStackSize();
		// The server would take it, and then it fails when someone looks for a recipe.
		if (description.result.getAmount() > most) {
			throw new IllegalArgumentException("Only " + most + " " + description.result.getType() + " fits in one place.");
		}
		NamespacedKey key = newKey(script, description);
		Recipe recipe = build(key, description);
		if (!Bukkit.addRecipe(recipe, false)) throw new IllegalStateException("The server refused the recipe.");
		recipes.put(key, recipe);
		refresh();
		return () -> {
			recipes.remove(key);
			Bukkit.removeRecipe(key, false);
			refresh();
		};
	}

	/** Stays the same after a reload, because players' recipe books keep it. */
	private NamespacedKey newKey(String script, ScriptRecipe description) {
		String name = script.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_") + "/" + description.result.getType().getKey().getKey();
		NamespacedKey key = new NamespacedKey(plugin, name);
		for (int number = 2; recipes.containsKey(key); number++) key = new NamespacedKey(plugin, name + "_" + number);
		return key;
	}

	private static Recipe build(NamespacedKey key, ScriptRecipe description) {
		return switch (description.kind) {
			case SHAPED -> {
				ShapedRecipe recipe = new ShapedRecipe(key, description.result).shape(description.rows.toArray(String[]::new));
				description.letters.forEach((letter, ingredient) -> recipe.setIngredient(letter, choice(ingredient)));
				yield recipe;
			}
			case SHAPELESS -> {
				ShapelessRecipe recipe = new ShapelessRecipe(key, description.result);
				description.ingredients.forEach(ingredient -> recipe.addIngredient(choice(ingredient)));
				yield recipe;
			}
			case FURNACE -> new FurnaceRecipe(key, description.result, choice(description.ingredients.getFirst()), EXPERIENCE, COOKING_TICKS);
		};
	}

	private static RecipeChoice choice(Ingredient ingredient) {
		return ingredient.item() == null ? new RecipeChoice.MaterialChoice(ingredient.materials()) : RecipeChoice.exactChoice(ingredient.item());
	}

	/** Sends them to all players, but only once when a reload changes many. */
	private void refresh() {
		if (refreshing) return;
		refreshing = true;
		platform.runLater(0, () -> {
			refreshing = false;
			Bukkit.updateRecipes();
			for (Player player : Bukkit.getOnlinePlayers()) player.discoverRecipes(recipes.keySet());
		});
	}
}
