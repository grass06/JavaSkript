package dev.scriptjava;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/** Someone who types commands and keeps what they're told. */
final class FakeSender implements InvocationHandler {
	/** Who uses a command, and where. */
	record Source(CommandSender getSender, Entity getExecutor, Location getLocation) implements CommandSourceStack {
		@Override
		public Player getPlayerOrThrow() {
			return (Player) getExecutor;
		}

		@Override
		public Entity getEntityOrThrow() {
			return getExecutor;
		}

		@Override
		public Source withLocation(Location location) {
			return new Source(getSender, getExecutor, location);
		}

		@Override
		public Source withExecutor(Entity executor) {
			return new Source(getSender, executor, getLocation);
		}
	}

	final List<Component> received = new ArrayList<>();
	/** Players this one can't see. */
	final Set<Player> hidden = new HashSet<>();
	boolean online = true;
	boolean op;
	/** What's open on the screen. When it's no menu, it's the player's own inventory. */
	FakeInventory open = new FakeInventory(null, 5, null);
	private final UUID id = UUID.randomUUID();
	private final String name;
	private final Set<String> permissions;
	private CommandSender sender;

	private FakeSender(String name, Set<String> permissions) {
		this.name = name;
		this.permissions = permissions;
	}

	static FakeSender player(String name, String... permissions) {
		return make(new FakeSender(name, Set.of(permissions)), Player.class);
	}

	static FakeSender console() {
		return make(new FakeSender("CONSOLE", null), ConsoleCommandSender.class);
	}

	private static FakeSender make(FakeSender fake, Class<? extends CommandSender> type) {
		fake.sender = (CommandSender) Proxy.newProxyInstance(FakeSender.class.getClassLoader(), new Class<?>[] {type}, fake);
		return fake;
	}

	static String plain(Component message) {
		return PlainTextComponentSerializer.plainText().serialize(message);
	}

	CommandSender sender() {
		return sender;
	}

	Player player() {
		return (Player) sender;
	}

	Source source() {
		return new Source(sender, sender instanceof Player player ? player : null, new Location(null, 0, 64, 0, 90, 10));
	}

	List<String> messages() {
		return received.stream().map(FakeSender::plain).toList();
	}

	@Override
	public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
		switch (method.getName()) {
			case "getName", "toString" -> {
				return name;
			}
			case "getUniqueId" -> {
				return id;
			}
			case "getPlayer" -> {
				return online ? player() : null;
			}
			case "canSee" -> {
				return !hidden.contains(args[0]);
			}
			case "isOnline" -> {
				return online;
			}
			case "isOp" -> {
				return op;
			}
			case "openInventory" -> {
				open = (FakeInventory) Proxy.getInvocationHandler(args[0]);
				return open.openedBy(player());
			}
			case "getOpenInventory" -> {
				return open.openedBy(player());
			}
			case "closeInventory" -> {
				open = new FakeInventory(null, 5, null);
				return null;
			}
			case "hashCode" -> {
				return System.identityHashCode(proxy);
			}
			case "equals" -> {
				return proxy == args[0];
			}
			case "hasPermission" -> {
				// The console may do everything.
				return permissions == null || permissions.contains(String.valueOf(args[0]));
			}
			case "sendMessage" -> {
				if (args.length == 1 && args[0] instanceof Component message) {
					received.add(message);
					return null;
				}
			}
			default -> {}
		}
		if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
		throw new UnsupportedOperationException(method.toString());
	}
}
