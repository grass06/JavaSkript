# errors

What the most common errors mean, and how to fix them.

## how to read them

<!-- search: compile error line problem broken doesn't work syntax expected click -->

When you save a script with a mistake, you see in which file and line it is, in the chat and in the console. The old version of the script keeps running until you fix it.

```java wrong
playerCommand("hi", (player, args) -> {
	send(player, "<green>Hi!")
});
```

```text
Hello.java line 5: ';' expected
    send(player, "<green>Hi!")
                              ^
```

The `^` points at where it went wrong. In the chat that part is red, and a click on it [opens that line in the game](start.md#edit-scripts-in-the-game). When there's more than one error, start with the first: the others often come from it.

## cannot find symbol

<!-- search: symbol unknown typo import method class variable -->

Java doesn't know that name. Look for a typo, and mind capital letters. If it's a class, it may need an [`import`](script.md#imports). Classes of another script have to go to the [shared code](script.md#shared-code).

```java wrong
playerCommand("hi", (player, args) -> {
	sned(player, "<green>Hi!");
});
```

```text
Hello.java line 5: cannot find symbol: method sned(Player,String)
    sned(player, "<green>Hi!");
    ^
```

## effectively final

<!-- search: lambda final effectively local variable change counter -->

Code that runs later, like in a command, can't change a variable from around it.

```java wrong
int uses = 0;
command("count", (sender, args) -> uses++);
```

```text
Hello.java line 5: local variables referenced from a lambda expression must be final or effectively final
    command("count", (sender, args) -> uses++);
                                       ^
```

Make it a field, or use `vars` if it should stay after a reload.

```java
public class Count extends Script {
	private int uses;

	@Override
	public void load() {
		command("count", (sender, args) -> {
			uses++;
			send(sender, "Used " + uses + " times");
		});
	}
}
```

## unreported exception

<!-- search: ioexception must be caught or declared to be thrown throws try catch file read checked -->

Some things can go wrong at any time, like reading a file. Java wants to know what happens then.

```java wrong
import java.nio.file.Files;
import java.nio.file.Path;

public class Hello extends Script {
	@Override
	public void load() {
		command("fact", (sender, args) -> send(sender, random(facts())));
	}

	private List<String> facts() {
		return Files.readAllLines(Path.of("facts.txt"));
	}
}
```

```text
Hello.java line 11: unreported exception IOException; must be caught or declared to be thrown
    return Files.readAllLines(Path.of("facts.txt"));
                             ^
```

Write `throws Exception` behind the method, also if it's `load()`. When it goes wrong, you see that in the console, like all other errors. The code of a command, an event or a timer doesn't need it.

```java
import java.nio.file.Files;
import java.nio.file.Path;

public class Facts extends Script {
	@Override
	public void load() {
		command("fact", (sender, args) -> send(sender, random(facts())));
	}

	private List<String> facts() throws Exception {
		Path file = Path.of("facts.txt");
		return Files.exists(file) ? Files.readAllLines(file) : List.of("There are no facts yet.");
	}
}
```

## incompatible types

<!-- search: convert cast int long double string lossy conversion type -->

The value is of another type than the place where you put it.

```java wrong
int delay = seconds(5);
String coins = vars.getInt("coins");
```

```text
Hello.java line 4: incompatible types: possible lossy conversion from long to int
    int delay = seconds(5);
                       ^
Hello.java line 5: incompatible types: int cannot be converted to String
    String coins = vars.getInt("coins");
                              ^
```

Use the type that you get, or turn it into the other one.

```java
long delay = seconds(5);
String coins = "" + vars.getInt("coins");
int whole = (int) delay;
```

## null

<!-- search: nullpointerexception npe cannot invoke because is null -->

`null` means that there's nothing, and nothing can't do anything. The message says what it was.

```java wrong
command("where", (sender, args) -> {
	Player other = player("Nobody");
	send(sender, other.getName() + " is in " + other.getWorld().getName());
});
```

```text
Error in Hello.java line 6 (/where): NullPointerException: Cannot invoke "org.bukkit.entity.Player.getName()" because "other" is null
```

Check for it first.

```java
command("where", (sender, args) -> {
	Player other = player("Nobody");
	if (other == null) send(sender, "<red>They aren't online.");
	else send(sender, other.getName() + " is in " + other.getWorld().getName());
});
```

## index out of bounds

<!-- search: arrayindexoutofboundsexception args length missing argument -->

There are fewer words than you asked for. `args[0]` is only there when someone typed something after the command.

```java wrong
command("double", (sender, args) -> {
	send(sender, "That's " + Integer.parseInt(args[0]) * 2);
});
```

```text
Error in Hello.java line 5 (/double): ArrayIndexOutOfBoundsException: Index 0 out of bounds for length 0
```

Say what has to follow, like in [`commands/arguments`](commands.md#arguments). Then the code only runs when it's there.

```java
command("double", "<number>", (sender, args) -> {
	send(sender, "That's " + args.number("number") * 2);
});
```

Errors in a running script are in the console, and in the chat of everyone with the permission `script.admin`. Others only see that something went wrong with the command.

## wait

<!-- search: illegalmonitorstateexception current thread is not owner sleep pause delay -->

`wait` is in every Java class, but it's not the one from Skript.

```java wrong
command("ready", (sender, args) -> {
	send(sender, "Ready?");
	wait(seconds(3));
	send(sender, "Go!");
});
```

```text
Error in Hello.java line 6 (/ready): IllegalMonitorStateException: wait is for something else in Java. Use pause(...) in steps(() -> { ... }), or later(...).
```

Code can only wait in [`steps`](time.md#steps), and there it's called `pause`.

```java
command("ready", (sender, args) -> steps(() -> {
	send(sender, "Ready?");
	pause(seconds(3));
	send(sender, "Go!");
}));
```

Don't use `Thread.sleep` either. That stops the whole server.

## asynchronous

<!-- search: async thread main illegalstateexception sync -->

You did something in the world from another thread, in `async` or in a chat event. Put it in [`sync`](time.md#async).

```java wrong
async(() -> {
	World world = world("world");
	world.spawn(world.getSpawnLocation(), Cow.class);
});
```

```text
Error in Hello.java line 6 (async): IllegalStateException: Asynchronous entity add!
```

## lag

<!-- search: lag slow performance tps mspt time percent profiler timings heavy info -->

`/script info` shows how much of the server's time your scripts took in the last minute. With a name, you see what in that script it was:

```chat
<gold>Magnet was loaded 12 minutes ago.
<yellow>Events: <white>PlayerJoinEvent
<yellow>Running: <white>1 every
<gray>It takes 4.20% of the server's time:
  4.19% <gray>every (1200 times)
  0.01% <gray>PlayerJoinEvent (3 times)
```

At 100% there's no time left for anything else, and the server lags. Here it's a timer that runs in every tick. Mostly you don't need that:

```java
// 4 times a second is enough for a lot of things
every(ticks(5), () -> {
	for (Player player : players()) {
		if (player.isInWater()) actionBar(player, "<aqua>You're swimming");
	}
});
```

What has to wait for a file or a website goes in [`async`](time.md#async) or [`fetch`](server.md#websites), because the server goes on meanwhile.

## file name

<!-- search: public class should be declared in a file named name -->

The class and its file need the same name, with the same capital letters.

```java wrong
public class Helo extends Script {
	@Override
	public void load() {}
}
```

```text
Hello.java line 1: class Helo is public, should be declared in a file named Helo.java
```
