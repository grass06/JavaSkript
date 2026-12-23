package dev.scriptjava.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.TestClasspath;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class ScriptCompilerTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());

	@AfterAll
	static void close() {
		COMPILER.close();
	}

	@Test
	void compilesAScriptWithAutoImports() {
		CompileResult result = compile("Greeter", """
				public class Greeter {
					List<String> names = new ArrayList<>();
					String greet(Player player) { return "hi " + player.getName(); }
				}
				""");
		assertTrue(result.ok(), result.errors().toString());
		assertEquals(Set.of("Greeter"), result.classes().keySet());
	}

	@Test
	void commonClassesNeedNoImport() {
		CompileResult result = compile("Common", """
				public class Common extends Script {
					private final Map<UUID, Instant> seen = new ConcurrentHashMap<>();

					@Override
					public void load() {
						on(AsyncChatEvent.class, event -> seen.put(event.getPlayer().getUniqueId(), Instant.now()));
						on(PlayerJumpEvent.class, event -> event.setCancelled(true));
						ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
						sword.addEnchantment(Enchantment.SHARPNESS, 5);
						sword.editMeta(ItemMeta.class, meta -> {
							meta.displayName(Component.text("Sword", NamedTextColor.GOLD, TextDecoration.BOLD));
							meta.getPersistentDataContainer().set(new NamespacedKey(plugin(), "id"), PersistentDataType.INTEGER, 1);
						});
						Consumer<Player> welcome = player -> {
							player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(40);
							player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20, 1));
							player.showTitle(Title.title(text("hi"), text(""), Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ZERO)));
							Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
							Team team = board.registerNewTeam("red");
						};
						BlockData stone = Material.STONE.createBlockData();
						BoundingBox box = BoundingBox.of(new Vector(0, 0, 0), new Vector(1, 1, 1));
						List<String> names = Stream.of("b", "a").sorted(Comparator.naturalOrder()).collect(Collectors.toList());
						int roll = ThreadLocalRandom.current().nextInt(6) + new Random().nextInt(6);
					}
				}
				""");
		assertEquals(List.of(), result.errors());
	}

	@Test
	void ownNamesWinFromTheAutoImports() {
		for (String text : List.of(
				"public class Random extends Script { public void load() { log(new java.util.Random().nextInt()); } }",
				"public class Player extends Script { public void load() { Player me = this; } }",
				"public class Arena extends Script { public void load() { log(new Random().roll()); } }\nclass Random { int roll() { return 4; } }",
				"public class Maths extends Script { public void load() { log(new Vector(1).size()); } }\nrecord Vector(int size) {}",
				"import java.util.Vector;\nimport  static java.lang.Math.max ;\npublic class Uses { Vector<String> all = new Vector<>(max(1, 2)); }",
				"import java.util.*;\npublic class Uses { Vector v = new Vector(1, 2, 3); Set<Entity> all = new TreeSet<>(); }",
				"public class Uses { Vector v = new Vector(1, 2, 3); /* import java.awt.List; */ List<Vector> all = List.of(v); }")) {
			String name = text.replaceFirst("(?s).*?public class (\\w+).*", "$1");
			assertEquals(List.of(), compile(name, text).errors(), text);
		}
	}

	@Test
	void keepsInnerClasses() {
		CompileResult result = compile("Outer", "public class Outer { class Inner {} }");
		assertEquals(Set.of("Outer", "Outer$Inner"), result.classes().keySet());
	}

	@Test
	void reportsTheRightLineAndColumn() {
		String line = "\t\tint x = \"text\";";
		CompileResult result = compile("Broken", "public class Broken {\n\tvoid f() {\n" + line + "\n\t}\n}\n");
		assertFalse(result.ok());
		assertEquals(Set.of(), result.classes().keySet());
		CompileError error = result.errors().getFirst();
		assertEquals(3, error.line());
		assertEquals(line.indexOf('"') + 1, error.column());
		assertEquals(line, error.sourceLine());
		assertEquals("incompatible types: String cannot be converted to int", error.message());
	}

	@Test
	void theFirstLineIgnoresTheAddedImports() {
		String line = "public class First { int x = \"no\"; }";
		CompileError error = compile("First", line).errors().getFirst();
		assertEquals(1, error.line());
		assertEquals(line.indexOf('"') + 1, error.column());
		assertEquals(line, error.sourceLine());
	}

	@Test
	void explainsMissingSymbols() {
		CompileResult result = compile("Typo", "public class Typo { void f(Player p) { p.sendMesage(\"hi\"); } }");
		assertEquals("cannot find symbol: method sendMesage(String)", result.errors().getFirst().message());
	}

	@Test
	void explainsWrongArguments() {
		CompileResult result = compile("Args", "public class Args { void f(int a) {} void g() { f(); } }");
		assertEquals("method f in class Args cannot be applied to given types; required: int, found: no arguments",
				result.errors().getFirst().message());
	}

	@Test
	void explainsLambdaProblems() {
		CompileResult result = compile("Lambda",
				"public class Lambda { java.util.function.Function<String, Integer> f = text -> text; }");
		assertEquals("incompatible types: bad return type in lambda expression; String cannot be converted to Integer",
				result.errors().getFirst().message());
	}

	@Test
	void leavesOutTheListOfOtherMethods() {
		CompileResult result = compile("Tp", "public class Tp { void f(Player p) { p.teleport(\"spawn\"); } }");
		assertEquals("no suitable method found for teleport(String)", result.errors().getFirst().message());
	}

	@Test
	void keepsFullNamesWhenTwoClassesShareAName() {
		CompileResult result = compile("Mixed", "public class Mixed { java.util.Vector v = new Vector(1, 2, 3); }");
		assertEquals("incompatible types: org.bukkit.util.Vector cannot be converted to java.util.Vector",
				result.errors().getFirst().message());
	}

	@Test
	void publicClassMustMatchTheFileName() {
		String message = compile("Wrong", "public class Other {}").errors().getFirst().message();
		assertTrue(message.contains("should be declared in a file named Other.java"), message);
	}

	@Test
	void saysSoWhenTheCompilerCrashes() {
		String deep = "(".repeat(20000) + "1" + ")".repeat(20000);
		assertEquals(List.of(new CompileError(0, 0, "the compiler crashed on this script. The console says why.", "")),
				compile("Deep", "public class Deep { Object o = " + deep + "; }").errors());
	}

	@Test
	void worksAgainAfterAnError() {
		assertFalse(compile("Again", "public class Again { nonsense }").ok());
		assertTrue(compile("Again", "public class Again {}").ok());
	}

	private static CompileResult compile(String name, String text) {
		return COMPILER.compile(ScriptSource.of(name, text));
	}
}
