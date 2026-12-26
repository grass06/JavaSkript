package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.ScriptRecipe.Kind;
import java.util.List;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

class RecipeTest extends RunningScriptTest {
	private final ItemStack result = new FakeItem("thing");
	private final ItemStack gem = new FakeItem("thing");

	@Test
	void theyRegisterWhenTheLettersAreKnownAndGoWithTheScript() throws Throwable {
		TestScript script = start(it -> {
			it.recipe(result, "GGG", "GAG", "GGG").with('G', Material.GOLD_BLOCK).with('A', Material.APPLE, Material.GOLDEN_APPLE);
			it.recipe(result, "X ").with('X', gem);
			it.recipe(result, Material.LEATHER, Material.STRING);
			it.recipe(result, gem, gem);
			it.furnaceRecipe(result, Material.ROTTEN_FLESH);
			it.furnaceRecipe(result, gem);
			assertEquals(List.of(), platform.recipes);
		});
		assertEquals(List.of(Kind.SHAPED, Kind.SHAPED, Kind.SHAPELESS, Kind.SHAPELESS, Kind.FURNACE, Kind.FURNACE),
				platform.recipes.stream().map(recipe -> recipe.kind).toList());
		ScriptRecipe apple = platform.recipes.getFirst();
		assertEquals(List.of("GGG", "GAG", "GGG"), apple.rows);
		assertEquals(Set.of('G', 'A'), apple.letters.keySet());
		assertEquals(List.of(Material.APPLE, Material.GOLDEN_APPLE), apple.letters.get('A').materials());
		assertEquals(2, platform.recipes.get(3).ingredients.size());

		script.recipe(result, "S").with('S', Material.STONE);
		assertEquals(6, platform.recipes.size());
		platform.tick(1);
		assertEquals(7, platform.recipes.size());
		runtime.close();
		assertEquals(List.of(), platform.recipes);
	}

	@Test
	void mistakesAreExplained() throws Throwable {
		start(script -> {
			assertMistake("A recipe can have 1 to 3 rows of 1 to 3 letters.", () -> script.recipe(result, "A", "A", "A", "A"));
			assertMistake("A recipe can have 1 to 3 rows of 1 to 3 letters.", () -> script.recipe(result, "AAAA"));
			assertMistake("A recipe can have 1 to 3 rows of 1 to 3 letters.", () -> script.recipe(result, ""));
			assertMistake("All rows of a recipe have to be as long as the first one. Use a space for an empty place.", () -> script.recipe(result, "AA", "A"));
			assertMistake("A recipe needs at least one letter.", () -> script.recipe(result, "  "));
			assertMistake("A recipe can have 1 to 9 ingredients, not 0.", () -> script.recipe(result, new Material[0]));
			assertMistake("The recipe has no letter 'b'.", () -> ScriptRecipe.shaped(result, "B").with('b', Material.STONE));
			assertMistake("Say what 'B' stands for.", () -> ScriptRecipe.shaped(result, "B").with('B'));
		});
	}

	private static void assertMistake(String message, Runnable wrong) {
		assertEquals(message, assertThrows(IllegalArgumentException.class, wrong::run).getMessage());
	}

	@Test
	void aForgottenLetterIsAnErrorAtThatLine() {
		IllegalStateException error = assertThrows(IllegalStateException.class,
				() -> start(script -> script.recipe(result, "AB").with('A', Material.STONE)));
		assertEquals("Say what 'B' in the recipe stands for: .with('B', ...)", error.getMessage());
		assertTrue(List.of(error.getStackTrace()).stream().anyMatch(line -> line.getMethodName().contains("aForgottenLetterIsAnErrorAtThatLine")));
		assertEquals(List.of(), platform.recipes);
	}
}
