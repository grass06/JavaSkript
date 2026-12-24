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
wait 5 seconds
send "Now" to player
```
```java
later(seconds(5), () -> {
	send(player, "Now");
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
chance of 10%:
	send "Lucky!" to player
```
```java
if (Math.random() < 0.1) {
	send(player, "Lucky!");
}
```

```skript
set {_n} to random integer between 1 and 6
```
```java
int n = ThreadLocalRandom.current().nextInt(1, 7);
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
player.showTitle(Title.title(text("Hi"), text("")));
```

```skript
send action bar "Hi" to player
```
```java
player.sendActionBar(text("Hi"));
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

<!-- search: reload enable disable list save command folder permission admin off -->

Scripts load by themselves when you save them, and go away when you delete their file. Everyone with the permission `script.admin` sees in the chat how that went. Operators have it.

You also need it for these commands. `/sj` works too.

| Command | What it does |
|---|---|
| `/script reload <script>` | Loads a script again |
| `/script reload all` | Loads every script again, also the [shared code](script.md#shared-code) and the [settings](#settings) |
| `/script enable <script>` | Turns a disabled script on |
| `/script disable <script>` | Turns a script off |
| `/script list` | Shows which scripts run, which have an error and which are off |
| `/script run <code>` | Runs a bit of Java right away. See [try code](#try-code). |
| `/script save` | Saves the variables now. That also happens every 5 minutes and when the server stops. |

A script is off when its name, or the name of its folder, starts with `-`. Disabling a script puts that in front of its name.

Scripts can be in folders. `scripts/games/Parkour.java` is called `games/Parkour`, and `/script reload parkour` is enough when there's only one with that name.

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

<!-- search: config.yml option reload save automatic auto off operator run code -->

They're in `plugins/script.java/config.yml`. Use `/script reload all` after you change one.

| Setting | What it does |
|---|---|
| `reload-on-save` | With `true`, scripts load by themselves when you save them. With `false` you use `/script reload` for that. |
| `operators-can-run-code` | With `true`, every operator can use [`/script run`](#try-code). Only do this when you trust all of them with the computer your server runs on. |

## autocomplete

<!-- search: ide intellij idea vscode editor gradle suggestions -->

Any text editor works. An IDE like [IntelliJ IDEA](https://www.jetbrains.com/idea/) also suggests what you can type and shows mistakes right away. For that, save this as `plugins/script.java/build.gradle` and open the `script.java` folder in the IDE. It needs [Gradle](https://gradle.org), and most IDEs bring that along.

```gradle build.gradle
plugins {
	id 'java'
}

repositories {
	maven { url = 'https://repo.papermc.io/repository/maven-public/' }
}

dependencies {
	compileOnly 'io.papermc.paper:paper-api:26.2.build.135-stable'
	compileOnly fileTree('..') { include 'script.java-*.jar' }
}

java.toolchain.languageVersion = JavaLanguageVersion.of(25)
sourceSets.main.java.srcDirs = ['scripts', 'shared']
```

The IDE doesn't know that script.java imports the usual classes by itself, so it wants an `import` line for each of them, also for `dev.scriptjava.Script`. It adds them while you type. script.java doesn't mind those lines.
