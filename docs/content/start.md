# start

Install it, write your first script and see how Java compares to Skript.

## install

<!-- search: download jdk java version setup -->

You need a [Paper](https://papermc.io) server, version 26.2 or newer. It has to run on a JDK, version 25 or newer. That's a Java with a compiler in it, for example [Eclipse Temurin](https://adoptium.net).

1. Download the jar from the [latest release](https://github.com/grass06/script.java/releases/latest) and put it in the `plugins` folder.
2. Restart the server.
3. Use `/script enable Welcome` to try the example that comes with it. It's in `plugins/script.java/scripts/-Welcome.java`.

On a Java without a compiler (a JRE), script.java says so in the console and turns itself off.

## first script

<!-- search: hello reload save begin tutorial -->

Make the file `plugins/script.java/scripts/Hello.java` with this in it. The class needs the same name as the file.

```java
public class Hello extends Script {
	@Override
	public void load() {
		command("hello", (sender, args) -> send(sender, "<aqua>Hi " + sender.getName() + "!"));
	}
}
```

Save it and use `/hello`. Change something and save it again: the old version is gone and the new one runs. You don't need a command for that.

`/script new Shop` makes a file like this for you, and `/script example` has [whole scripts](scripts.md#homesjava) that you can add.

`load()` runs when the script loads. In there you say which events, commands and timers it has. **The short examples go in there.** Choose "whole script" above one to get the complete file. The ones with a file name are complete already.

## from skript

<!-- search: convert translate sk difference same -->

What you know from Skript, and how it looks in Java. The lines with a `player` go in an event or a command that has one.

```skript
on join:
	send "&aHi" to player
```
```java
on(PlayerJoinEvent.class, event -> {
	send(event.getPlayer(), "<green>Hi");
});
```

```skript
on right click holding stick:
	send "Zap!" to player
```
```java
on(PlayerInteractEvent.class, event -> {
	if (!event.getAction().isRightClick() || event.getMaterial() != Material.STICK) return;
	send(event.getPlayer(), "Zap!");
});
```

```skript
command /hi:
	trigger:
		send "Hi" to sender
```
```java
command("hi", (sender, args) -> {
	send(sender, "Hi");
});
```

```skript
command /praise <player> <text>:
	cooldown: 30 seconds
	trigger:
		send arg-2 to arg-1
```
```java
playerCommand("praise", "<player> <text...>", (player, args) -> {
	send(args.player("player"), escape(args.text("text")));
}).cooldown(seconds(30));
```

```skript
every 10 minutes:
	broadcast "Vote!"
```
```java
every(minutes(10), () -> {
	broadcast("Vote!");
});
```

```skript
send "Ready?" to player
wait 5 seconds
send "Go!" to player
```
```java
steps(() -> {
	send(player, "Ready?");
	pause(seconds(5));
	send(player, "Go!");
});
```

```skript
loop 5 times:
	send "%loop-number%" to player
	wait 1 second
```
```java
repeat(5, seconds(1), i -> {
	send(player, "" + (i + 1));
});
```

```skript
set {_lives} to 3
```
```java
int lives = 3;
```

```skript
set {coins::%player's uuid%} to 10
```
```java
vars.of(player).set("coins", 10);
```

```skript
add 5 to {coins::%player's uuid%}
```
```java
vars.of(player).add("coins", 5);
```

```skript
set {_c} to {coins::%player's uuid%}
```
```java
int c = vars.of(player).getInt("coins");
```

```skript
add 5 to player's balance
```
```java
money(player).add(5);
```

```skript
if player's balance is at least 50:
	remove 50 from player's balance
	give player a diamond
```
```java
if (money(player).take(50)) {
	player.give(ItemStack.of(Material.DIAMOND));
}
```

```skript
set {warps::spawn} to player's location
```
```java
vars.set("warps.spawn", player.getLocation());
```

```skript
delete {coins::*}
```
```java
vars.delete("coins");
```

```skript
loop {warps::*}:
	send loop-index to player
```
```java
for (String warp : vars.keys("warps")) {
	send(player, warp);
}
```

```skript
loop all players:
	heal loop-player
```
```java
for (Player other : players()) {
	other.heal(20);
}
```

```skript
if player has permission "vip":
	send "VIP!" to player
```
```java
if (player.hasPermission("vip")) {
	send(player, "VIP!");
}
```

```skript
if {spawn} is not set:
	send "Where?" to player
```
```java
if (!vars.has("spawn")) {
	send(player, "Where?");
}
```

```skript
if player's world is "world":
	send "Home" to player
```
```java
if (player.getWorld().getName().equals("world")) {
	send(player, "Home");
}
```

```skript
loop blocks in radius 5 around player:
	if loop-block is stone:
		set loop-block to gold block
```
```java
for (Block block : area(player.getLocation(), 5).blocks()) {
	if (block.getType() == Material.STONE) {
		block.setType(Material.GOLD_BLOCK);
	}
}
```

```skript
loop all zombies in radius 10 around player:
	kill loop-entity
```
```java
for (Zombie zombie : player.getLocation().getNearbyEntitiesByType(Zombie.class, 10)) {
	zombie.setHealth(0);
}
```

```skript
chance of 10%:
	send "Lucky!" to player
```
```java
if (chance(10)) {
	send(player, "Lucky!");
}
```

```skript
set {_n} to random integer between 1 and 6
```
```java
int n = random(1, 6);
```

```skript
set {_winner} to a random element out of all players
```
```java
Player winner = random(players());
```

```skript
cancel event
```
```java
event.setCancelled(true);
```

```skript
stop
```
```java
return;
```

```skript
give player 3 diamonds
```
```java
player.give(ItemStack.of(Material.DIAMOND, 3));
```

```skript
teleport player to {spawn}
```
```java
player.teleport(vars.getLocation("spawn"));
```

```skript
set player's gamemode to creative
```
```java
player.setGameMode(GameMode.CREATIVE);
```

```skript
send title "Hi" to player
```
```java
title(player, "Hi", "");
```

```skript
send action bar "Hi" to player
```
```java
actionBar(player, "Hi");
```

```skript
spawn zombie at player
```
```java
player.getWorld().spawn(player.getLocation(), Zombie.class);
```

```skript
set block at player to stone
```
```java
player.getLocation().getBlock().setType(Material.STONE);
```

```skript
set {_b} to player's targeted block
```
```java
Block b = player.getTargetBlockExact(5);
```

```skript
damage player by 2 hearts
```
```java
player.damage(4);
```

```skript
set player's walk speed to 0.4
```
```java
player.setWalkSpeed(0.4f);
```

```skript
push player upwards at speed 1
```
```java
player.setVelocity(new Vector(0, 1, 0));
```

```skript
apply potion of speed of tier 2 to player for 10 seconds
```
```java
effect(player, PotionEffectType.SPEED, seconds(10), 2);
```

```skript
play sound "entity.player.levelup" to player
```
```java
sound(player, Sound.ENTITY_PLAYER_LEVELUP);
```

```skript
send formatted "<cmd:/spawn>Click me" to player
```
```java
send(player, "<click:run_command:'/spawn'>Click me");
```

```skript
open chest inventory with 1 row named "Shop" to player
```
```java
menu("Shop", 1).open(player);
```

```skript
execute console command "say hi"
```
```java
console("say hi");
```

```skript
make player execute command "spawn"
```
```java
player.performCommand("spawn");
```

## java basics

<!-- search: int string boolean if else for loop method function text number compare -->

Everything between `{` and `}` belongs together, and every line that does something ends with `;`. This script has most of what you need to start.

```java
public class Basics extends Script {
	@Override
	public void load() {
		playerCommand("basics", (player, args) -> {
			// Things with a name. The word in front says what fits in it.
			int lives = 3;
			double speed = 1.5;
			boolean open = true;
			String name = player.getName();

			// Text and numbers go together with +
			send(player, name + " has " + lives + " lives and speed " + speed);

			// == is for numbers. To compare text, use equals.
			if (lives == 3 && name.equals("Steve")) {
				send(player, "Hi Steve!");
			} else if (lives > 3 || !open) {
				send(player, "This is about something else");
			}

			// Counts from 1 to 3
			for (int i = 1; i <= 3; i++) {
				send(player, "Number " + i);
			}

			// Goes through a list
			for (String word : List.of("red", "green", "blue")) {
				send(player, shout(word));
			}
		});
	}

	// Your own method, like a function in Skript
	private String shout(String text) {
		return text.toUpperCase() + "!!!";
	}
}
```

## manage scripts

<!-- search: reload enable disable list info new example get edit events enchant save command folder permission admin off -->

Scripts load by themselves when you save them, and go away when you delete their file. Everyone with the permission `script.admin` sees in the chat how that went. Operators have it.

You also need it for these commands. `/sj` works too.

| Command | What it does |
|---|---|
| `/script reload <script>` | Loads a script again |
| `/script reload all` | Loads every script again, also the [shared code](script.md#shared-code) and [`config.yml`](#settings) |
| `/script enable <script>` | Turns a disabled script on |
| `/script disable <script>` | Turns a script off |
| `/script list` | Shows which scripts run, which have an error and which are off. Click on one to see more. |
| `/script info [script]` | Shows which commands, events and timers a script has, and how much [time it takes](errors.md#lag) |
| `/script new <name>` | Makes a new script with a command in it, to start from |
| `/script example [name]` | Adds one of the [whole scripts](scripts.md#homesjava). Without a name, it shows which ones there are. |
| `/script get <link>` | Gets a script from a website. See [scripts from a website](#scripts-from-a-website). |
| `/script edit <script> [line]` | Opens a script in the game. See [edit scripts in the game](#edit-scripts-in-the-game). |
| `/script copy <what>` | Gives you the code for a place, an item, a block or an area. See [copy from the game](#copy-from-the-game). |
| `/script events` | Shows for 10 seconds which events happen while you do something in the game. See [find an event](events.md#find-an-event). |
| `/script item <name> [player]` | Gives someone [an item that a script made](items.md#your-own-item) |
| `/script enchant <name> [level] [player]` | Puts [an enchantment that a script made](items.md#your-own-enchantment) on what someone holds |
| `/script mob <name> [player]` | Spawns [a mob that a script made](world.md#your-own-mob) |
| `/script run <code>` | Runs a bit of Java right away. See [try code](#try-code). |
| `/script save` | Saves the variables now. That also happens every 5 minutes and when the server stops. |

A script is off when its name, or the name of its folder, starts with `-`. Disabling a script puts that in front of its name.

Scripts can be in folders. `scripts/games/Parkour.java` is called `games/Parkour`, and `/script reload parkour` is enough when there's only one with that name.

## edit scripts in the game

<!-- search: edit editor ingame window dialog write type code without computer undo old version history mistake click line phone mod -->

`/script edit` opens a script in a window in the game. You don't need a mod for that.

| You type | What opens |
|---|---|
| `/script edit shop` | The script `Shop` |
| `/script edit shop 25` | The same, but it goes to line 25 |
| `/script edit shared/Money` | [Shared code](script.md#shared-code) |
| `/script edit settings/Shop` | [The settings](script.md#settings) of that script |
| `/script edit config.yml` | [The settings](#settings) of script.java itself, and `texts.yml` works too |

| In the window | What it does |
|---|---|
| Save | Loads the script again. When there's a mistake in it, the window comes back and says what's wrong. |
| Old versions | Shows how the file was before someone saved it here, up to 10 times back |
| Close | Closes it, just like Escape. When you changed something, it asks first. |
| Lines 200 to 400 | Goes to another part of a long file. What you changed is still there when you save. |

The Tab key goes to the next button there. Type 4 spaces instead: in the file they become a tab.

In the chat you can click on an error, and then that line opens.

At first nobody can use it, for the same reason as [`/script run`](#try-code): change [`operators-can-run-code`](#settings), or give someone the permission `script.run`.

## scripts from a website

<!-- search: download link url github gist gitlab pastebin pastes import share friend raw install someone else -->

`/script get <link>` saves a script that someone put on a website. Copy the link of the page where you see the code:

| On | The link looks like |
|---|---|
| GitHub | `https://github.com/someone/scripts/blob/main/Shop.java` |
| Gist | `https://gist.github.com/someone/0a1b2c3d4e5f` |
| GitLab | `https://gitlab.com/someone/scripts/-/blob/main/Shop.java` |
| Pastebin | `https://pastebin.com/AbC12345` |
| pastes.dev | `https://pastes.dev/AbC12345` |
| Other sites | The link of the code alone. It's often behind a button called "Raw". |

The script is disabled at first, because code from others can do anything on your server's computer. Click on the message in the chat to read it. When it's fine, use `/script enable`.

Only people who can use [`/script edit`](#edit-scripts-in-the-game) can use this.

## copy from the game

<!-- search: coordinates location position where am i wand select selection corners f3 clipboard paste give nbt components block data -->

You don't have to write down coordinates. Use one of these in the game, click on the text in the chat, and paste it in your script.

| You type | You get the code for |
|---|---|
| `/script copy here` | The place where you stand, like `new Location(world("world"), 10.5, 64, 3.5, 90, 0)` |
| `/script copy hand` | The item that you hold, with its name, enchantments and everything else |
| `/script copy block` | The block that you look at |
| `/script copy area` | An [area](world.md#areas), like `area(world("world"), 0, 60, 0, 30, 100, 30)`. Click on two blocks that are its corners. |

## try code

<!-- search: run eval evaluate effect command test debug execute quick console -->

`/script run` runs a bit of Java right away, without a file. It can do everything a script can. `sender` is who typed it, and `player` too when that's a player.

| You type | What it does |
|---|---|
| `/script run 1 + 2` | Says `= 3` |
| `/script run player.getLocation()` | Shows exactly where you are |
| `/script run vars.of(player).getInt("coins")` | Shows what's in a variable |
| `/script run player.heal(20); player.setFoodLevel(20)` | Does one thing after the other |
| `/script run broadcast("<rainbow>Hello!")` | Lets you see how that looks |
| `/script run on(BlockBreakEvent.class, event -> log(event.getBlock()))` | Writes every broken block to the console, until the next `/script run` |

A timer, an event or a command that it starts stays until you run something else. `/script run` with nothing after it only stops that.

At first it only works in the console. Code can do anything on the computer your server runs on, and operators normally can't. To use it in the game, change [`operators-can-run-code`](#settings), or give someone the permission `script.run`.

## settings

<!-- search: config.yml option reload save automatic auto off operator run code backup library money -->

These are for script.java itself. They're in `plugins/script.java/config.yml`. Use `/script reload all` after you change one. Scripts have [their own settings](script.md#settings).

| Setting | What it does |
|---|---|
| `reload-on-save` | With `true`, scripts load by themselves when you save them. With `false` you use `/script reload` for that. |
| `operators-can-run-code` | With `true`, every operator can use [`/script run`](#try-code), [`/script edit`](#edit-scripts-in-the-game) and [`/script get`](#scripts-from-a-website). Only do this when you trust all of them with the computer your server runs on. |
| `backups` | How many [backups of the variables](variables.md#backups) there are. A new one is made every day, and the oldest one goes away. With 0 there are none. |
| `money` | How [money](players.md#money) looks, like `$<amount>` or `<amount> coins` |
| `pack-required`, `web-port` and `web-address` | [How players get your pictures and sounds](textures.md#how-players-get-it) |
| `libraries` | Which [libraries](script.md#libraries) scripts can use. They're downloaded by themselves. |

## your own language

<!-- search: translate translation texts.yml message no permission cooldown wrong usage german french dutch spanish polish locale change text color -->

Some of what players read comes from script.java itself, for example when they use a command in the wrong way. All of that is in `plugins/script.java/texts.yml`. You can write it in your own language, or give it other colors. It counts as soon as you save the file.

```yaml texts.yml
commands:
  no-permission: <red>Das darfst du nicht.
  cooldown: <gold><command> geht erst in <time> wieder.
times:
  minute: Minute
  minutes: Minuten
```

`<command>`, `<time>` and `<word>` turn into something else, so keep those. A line that you delete comes back in English.

The words for times are also the ones that [`timeText`](time.md#cooldown) uses in your scripts. "Yes", "No" and the names of pages are in the language that each player has in their game.

## autocomplete

<!-- search: ide intellij idea vscode editor gradle suggestions -->

Any text editor works. An IDE like [IntelliJ IDEA](https://www.jetbrains.com/idea/) also suggests what you can type and shows mistakes right away. For that, save this as `plugins/script.java/build.gradle` and open the `script.java` folder in the IDE. It needs [Gradle](https://gradle.org), and most IDEs bring that along.

```gradle build.gradle
plugins {
	id 'java'
}

repositories {
	mavenCentral()
	maven { url = 'https://repo.papermc.io/repository/maven-public/' }
}

dependencies {
	compileOnly 'io.papermc.paper:paper-api:26.2.build.135-stable'
	compileOnly fileTree('..') { include 'script.java-*.jar' }
	// Your libraries. For the ones in config.yml, add lines like this:
	// compileOnly 'net.objecthunter:exp4j:0.4.8'
	compileOnly fileTree('libraries') { include '**/*.jar' }
}

java.toolchain.languageVersion = JavaLanguageVersion.of(25)
sourceSets.main.java.srcDirs = ['scripts', 'shared']
```

The IDE doesn't know that script.java imports the usual classes by itself, so it wants an `import` line for each of them, also for `dev.scriptjava.Script`. It adds them while you type. script.java doesn't mind those lines.
