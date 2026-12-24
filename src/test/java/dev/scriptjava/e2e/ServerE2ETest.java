package dev.scriptjava.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.Examples;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

/** Uses script.java on a real server, the way an admin does. The tests share the server and run in order. */
@Tag("e2e")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ServerE2ETest {
	private static final String MAIN = """
			public class Main extends Script {
				@Override
				public void load() {
					command("e2e", (sender, args) -> log("v1 command got " + String.join("+", args))).aliases("e2ealias");
					command("e2efail", (sender, args) -> {
						Integer.parseInt(args[0]);
					});
					on(ServerCommandEvent.class, event -> {
						if (event.getCommand().startsWith("e2e ")) log("v1 event saw " + event.getCommand());
					});
				}

				@Override
				public void unload() {
					log("v1 unloaded");
				}
			}
			""";

	private static PaperServer server;
	private static Path scripts;

	@BeforeAll
	static void startServer() throws Exception {
		String version = System.getProperty("scriptjava.paper");
		Path cache = Path.of(".e2e-cache");
		server = new PaperServer(cache.resolve("server-" + version), PaperDownload.get(version, cache));
		server.reset();
		Files.copy(Path.of(System.getProperty("scriptjava.jar")), server.plugins().resolve("script.java.jar"));
		for (String other : System.getProperty("scriptjava.serverPlugins").split(File.pathSeparator)) {
			Files.copy(Path.of(other), server.plugins().resolve(Path.of(other).getFileName()));
		}
		// It doesn't have to look for updates here.
		Files.writeString(Files.createDirectories(server.plugins().resolve("PlaceholderAPI")).resolve("config.yml"), """
				check_updates: false
				cloud_enabled: false
				""");
		HelperPlugin.writeBothTo(server.plugins());
		scripts = server.plugins().resolve("script.java/scripts");
		// Most tests save a script first and reload it by hand after that.
		reloadOnSave(false);
		server.start();
	}

	@AfterAll
	static void killServer() {
		if (server != null) server.kill();
	}

	@Test
	@Order(1)
	void theExampleWorksRightAfterInstalling() {
		assertTrue(server.allLines().stream().anyMatch(line -> line.contains("[script.java] Loaded 0 scripts in ")));
		assertTrue(Files.exists(scripts.resolve("-Welcome.java")));
		assertHas(server.run("script list"), "Disabled (1): Welcome");

		server.send("script enable Welcome");
		server.waitFor("Enabled Welcome in ");
		assertHas(server.run("sj list"), "Loaded (1): Welcome");
		server.send("countdown 2");
		server.waitFor("2...");
		server.waitFor("1...");
		server.waitFor("Go!");
		assertHas(server.run("script disable Welcome"), "Disabled Welcome.");
		assertUnknown("countdown 2");
	}

	@Test
	@Order(2)
	void commandsAndEventsWork() throws IOException {
		load("Main", MAIN);
		assertEquals(List.of("v1 event saw e2e a b", "v1 command got a+b"), loggedBy("Main", server.run("e2e a b")));
		assertEquals(List.of("v1 command got c"), loggedBy("Main", server.run("e2ealias c")));
		assertEquals(List.of("v1 command got d"), loggedBy("Main", server.run("script.java:e2e d")));
	}

	@Test
	@Order(3)
	void tasksWork() throws IOException {
		script("Tasks", """
				public class Tasks extends Script {
					private int runs;

					@Override
					public void load() {
						int start = Bukkit.getCurrentTick();
						later(ticks(3), () -> log("later after " + (Bukkit.getCurrentTick() - start)));
						every(ticks(5), timer -> {
							log("every after " + (Bukkit.getCurrentTick() - start));
							if (++runs == 2) timer.cancel();
						});
						async(() -> {
							boolean onMain = Bukkit.isPrimaryThread();
							sync(() -> log("async on main thread: " + onMain + ", sync: " + Bukkit.isPrimaryThread()));
						});
						later(ticks(20), () -> log("done"));
					}
				}
				""");
		int before = server.allLines().size();
		server.send("script reload Tasks");
		server.waitFor("[Tasks] done");
		List<String> said = loggedBy("Tasks", server.allLines().subList(before, server.allLines().size()));
		assertTrue(said.remove("async on main thread: false, sync: true"), said.toString());
		assertEquals(List.of("later after 3", "every after 5", "every after 10", "done"), said);
	}

	@Test
	@Order(4)
	void scriptsCanUseTheServerAndOtherPlugins() throws IOException {
		script("Uses", """
				import e2e.helper.E2EHelper;
				import e2e.paperhelper.E2EPaperHelper;

				public class Uses extends Script {
					@Override
					public void load() {
						log(E2EHelper.greet("scripts"));
						log(E2EPaperHelper.greet("scripts"));
						log("world " + world("world").getName() + ", " + players().size() + " players, plugin " + plugin().getName());
						log("inside the server: " + net.minecraft.server.MinecraftServer.getServer().getPlayerCount());
						broadcast("<red>every<bold>one");
						send(Bukkit.getConsoleSender(), "just <gold>you");
						console("/say from the script");
					}
				}
				""");
		server.send("script reload uses");
		server.waitFor("[Uses] hello scripts from the helper");
		server.waitFor("[Uses] hello scripts from the Paper helper");
		server.waitFor("[Uses] world world, 0 players, plugin script.java");
		server.waitFor("[Uses] inside the server: 0");
		server.waitFor("everyone");
		server.waitFor("just you");
		server.waitFor("Loaded Uses in ");
		// Chat takes a detour, so it's last.
		server.waitFor("[Server] from the script");
	}

	@Test
	@Order(5)
	void argumentsAreChecked() throws IOException {
		load("Args", """
				public class Args extends Script {
					@Override
					public void load() {
						command("e2eargs <item> <world> [size:0.5..2.0]", (sender, args) -> {
							ItemStack item = item(Material.valueOf(args[0]), "<gold>Name", "<gray>Below");
							log(String.join("+", args) + " in " + world(args[1]).getName());
							log(item);
						}).cooldown(hours(1));
						command("e2eargs", "same <item> [world]", (sender, args) -> log(args.item("item") + " " + args.world("world", null)));
					}
				}
				""");
		List<String> said = loggedBy("Args", server.run("e2eargs minecraft:bread World 1.50"));
		assertEquals("BREAD+world+1.50 in world", said.getFirst());
		assertTrue(said.getLast().contains("BREAD") && said.getLast().contains("Name") && said.getLast().contains("Below"), said.getLast());
		assertHas(server.run("e2eargs air world"), "air isn't an item.");
		assertHas(server.run("e2eargs bread nowhere"), "There's no world called nowhere.");
		assertHas(server.run("e2eargs bread world 3"), "3 is too high, the highest is 2.0.");
		assertHas(server.run("e2eargs bread"), "Use /e2eargs <item> <world> [size].");
		assertHas(server.run("e2eargs"), "Use /e2eargs <item> <world> [size] or /e2eargs same <item> [world].");
		assertEquals(List.of("BREAD null"), loggedBy("Args", server.run("e2eargs same bread")));
		// The console never waits.
		assertEquals(2, loggedBy("Args", server.run("e2eargs bread world")).size());
		server.run("script disable Args");
		Files.delete(scripts.resolve("-Args.java"));
	}

	/** Steve is a robot that can click and tell what it sees. */
	@Test
	@Order(6)
	void menusWork() throws IOException {
		loadRobot();
		load("Menus", """
				public class Menus extends Script {
					@Override
					public void load() {
						Menu shop = menu("<green>Shop", 3)
								.button(13, Material.BREAD, "<gold>Bread", player -> {
									log("bread for " + player.getName());
									player.closeInventory();
								})
								.button(14, Material.APPLE, "Apple", (player, click) -> log(click))
								.fill(Material.GRAY_STAINED_GLASS_PANE);
						playerCommand("shop", (player, args) -> {
							shop.open(player);
							ItemStack[] items = player.getOpenInventory().getTopInventory().getContents();
							log(Stream.of(items).map(item -> item.getType().name()).distinct().toList());
						});
						playerCommand("mine", (player, args) -> log(player.getInventory().isEmpty() + " " + player.getItemOnCursor().getType()));
					}
				}
				""");
		server.run("robot Steve join");
		assertEquals(List.of("[GRAY_STAINED_GLASS_PANE, BREAD, APPLE]"), loggedBy("Menus", server.run("robot Steve use shop")));
		assertEquals("Shop | 0", steveSees());
		server.run("robot Steve click 0 left");
		for (String click : List.of("LEFT", "RIGHT", "SHIFT")) {
			server.send("robot Steve click 14 " + click.toLowerCase());
			server.waitFor("[Menus] " + click);
		}
		server.send("robot Steve click 13 left");
		server.waitFor("[Menus] bread for Steve");
		assertEquals("nothing | 0", steveSees());
		assertEquals(List.of("true AIR"), loggedBy("Menus", server.run("robot Steve use mine")));

		server.run("robot Steve use shop");
		assertEquals("Shop | 0", steveSees());
		server.run("script disable Menus");
		assertEquals("nothing | 0", steveSees());
		Files.delete(scripts.resolve("-Menus.java"));
	}

	@Test
	@Order(7)
	void sidebarsWork() throws IOException {
		String text = """
				public class Board extends Script {
					@Override
					public void load() {
						playerCommand("board <show...>", (player, args) -> sidebar(player, "<gold>Board", args[0].split(" ")));
						playerCommand("noboard", (player, args) -> hideSidebar(player));
					}
				}
				""";
		load("Board", text);
		load("Another", text.replace("Board", "Another").replace("board", "another"));
		server.run("robot Steve use board a b c");
		assertEquals("nothing | Board: a, b, c | 5", steveSees());
		server.run("robot Steve use board a b c");
		assertEquals("nothing | Board: a, b, c | 0", steveSees());
		server.run("robot Steve use board a x");
		assertEquals("nothing | Board: a, x | 2", steveSees());

		// The newest is on top. The one below still gets what's new, and it's there again when the other one goes.
		server.run("robot Steve use another one");
		assertTrue(steveSees().startsWith("nothing | Another: one | "));
		server.run("robot Steve use board new");
		assertEquals("nothing | Another: one | 0", steveSees());
		server.run("robot Steve use noanother");
		assertTrue(steveSees().startsWith("nothing | Board: new | "));

		server.run("robot Steve use another one");
		server.run("script disable Board");
		assertTrue(steveSees().startsWith("nothing | Another: one | "));
		server.run("script disable Another");
		assertTrue(steveSees().matches("nothing \\| \\d"));
		server.run("robot Steve leave");
		for (String name : List.of("-Board", "-Another", "Robot")) Files.delete(scripts.resolve(name + ".java"));
		server.run("script reload Robot");
	}

	@Test
	@Order(8)
	void commandsWorkLikeMinecrafts() throws IOException {
		loadRobot();
		load("Typed", """
				public class Typed extends Script {
					@Override
					public void load() {
						command("e2eall", "<targets> <to:location> <speed:vector> <time>", (sender, args) -> log(args.entities("targets").size()
								+ " " + args.location("to").toVector() + " " + args.vector("speed") + " " + args.time("time"))).aliases("e2ea");
						command("e2ehome", "set <name>", (sender, args) -> log("set " + args.text("name"))).description("Your homes");
						command("e2ehome", "tp <player>", (sender, args) -> log("to " + args.player("player").getName())).permission("e2e.tp");
						command("e2ewarp", "<name>", (sender, args) -> {}).tabComplete((sender, args) -> List.of("spawn"));
						command("e2ewarp", "set <name>", (sender, args) -> {}).permission("e2e.tp");
						playerCommand("e2eme", "<item> [on:yes|no]", (player, args) -> log(player.getName() + " " + args.item("item")));
						command("e2elaunch", "<targets> <vector>", (sender, args) -> log(args.entities("targets").size() + " " + args.vector("vector")));
						command("e2eother", "", (sender, args) -> {
							for (String wrong : List.of("e2eme air", "e2ehome tp Bob", "e2ehome tp")) console(wrong);
							log("no error");
						});
					}
				}
				""");
		server.run("robot Steve join");
		server.run("robot Alex join");
		server.run("op Steve");
		assertEquals(List.of("2 1.5,70.0,-3.5 0.0,10.0,0.0 1200"), loggedBy("Typed", server.run("e2eall @a 1.5 70 -3.5 0,10,0 1m")));
		assertEquals(List.of("1 1.5,70.0,-3.5 0.0,1.0,0.0 30"), loggedBy("Typed", server.run("robot Steve use e2ea @s 1.5 70 -3.5 0 1 0 1.5s")));
		assertHas(server.run("e2eall @e[type=cow] ~ ~ ~ 0,1,0 5s"), "No entity was found");
		assertEquals(List.of("Alex BREAD"), loggedBy("Typed", server.run("execute as Alex run e2eme bread")));
		assertHas(server.run("e2eme bread"), "Only players can use /e2eme.");
		assertHas(server.run("help e2ehome"), "Your homes");
		assertHas(server.run("e2elaunch @a"), "Use /e2elaunch <targets> <vector>.");
		List<String> wrong = server.run("e2elaunch @a 0,1");
		assertHas(wrong, "Write three numbers, like 0,10,0.");
		assertHas(wrong, "...nch @a 0,1<--[HERE]");
		// Another plugin can run it with something wrong.
		wrong = server.run("e2eother");
		for (String line : List.of("Only players can use /e2eme.", "Bob isn't online.", "Use /e2ehome tp <player>.", "no error")) assertHas(wrong, line);

		assertEquals("fits []", typing("Steve", "e2eall @a 1 2 3 0,1,0 5s"));
		assertEquals("fits []", typing("Steve", "e2eall @e[type=cow,limit=1] ~ ~5 ~ 0,1,0 5s"));
		assertEquals("fits []", typing("Steve", "e2elaunch @e[type=minecraft:cow] [0, 10, 0]"));
		assertEquals("red []", typing("Steve", "e2ehome sett x"));
		assertEquals("red [set, tp]", typing("Steve", "e2ehome_"));
		assertEquals("fits [Alex]", typing("Steve", "e2ehome tp A"));
		assertEquals("fits [yes]", typing("Steve", "e2eme minecraft:bread y"));
		assertTrue(typing("Steve", "e2eall_").contains("@e, "), "Minecraft suggests these");
		assertTrue(typing("Steve", "e2eme minecraft:brea").contains("minecraft:bread"));
		assertEquals("red [10s, 1h, 5m]", typing("Steve", "e2eall @a 1 2 3 0,1,0_"));

		// Alex can't use one of them.
		server.run("robot Alex heard");
		assertEquals("red [set]", typing("Alex", "e2ehome_"));
		assertEquals("red [spawn]", typing("Alex", "e2ewarp_"));
		assertEquals("red [set, spawn]", typing("Steve", "e2ewarp_"));
		server.run("robot Alex use e2ehome tp Steve");
		assertEquals(List.of("Alex heard Use /e2ehome set <name>."), loggedBy("Robot", server.run("robot Alex heard")));
		assertEquals(List.of("set b\u00e9d"), loggedBy("Typed", server.run("robot Alex use e2ehome set b\u00e9d")));
		server.run("deop Steve");
		server.run("robot Steve leave");
		server.run("robot Alex leave");
		for (String name : List.of("Typed", "Robot")) Files.delete(scripts.resolve(name + ".java"));
		server.run("script reload Typed");
		server.run("script reload Robot");
		assertFalse(String.join("\n", server.run("help e2ehome")).contains("Your homes"));
	}

	/** Whether their game shows it in red, and what's suggested. A _ at the end is a space. */
	private static String typing(String name, String line) {
		server.send("robot " + name + " types " + line);
		return after(line + ": ", server.waitFor(name + " types "));
	}

	/** PlaceholderAPI is on this server. */
	@Test
	@Order(9)
	void placeholdersWork() throws IOException {
		loadRobot();
		load("Filled", """
				import me.clip.placeholderapi.PlaceholderAPI;
				import me.clip.placeholderapi.expansion.PlaceholderExpansion;

				public class Filled extends Script {
					private final Colors other = new Colors();

					@Override
					public void load() {
						other.register();
						placeholder("coins", player -> "<gold>" + vars.of(player).getInt("coins"));
						playerCommand("e2efill", (player, args) -> {
							vars.of(player).set("coins", player.getName().length());
							send(player, "%script_coins% %e2e_name% %e2e_unknown% %nobody_knows%");
							send(player, escape("%e2e_name%"));
							broadcast("everyone sees %e2e_name%");
							sidebar(player, "%e2e_name%", "%script_coins%");
							log(PlaceholderAPI.setPlaceholders(player, "others see %script_coins%").replace('\u00a7', '&'));
						});
						command("e2etop", (sender, args) -> {
							for (TopPlayer top : vars.top("coins", 5)) log(top.place() + " " + top.name() + " " + top.value());
							vars.delete("coins");
						});
					}

					@Override
					public void unload() {
						other.unregister();
					}
				}

				/** Another plugin's. */
				class Colors extends PlaceholderExpansion {
					@Override
					public String getIdentifier() { return "e2e"; }

					@Override
					public String getAuthor() { return "someone"; }

					@Override
					public String getVersion() { return "1"; }

					@Override
					public String onRequest(OfflinePlayer player, String name) {
						return name.equals("name") ? "&c<b>" + player.getName() + "<click:run_command:/x>" : null;
					}
				}
				""");
		server.run("robot Steve join");
		server.run("robot Alexander join");
		server.run("robot Steve heard");
		server.run("robot Alexander heard");
		List<String> said = server.run("robot Steve use e2efill");
		assertEquals(List.of("others see &65"), loggedBy("Filled", said));
		assertHas(said, "everyone sees %e2e_name%");
		assertEquals("nothing | Steve<click:run_command:/x>: 5 | 3", steveSees());
		assertEquals(List.of("Steve heard 5 Steve<click:run_command:/x> %e2e_unknown% %nobody_knows%", "Steve heard %e2e_name%",
				"Steve heard everyone sees Steve<click:run_command:/x>"), loggedBy("Robot", server.run("robot Steve heard")));
		assertEquals(List.of("Alexander heard everyone sees Alexander<click:run_command:/x>"), loggedBy("Robot", server.run("robot Alexander heard")));
		server.run("robot Alexander use e2efill");
		server.run("robot Steve leave");
		server.run("robot Alexander leave");
		assertEquals(List.of("1 Alexander 9", "2 Steve 5"), loggedBy("Filled", server.run("e2etop")));
		for (String name : List.of("Filled", "Robot")) Files.delete(scripts.resolve(name + ".java"));
		server.run("script reload Filled");
		server.run("script reload Robot");
	}

	/** The screen that's open, the sidebar, and how much of the sidebar was sent since the last time. */
	private static String steveSees() {
		return loggedBy("Robot", server.run("robot Steve sees")).getLast().replace("Steve sees ", "");
	}

	@Test
	@Order(10)
	void scriptsShareCode() throws IOException {
		Path bank = scripts.resolveSibling("shared").resolve("Bank.java");
		String text = """
				class Bank {
					private static int money;

					static int add(Script script, int amount) {
						if (amount < 0) throw new IllegalArgumentException("no loans");
						script.later(1, () -> broadcast("<green>" + script.name() + " added " + amount));
						return money += amount;
					}
				}
				""";
		Files.writeString(bank, text);
		for (String name : List.of("Shop", "Quest")) {
			script(name, """
					public class NAME extends Script {
						@Override
						public void load() {
							command("e2eNAME <money:number>", (sender, args) -> log("sees " + Bank.add(this, Integer.parseInt(args[0]))));
						}
					}
					""".replace("NAME", name));
		}
		server.send("script reload Shop");
		server.waitFor("Reloaded the shared code and 1 script in ");
		server.send("script reload Quest");
		server.waitFor("Loaded Quest in ");
		assertEquals(List.of("sees 5"), loggedBy("Shop", server.run("e2eshop 5")));
		server.waitFor("Shop added 5");
		assertEquals(List.of("sees 7"), loggedBy("Quest", server.run("e2equest 2")));
		assertHas(server.run("e2eshop -1"), "Error in shared/Bank.java line 5, called by Shop.java line 4 (/e2eshop): IllegalArgumentException: no loans");
		assertHas(server.run("script list"), "Shared (1): Bank");

		Files.writeString(bank, text.replace("+= amount", "+= amont"));
		server.send("script reload Shop");
		server.waitFor("shared/Bank.java line 7: cannot find symbol: variable amont");
		server.waitFor("The shared code didn't reload (1 error); the old version is still used.");
		assertEquals(List.of("sees 8"), loggedBy("Shop", server.run("e2eshop 1")));
		Files.writeString(bank, text.replace("+= amount", "+= amount * 100"));
		server.send("script reload shared/Bank");
		server.waitFor("Reloaded the shared code and 2 scripts in ");
		assertEquals(List.of("sees 300"), loggedBy("Quest", server.run("e2equest 3")));

		for (Path file : List.of(bank, scripts.resolve("Shop.java"), scripts.resolve("Quest.java"))) Files.delete(file);
		for (String name : List.of("Shop", "Quest")) assertHas(server.run("script reload " + name), name + " was unloaded.");
		server.send("script reload Uses");
		server.waitFor("Reloaded the shared code and 1 script in ");
	}

	@Test
	@Order(11)
	void codeRunsRightAway() throws IOException {
		server.send("script run List.of(world(\"world\").getName(), players().size(), sender.getName(), player == null)");
		server.waitFor("= [world, 0, CONSOLE, true]");
		server.send("script run int a = 5; log(a); a * 2");
		server.waitFor("[run] 5");
		server.waitFor("= 10");
		server.send("script run brodcast(\"hi\")");
		server.waitFor("/script run: cannot find symbol: method brodcast(String)");
		server.send("script run later(1, () -> world(\"nowhere\").getName())");
		server.waitFor("Error in /script run (later): NullPointerException: ");

		server.send("script run every(2, () -> broadcast(\"<green>typed\")); command(\"e2etyped\", (sender, args) -> log(\"used\"))");
		server.waitFor("Done.");
		server.waitFor("typed");
		assertEquals(List.of("used"), loggedBy("run", server.run("e2etyped")));
		assertHas(server.run("script run"), "Stopped what the last code started.");
		assertUnknown("e2etyped");

		loadRobot();
		server.run("robot Steve join");
		server.run("op Steve");
		server.run("robot Steve heard");
		server.run("robot Steve use script run player.getName()");
		String refused = steveHeard();
		assertTrue(refused.startsWith("Operators can't run code, because it can do anything on the server's computer."), refused);
		server.run("robot Steve leave");
		Files.writeString(scripts.resolveSibling("config.yml"), "reload-on-save: false\noperators-can-run-code: true\n");
		server.send("script reload all");
		server.waitFor("Reloaded 4 scripts in ");
		server.run("robot Steve join");
		server.send("robot Steve use script run log(\"hi from \" + player.getName()); sender == player");
		server.waitFor("[run] hi from Steve");
		assertEquals("= true", steveHeard());
		List<String> examples = Examples.typed();
		assertTrue(examples.size() > 3, examples.toString());
		for (String code : examples) {
			server.send("robot Steve use script run " + code);
			server.send("robot Steve use script run log(\"next\")");
			server.waitFor("[run] next");
			List<String> heard = loggedBy("Robot", server.run("robot Steve heard"));
			assertTrue(heard.stream().anyMatch(line -> line.startsWith("Steve heard = ")) || Collections.frequency(heard, "Steve heard Done.") == 2, code + ": " + heard);
		}

		server.run("deop Steve");
		server.run("robot Steve leave");
		Files.delete(scripts.resolve("Robot.java"));
		reloadOnSave(false);
		server.send("script reload all");
		server.waitFor("Reloaded 3 scripts in ");
	}

	/** The last thing. */
	private static String steveHeard() {
		return loggedBy("Robot", server.run("robot Steve heard")).getLast().replace("Steve heard ", "");
	}

	@Test
	@Order(12)
	void runtimeErrorsNameTheLineAndNothingElseBreaks() {
		List<String> said = server.run("e2efail x");
		assertHas(said, "Error in Main.java line 6 (/e2efail): NumberFormatException: For input string: \"x\"");
		assertHas(said, "at Main.lambda$load$");
		assertEquals(1, loggedBy("Main", server.run("e2ealias still works")).size());
	}

	@Test
	@Order(13)
	void aCompileErrorKeepsTheOldVersion() throws IOException {
		script("Main", MAIN.replace("log(\"v1 unloaded\");", "lgo(\"oops\");"));
		server.send("script reload Main");
		server.waitFor("Main.java line 15: cannot find symbol: method lgo(String)");
		server.waitFor("    lgo(\"oops\");");
		server.waitFor("    ^");
		server.waitFor("Main didn't reload (1 error); the old version is still running.");
		assertEquals(List.of("v1 command got x"), loggedBy("Main", server.run("e2ealias x")));
		assertHas(server.run("script list"), "(the old version is running)");
	}

	@Test
	@Order(14)
	void aFailingLoadBringsTheOldVersionBack() throws IOException {
		script("Main", MAIN.replace("v1", "v2").replace("on(ServerCommandEvent.class", "int boom = 1 / 0;\n\t\ton(ServerCommandEvent.class"));
		server.send("script reload Main");
		server.waitFor("[Main] v1 unloaded");
		server.waitFor("Error in Main.java line 8 (load): ArithmeticException: / by zero");
		server.waitFor("Main failed to load; the old version was loaded again.");
		assertEquals(List.of("v1 event saw e2e x", "v1 command got x"), loggedBy("Main", server.run("e2e x")));
	}

	@Test
	@Order(15)
	void aReloadReplacesEverything() throws IOException {
		load("Main", MAIN.replace("v1", "v3"));
		assertEquals(List.of("v3 event saw e2e x", "v3 command got x"), loggedBy("Main", server.run("e2e x")));
	}

	@Test
	@Order(16)
	void aScriptThatNeverLoadsLeavesNothing() throws IOException {
		script("Half", """
				public class Half extends Script {
					@Override
					public void load() {
						command("half", (sender, args) -> log("half ran"));
						on(ServerCommandEvent.class, event -> log("half heard"));
						every(1, () -> log("half ticked"));
						later(1, () -> { throw new IllegalStateException("later"); });
						world("nowhere").getSpawnLocation();
					}
				}
				""");
		server.send("script reload Half");
		server.waitFor("Error in Half.java line 8 (load): NullPointerException: Cannot invoke \"org.bukkit.World.getSpawnLocation()\"");
		server.waitFor("Half failed to load.");
		assertUnknown("half");
		assertEquals(List.of(), loggedBy("Half", server.allLines()));
		Files.delete(scripts.resolve("Half.java"));
	}

	@Test
	@Order(17)
	void takenCommandsComeBack() throws IOException {
		assertHas(server.run("helpercmd"), "the helper's own command");
		assertHas(server.run("seed"), "Seed: ");
		load("Takes", """
				public class Takes extends Script {
					@Override
					public void load() {
						command("helpercmd", (sender, args) -> log("mine now"));
						command("seed", (sender, args) -> log("no seed"));
					}
				}
				""");
		assertEquals(List.of("mine now"), loggedBy("Takes", server.run("helpercmd")));
		assertHas(server.run("e2ehelper:helpercmd"), "the helper's own command");
		List<String> seed = server.run("seed");
		assertEquals(List.of("no seed"), loggedBy("Takes", seed));
		assertFalse(String.join("\n", seed).contains("Seed: "));
		server.run("script disable Takes");
		assertHas(server.run("helpercmd"), "the helper's own command");
		assertHas(server.run("seed"), "Seed: ");
	}

	@Test
	@Order(18)
	void commandsSurviveTheServersOwnReload() {
		server.send("minecraft:reload");
		server.waitFor("Reloading!");
		// It finishes on its own time.
		server.run("say wait");
		assertEquals(List.of("v3 event saw e2e x", "v3 command got x"), loggedBy("Main", server.run("e2e x")));
	}

	@Test
	@Order(19)
	void disablingRenamesTheFile() {
		List<String> said = server.run("script disable main");
		assertEquals(List.of("v3 unloaded"), loggedBy("Main", said));
		assertHas(said, "Disabled Main.");
		assertTrue(Files.exists(scripts.resolve("-Main.java")) && Files.notExists(scripts.resolve("Main.java")));
		assertUnknown("e2e x");
		server.send("script enable main");
		server.waitFor("Enabled Main in ");
		assertEquals(2, loggedBy("Main", server.run("e2e x")).size());
	}

	@Test
	@Order(20)
	void variablesSurviveARestart() throws Exception {
		script("Vars", """
				import org.bukkit.enchantments.Enchantment;

				public class Vars extends Script {
					@Override
					public void load() {
						if (!vars.has("test")) {
							ItemStack sword = new ItemStack(Material.DIAMOND_SWORD, 1);
							sword.editMeta(meta -> {
								meta.displayName(text("<red>Excalibur"));
								meta.addEnchant(Enchantment.SHARPNESS, 5, true);
							});
							vars.set("test.item", sword);
							vars.set("test.place", new Location(world("world"), 1.5, 70, -3, 90, 10));
							vars.set("test.list", List.of("a", 2, 0.5));
							vars.set("-memory", new Object());
						}
						log("loads " + vars.add("test.loads", 1) + ", memory " + vars.has("-memory"));
						log("item " + vars.getItemStack("test.item"));
						log("place " + vars.getLocation("test.place") + " list " + vars.getList("test.list"));
					}
				}
				""");
		server.send("script reload Vars");
		server.waitFor("[Vars] loads 1, memory true");
		String item = after("[Vars] ", server.waitFor("[Vars] item "));
		String place = after("[Vars] ", server.waitFor("[Vars] place "));
		assertTrue(item.contains("DIAMOND_SWORD") && item.contains("Excalibur"), item);
		assertTrue(place.contains("x=1.5,y=70.0,z=-3.0") && place.contains("list [a, 2, 0.5]"), place);
		assertHas(server.run("script save"), "Saved the variables.");
		String saved = Files.readString(server.plugins().resolve("script.java/variables.yml"));
		assertTrue(saved.contains("test.loads: 1") && !saved.contains("memory"), saved);

		assertEquals(0, server.stop());
		assertTrue(server.allLines().stream().anyMatch(line -> line.contains("[Main] v3 unloaded")));
		server.start();
		// It printed these before "Done", so look back.
		List<String> restarted = server.allLines();
		assertHas(restarted, "[Vars] loads 2, memory false");
		assertEquals(2, restarted.stream().filter(line -> line.endsWith("[Vars] " + item)).count());
		assertEquals(2, restarted.stream().filter(line -> line.endsWith("[Vars] " + place)).count());
	}

	@Test
	@Order(21)
	void allScriptsLoadWhenTheServerStarts() {
		String loaded = server.allLines().stream().filter(line -> line.contains("[script.java] Loaded ")).toList().getLast();
		assertTrue(Pattern.compile("Loaded 4 scripts in \\d+ ms\\.$").matcher(loaded).find(), loaded);
		assertHas(server.run("script list"), "Loaded (4): Main, Tasks, Uses, Vars");
		assertEquals(2, loggedBy("Main", server.run("e2e x")).size());
	}

	@Test
	@Order(22)
	void reloadAllFollowsTheFolder() throws IOException {
		Files.delete(scripts.resolve("Tasks.java"));
		Files.delete(scripts.resolve("Uses.java"));
		script("Vars", "class Vars");
		script("Main", MAIN.replace("v1", "v4"));
		server.send("script reload all");
		server.waitFor("Vars.java line 1: reached end of file while parsing");
		String result = server.waitFor("Reloaded 1 script in ");
		assertTrue(result.endsWith(" 1 failed: Vars."), result);
		assertEquals(List.of("v4 event saw e2e x", "v4 command got x"), loggedBy("Main", server.run("e2e x")));
	}

	@Test
	@Order(23)
	void worksAfterBukkitsReload() {
		server.send("bukkit:reload confirm");
		server.waitFor("[Main] v4 unloaded");
		server.waitFor("Loaded 1 script in ");
		server.waitFor("Reload complete.");
		assertEquals(List.of("v4 event saw e2e x", "v4 command got x"), loggedBy("Main", server.run("e2e x")));
	}

	@Test
	@Order(24)
	void savingAScriptIsEnough() throws Exception {
		Files.delete(scripts.resolve("Vars.java"));
		Path config = scripts.resolveSibling("config.yml");
		Files.delete(config);
		server.send("script reload all");
		server.waitFor("Reloaded 1 script in ");
		assertTrue(Files.readString(config).contains("reload-on-save: true"));

		String text = """
				public class Saved extends Script {
					@Override
					public void load() {
						command("e2esaved", (sender, args) -> log(Words.HELLO + " 1"));
					}
				}
				""";
		Path words = scripts.resolveSibling("shared").resolve("Words.java");
		Files.writeString(words, "class Words { static final String HELLO = \"hello\"; }");
		script("Saved", text);
		server.waitFor("Reloaded the shared code and 1 script in ");
		assertEquals(List.of("hello 1"), loggedBy("Saved", server.run("e2esaved")));
		script("Saved", text.replace("1", "2"));
		server.waitFor("Reloaded Saved in ");
		assertEquals(List.of("hello 2"), loggedBy("Saved", server.run("e2esaved")));
		Files.writeString(words, "class Words { static final String HELLO = \"bye\"; }");
		server.waitFor("Reloaded the shared code and 1 script in ");
		assertEquals(List.of("bye 2"), loggedBy("Saved", server.run("e2esaved")));
		Files.delete(scripts.resolve("Saved.java"));
		server.waitFor("Saved.java is gone, so Saved was unloaded.");
		assertUnknown("e2esaved");
		Files.delete(words);
		server.waitFor("Reloaded the shared code in ");

		reloadOnSave(false);
		server.run("script reload all");
		server.waitFor("Reloaded 1 script in ");
		int before = server.allLines().size();
		script("Saved", text);
		Thread.sleep(2500);
		assertEquals(before, server.allLines().size(), String.join("\n", server.allLines().subList(before, server.allLines().size())));
		Files.delete(scripts.resolve("Saved.java"));
	}

	private static void reloadOnSave(boolean on) throws IOException {
		Path config = scripts.resolveSibling("config.yml");
		Files.createDirectories(config.getParent());
		Files.writeString(config, "reload-on-save: " + on + "\n");
	}

	@Test
	@Order(25)
	void everyExampleLoads() throws IOException {
		Files.createDirectory(scripts.resolve("examples"));
		Map<String, String> examples = Examples.all();
		// It uses LuckPerms, which isn't on this server.
		examples.remove("Rank");
		for (Map.Entry<String, String> example : examples.entrySet()) script("examples/" + example.getKey(), example.getValue());
		for (Map.Entry<String, String> file : Examples.shared().entrySet()) Files.writeString(scripts.resolveSibling(file.getKey() + ".java"), file.getValue());
		server.send("script reload all");
		String result = server.waitFor("]: Reloaded ");
		assertTrue(Pattern.compile("Reloaded " + (examples.size() + 1) + " scripts in \\d+ ms\\.$").matcher(result).find(), result);
	}

	/** Steve tries the ones for players, and the console the others. If one of them fails, the last test finds it in the log. */
	@Test
	@Order(26)
	void commandsOfExamplesRun() throws IOException {
		loadRobot();
		server.run("robot Steve join");
		server.run("robot Alex join");
		server.run("op Steve");
		List<String> problems = new ArrayList<>();
		for (String command : commandsInExamples("playerCommand")) {
			// These need a website and LuckPerms.
			if (List.of("wisdom", "rank").contains(command)) continue;
			server.run("robot Steve use " + withArguments(command));
			for (String heard : loggedBy("Robot", server.run("robot Steve heard"))) if (WRONG.matcher(heard).find()) problems.add(command + ": " + heard);
		}
		for (String command : commandsInExamples("command")) {
			String said = String.join("\n", server.run(withArguments(command)));
			if (WRONG.matcher(said).find()) problems.add(command + ": " + said);
		}
		assertEquals(List.of(), problems);
		// It takes 5 seconds, and in that time the timers of the other examples run too.
		server.send("start");
		server.waitFor("Go!");
	}

	private static final Pattern WRONG = Pattern.compile("Unknown or incomplete command|<--\\[HERE]|Use /\\w+|Something went wrong|don't have permission");

	private static List<String> commandsInExamples(String kind) throws IOException {
		String examples = String.join("\n", Examples.all().values());
		List<String> commands = Pattern.compile("(?<![.\\w])" + kind + "\\(\"(\\w+(?: [^\"]+)?)\"(?:, \"([^\"]*)\")?").matcher(examples).results()
				.map(found -> found.group(2) == null ? found.group(1) : (found.group(1) + " " + found.group(2)).strip()).distinct().toList();
		assertTrue(commands.size() > 20, commands.toString());
		return commands;
	}

	/** Turns "/timer <time> <what...>" into something that works. */
	private static String withArguments(String command) {
		return Pattern.compile("[<\\[](?:[^<>\\[\\]]*:)?([^<>\\[\\]]*)[>\\]]").matcher(command).replaceAll(argument -> switch (argument.group(1)) {
			case "player", "players", "entity", "targets" -> "Alex";
			case "amount", "number" -> "2";
			case "decimal" -> "2.5";
			case "item" -> "minecraft:bread";
			case "world" -> "world";
			case "location" -> "~ ~ ~";
			case "vector" -> "0,1,0";
			case "time" -> "1s";
			case String type when type.contains("..") && !type.endsWith("...") -> type.substring(type.indexOf("..") + 2);
			case String type when type.contains("|") -> type.substring(0, type.indexOf('|'));
			default -> "text";
		});
	}

	@Test
	@Order(27)
	void mistakesInTheDocsGiveTheErrorsThere() throws IOException {
		List<Examples.Mistake> mistakes = Examples.mistakes();
		assertTrue(mistakes.size() > 5, mistakes.toString());
		for (Examples.Mistake mistake : mistakes) {
			script("Hello", mistake.code());
			server.send("script reload Hello");
			Matcher command = Pattern.compile("\\(/(\\w+)\\)").matcher(mistake.says().getFirst());
			if (command.find()) {
				server.waitFor("oaded Hello in ");
				server.send(command.group(1));
			}
			for (String line : mistake.says()) server.waitFor("[script.java] " + line);
		}
	}

	@Test
	@Order(28)
	void nothingUnexpectedWasLogged() throws InterruptedException, IOException {
		assertEquals(0, server.stop());
		List<String> problems = new ArrayList<>();
		List<String> scriptErrors = new ArrayList<>();
		for (String entry : entries(server.allLines())) {
			String start = "ERROR]: [script.java] ";
			if (entry.contains(start)) {
				String firstLine = after(start, entry).lines().findFirst().orElseThrow();
				if (!firstLine.startsWith(" ")) scriptErrors.add(firstLine);
			} else if (entry.contains("failed main thread check: entity add")) {
				// Paper's own word about the mistake with async in the docs.
				continue;
			} else if (entry.contains("ERROR]") || entry.contains("Exception")
					|| (entry.contains("WARN]") && entry.contains("script.java") && !EXPECTED_WARNING.matcher(entry).find())) {
				problems.add(entry);
			}
		}
		assertEquals(List.of(), problems);
		List<String> expected = new ArrayList<>(List.of(
				"Error in shared/Bank.java line 5, called by Shop.java line 4 (/e2eshop): IllegalArgumentException: no loans",
				"shared/Bank.java line 7: cannot find symbol: variable amont",
				"/script run: cannot find symbol: method brodcast(String)",
				"Error in /script run (later): NullPointerException: Cannot invoke \"org.bukkit.World.getName()\""
						+ " because the return value of \"RunCode.world(String)\" is null",
				"Error in Main.java line 6 (/e2efail): NumberFormatException: For input string: \"x\"",
				"Main.java line 15: cannot find symbol: method lgo(String)",
				"Error in Main.java line 8 (load): ArithmeticException: / by zero",
				"Error in Half.java line 8 (load): NullPointerException: Cannot invoke \"org.bukkit.World.getSpawnLocation()\""
						+ " because the return value of \"Half.world(String)\" is null",
				"Vars.java line 1: reached end of file while parsing",
				"Vars.java line 1: reached end of file while parsing"));
		for (Examples.Mistake mistake : Examples.mistakes()) {
			expected.addAll(mistake.says().stream().filter(line -> !line.startsWith(" ")).toList());
		}
		assertEquals(expected, scriptErrors);
	}

	private static final Pattern EXPECTED_WARNING = Pattern.compile("1 failed: Vars\\.|The shared code didn't reload");

	/** Puts stack traces with the line they belong to. */
	private static List<String> entries(List<String> lines) {
		List<String> entries = new ArrayList<>();
		for (String line : lines) {
			if (line.startsWith("[") || entries.isEmpty()) entries.add(line);
			else entries.add(entries.removeLast() + "\n" + line);
		}
		return entries;
	}

	private static void loadRobot() throws IOException {
		load("Robot", Files.readString(Path.of("src/test/resources/Robot.java")));
	}

	private static void script(String name, String text) throws IOException {
		Files.writeString(scripts.resolve(name + ".java"), text);
	}

	private static void load(String name, String text) throws IOException {
		script(name, text);
		server.send("script reload " + name);
		server.waitFor("oaded " + name + " in ");
	}

	/** What a script wrote with log(). */
	private static List<String> loggedBy(String script, List<String> lines) {
		String start = "[script.java] [" + script + "] ";
		return new ArrayList<>(lines.stream().filter(line -> line.contains(start)).map(line -> after(start, line)).toList());
	}

	private static String after(String start, String line) {
		return line.substring(line.indexOf(start) + start.length());
	}

	private static void assertHas(List<String> lines, String text) {
		assertTrue(lines.stream().anyMatch(line -> line.contains(text)), () -> "No \"" + text + "\" in:\n" + String.join("\n", lines));
	}

	private static void assertUnknown(String command) {
		assertHas(server.run(command), "Unknown or incomplete command");
	}
}
