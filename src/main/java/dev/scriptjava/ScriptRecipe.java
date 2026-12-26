package dev.scriptjava;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.inventory.ItemStack;

/** A recipe of a script. Say with {@link #with} what the letters stand for. */
public final class ScriptRecipe {
	enum Kind {SHAPED, SHAPELESS, FURNACE}

	/** What fits in one place: any of these materials, or exactly this item. */
	record Ingredient(List<Material> materials, ItemStack item) {
		static Ingredient of(Object thing) {
			return thing instanceof ItemStack item ? new Ingredient(List.of(), item) : new Ingredient(List.of((Material) thing), null);
		}
	}

	/** The crafting table is 3 by 3. */
	private static final int SIZE = 3;

	final Kind kind;
	final ItemStack result;
	/** From the top to the bottom, for a shaped one. */
	final List<String> rows;
	/** What the letters in the rows stand for. */
	final Map<Character, Ingredient> letters = new LinkedHashMap<>();
	/** For the other ones. */
	final List<Ingredient> ingredients;
	/** Where the script made it, for errors that only show later. */
	private final StackTraceElement[] place = new Throwable().getStackTrace();

	private ScriptRecipe(Kind kind, ItemStack result, List<String> rows, List<Ingredient> ingredients) {
		this.kind = kind;
		// Scripts can go on with theirs.
		this.result = result.clone();
		this.rows = rows;
		this.ingredients = ingredients;
	}

	static ScriptRecipe shaped(ItemStack result, String firstRow, String... otherRows) {
		List<String> rows = new ArrayList<>(List.of(otherRows));
		rows.addFirst(firstRow);
		int width = firstRow.length();
		if (rows.size() > SIZE || width < 1 || width > SIZE) {
			throw new IllegalArgumentException("A recipe can have 1 to 3 rows of 1 to 3 letters.");
		}
		if (rows.stream().anyMatch(row -> row.length() != width)) {
			throw new IllegalArgumentException("All rows of a recipe have to be as long as the first one. Use a space for an empty place.");
		}
		if (String.join("", rows).isBlank()) throw new IllegalArgumentException("A recipe needs at least one letter.");
		return new ScriptRecipe(Kind.SHAPED, result, rows, List.of());
	}

	/** @param ingredients materials or items */
	static ScriptRecipe shapeless(ItemStack result, List<?> ingredients) {
		if (ingredients.isEmpty() || ingredients.size() > SIZE * SIZE) {
			throw new IllegalArgumentException("A recipe can have 1 to 9 ingredients, not " + ingredients.size() + ".");
		}
		return new ScriptRecipe(Kind.SHAPELESS, result, List.of(), ingredients.stream().map(Ingredient::of).toList());
	}

	/** @param ingredient a material or an item */
	static ScriptRecipe furnace(ItemStack result, Object ingredient) {
		return new ScriptRecipe(Kind.FURNACE, result, List.of(), List.of(Ingredient.of(ingredient)));
	}

	/** Says what a letter stands for. With more than one material, any of them is fine. */
	public ScriptRecipe with(char letter, Material... materials) {
		if (materials.length == 0) throw new IllegalArgumentException("Say what '" + letter + "' stands for.");
		return with(letter, new Ingredient(List.of(materials), null));
	}

	/** Says that a letter stands for a group of materials: {@code with('W', Tag.PLANKS)} is any kind of planks. */
	public ScriptRecipe with(char letter, Tag<Material> materials) {
		return with(letter, new Ingredient(List.copyOf(materials.getValues()), null));
	}

	/** Says that a letter stands for exactly this item, like one that a script makes. */
	public ScriptRecipe with(char letter, ItemStack item) {
		return with(letter, new Ingredient(List.of(), item.clone()));
	}

	private ScriptRecipe with(char letter, Ingredient ingredient) {
		if (letter == ' ' || rows.stream().noneMatch(row -> row.indexOf(letter) >= 0)) {
			throw new IllegalArgumentException("The recipe has no letter '" + letter + "'.");
		}
		letters.put(letter, ingredient);
		return this;
	}

	/** @throws IllegalStateException when a letter has no ingredient */
	void check() {
		for (char letter : String.join("", rows).toCharArray()) {
			if (letter != ' ' && !letters.containsKey(letter)) throw mistake("Say what '" + letter + "' in the recipe stands for: .with('" + letter + "', ...)");
		}
	}

	/** Points at the line where the script made the recipe. */
	IllegalStateException mistake(String text) {
		IllegalStateException mistake = new IllegalStateException(text);
		mistake.setStackTrace(place);
		return mistake;
	}
}
