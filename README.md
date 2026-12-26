# script.java

Scripts like Skript's, but written in Java. Save a `.java` file in a folder, and it runs. You don't have to build
anything or restart the server.

```java
public class Welcome extends Script {
	@Override
	public void load() {
		on(PlayerJoinEvent.class, event -> send(event.getPlayer(), "<green>Welcome!"));

		playerCommand("hug", "<player>", (player, args) -> {
			broadcast(player.getName() + " hugged " + args.player("player").getName() + "!");
		}).cooldown(seconds(30));

		every(minutes(10), () -> broadcast("<gold>Don't forget to vote!"));
	}
}
```

- **Saving is enough.** The new version of a script runs right away, and the events, commands and timers of the old one
  are gone. If the new one has a mistake, the old one keeps running.
- **Errors tell you where.** You see the file and the line in the console and in the chat.
- **You can write in the game.** `/script edit` opens a script in a window, without a mod. It keeps the old versions.
- **Commands check what players type.** With `"<player> <amount>"` they get suggestions, and see what's wrong when they
  mistype. `"<targets> <location>"` works like in Minecraft's own commands, with `@e` and `~ ~ ~`.
- **Code can wait.** Between two lines you can `pause(seconds(3))`, or ask a player something and go on with the answer.
- **Menus and sidebars are short.** A chest with buttons in it takes about as many lines as it has buttons. The same goes
  for forms, boss bars, trades, name tags and chests to store things.
- **Your own items, enchantments, mobs and worlds.** Make an item that does something when you click with it, a book for
  the anvil, a boss with a health bar, or a world with your own terrain and your own sky.
- **Your own pictures and sounds.** Put them in a folder, and use them for items, armor, menus and in the chat. Players
  get them from your server while they join.
- **Areas know who's in them.** Protect one, keep fights out of it, or put all its blocks back after a game.
- **Games are ready to go.** `game("Spleef", 2, 8)` brings a lobby, a countdown, teams and a winner, and players get
  their own things back afterwards.
- **Variables are saved.** `vars` keeps numbers, text, lists, locations and items after a reload or a restart. Every
  player can have their own, and `vars.top("coins", 10)` is a top list.
- **Others can change the settings.** `setting("price", 100)` puts the price in a file, for people who don't write code.
- **Placeholders work.** Use the ones of PlaceholderAPI in your text, or make your own for other plugins.
- **Websites and Discord are close.** `fetch` gets something from a website, and `discord` writes in a channel.
- **Scripts can share code.** They all can use what's in the `shared` folder, and libraries from Maven Central.
- **There's a lot to start from.** `/script example` adds one of more than 30 whole scripts, like homes, a shop, land
  claims or a boss.
- **All of Paper is there.** You can use everything a plugin can, and the classes of other plugins too.

**[The docs](https://grass06.github.io/script.java/)** have an example for everything it can do, and show how the things
you know from Skript look in Java.

## Install

You need a [Paper](https://papermc.io) server, version 26.2 or newer. It has to run on a JDK, version 25 or newer. On a
Java without a compiler (a JRE), script.java says so in the console and turns itself off.

1. Download the jar from the [latest release](https://github.com/grass06/script.java/releases/latest) and put it in the
   `plugins` folder.
2. Restart the server.
3. Use `/script enable Welcome` to try the example. It's in `plugins/script.java/scripts/-Welcome.java`.

## Your first script

1. Make the file `plugins/script.java/scripts/Hello.java`. The class needs the same name as the file:

   ```java
   public class Hello extends Script {
   	@Override
   	public void load() {
   		command("hello", (sender, args) -> send(sender, "<aqua>Hi " + sender.getName() + "!"));
   	}
   }
   ```

2. Use `/hello`. script.java loads the script by itself when you save it.
3. Change something and save it again.

The usual Bukkit, Paper and Java classes are imported for you. Others need an `import` line, like in any Java file.

## Commands

You need the permission `script.admin` for these. Operators have it. `/sj` works too.

| Command | What it does |
|---|---|
| `/script reload <script>` | Loads a script again. When you save it that happens by itself, unless you turn that off in `config.yml`. |
| `/script reload all` | Loads every script again |
| `/script enable <script>` | Turns a disabled script on |
| `/script disable <script>` | Turns a script off |
| `/script list` | Shows which scripts run, which have an error and which are off |
| `/script info [script]` | Shows what a script has, and how much of the server's time it takes |
| `/script new <name>` | Makes a new script to start from |
| `/script example [name]` | Adds one of the [whole scripts](https://grass06.github.io/script.java/) of the docs, like homes or a shop |
| `/script get <link>` | Gets a script from a website, like GitHub or Pastebin. It's disabled until someone has read it. Only for people who can use `/script run`. |
| `/script edit <script> [line]` | Opens a script in a window in the game. Only for people who can use `/script run`. |
| `/script copy <here\|hand\|block\|area>` | Gives you the code for a place, an item, a block or an area in the game |
| `/script events` | Shows for 10 seconds which events happen while you do something in the game |
| `/script item <name> [player]` | Gives someone an item that a script made |
| `/script enchant <name> [level] [player]` | Puts an enchantment that a script made on what someone holds |
| `/script mob <name> [player]` | Spawns a mob that a script made |
| `/script run <code>` | Runs a bit of Java right away. Only the console can do that, until you change it in `config.yml`. |
| `/script save` | Saves the variables now. That also happens every 5 minutes and when the server stops. |

A script is off when its name, or the name of its folder, starts with `-`.

## Good to know

- A script can do everything the server can. Only use scripts you trust.
- A reload starts a script from zero, so its fields are empty again. Keep what has to stay in `vars`.
- Use script.java's own `on`, `command`, `later`, `every`, `repeat` and `async`. What you register directly with Bukkit
  doesn't go away on a reload.

## Build it yourself

You need JDK 25.

```
./gradlew build
```

The jar is in `build/libs`. `./gradlew e2eTest` tries it on a real Paper server, which means you accept the
[Minecraft EULA](https://aka.ms/MinecraftEULA). Pick another version with `-Ppaper=26.2`.

## License

[MIT](LICENSE): you can use, change and share it, also in your own projects, as long as the license text stays with it.
The docs page has two parts from others that keep their own free licenses, the [font](docs/public/fonts/LICENSE.txt)
and the [animated components](docs/src/ui/LICENSE).
