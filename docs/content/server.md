# server

Console commands, the server list and other plugins.

## run commands

<!-- search: console execute dispatch performcommand give sudo -->

`console` runs a command as the console, and `performCommand` as a player.

```java
playerCommand("starter", (player, args) -> {
	console("give " + player.getName() + " bread 16");
	player.performCommand("rules");
});
```

Don't put what a player typed into a console command. They could write something like `@a` and reach everyone.

## server list

<!-- search: motd ping multiplayer players max description -->

What people see in their list of servers.

```java
on(ServerListPingEvent.class, event -> {
	event.motd(text("<gradient:#4DCDA4:#7AA2F7>My server</gradient>"
			+ "<newline><gray>Come in!"));
	event.setMaxPlayers(event.getNumPlayers() + 1);
});
```

## plugin

<!-- search: namespacedkey plugin javaplugin listener scheduler chunk ticket hide -->

Some of Bukkit's methods want to know which plugin is asking. Give them `plugin()`. Clean up in `unload()` what you do that way, because script.java doesn't know about it.

```java
public class KeepLoaded extends Script {
	@Override
	public void load() {
		// Keeps farms running in this chunk while nobody's there
		world("world").addPluginChunkTicket(0, 0, plugin());
	}

	@Override
	public void unload() {
		world("world").removePluginChunkTicket(0, 0, plugin());
	}
}
```

For events and timers, use `on`, `later`, `every` and `repeat` instead of Bukkit's own way. Those do stop by themselves.

## other plugins

<!-- search: api depend luckperms vault worldguard placeholderapi hook library -->

You can use the classes of every plugin on the server. Import them like others. This one needs [LuckPerms](https://luckperms.net).

```java
import net.luckperms.api.LuckPermsProvider;

public class Rank extends Script {
	@Override
	public void load() {
		playerCommand("rank", (player, args) -> {
			String rank = LuckPermsProvider.get().getUserManager()
					.getUser(player.getUniqueId()).getPrimaryGroup();
			send(player, "<gray>Your rank is <gold>" + rank);
		});
	}
}
```

Without that plugin the script doesn't load. The other scripts still do.
