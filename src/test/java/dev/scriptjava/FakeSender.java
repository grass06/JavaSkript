package dev.scriptjava;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.resource.ResourcePackStatus;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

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
	/** Everything else on the screen, like "title Hi|there 10+70+20". The numbers are ticks. */
	final List<String> shown = new ArrayList<>();
	final List<BossBar> bossBars = new ArrayList<>();
	/** The question about a resource pack that came last, and the address that this one joined with. */
	ResourcePackRequest pack;
	InetSocketAddress joined;
	/** Players this one can't see. */
	final Set<Player> hidden = new HashSet<>();
	boolean online = true;
	boolean dead;
	boolean op;
	Location place = new Location(null, 0, 64, 0);
	GameMode mode = GameMode.SURVIVAL;
	int food = 20;
	/** What this one holds, and what's in the other hand. */
	ItemStack hand;
	ItemStack otherHand;
	/** What this one wears. */
	final List<ItemStack> armor = new ArrayList<>();
	/** What the mouse holds while an inventory is open. */
	ItemStack cursor;
	final ItemStack[] hotbar = new ItemStack[9];
	/** Whether another plugin says no when something opens. */
	boolean canOpen = true;
	/** The block in the middle of the screen, or null. */
	Block lookingAt;
	final List<Location> particles = new ArrayList<>();
	/** What's open on the screen. When it's no menu, it's the player's own inventory. */
	FakeInventory open = new FakeInventory(null, 5, null);
	private final UUID id = UUID.randomUUID();
	private final FakeData data = new FakeData();
	private final String name;
	/** Null when it may do everything. */
	final Set<String> permissions;
	private CommandSender sender;

	private FakeSender(String name, Set<String> permissions) {
		this.name = name;
		this.permissions = permissions;
	}

	static FakeSender player(String name, String... permissions) {
		return make(new FakeSender(name, new HashSet<>(Set.of(permissions))), Player.class);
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

	PlayerDeathEvent death() {
		return new PlayerDeathEvent(player(), null, new ArrayList<>(), 0, Component.empty(), true);
	}

	/** What the game says about the resource pack. */
	void answerPack(ResourcePackStatus status) {
		pack.callback().packEventReceived(pack.packs().getFirst().id(), status, sender);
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
			case "getPersistentDataContainer" -> {
				return data.container();
			}
			case "canSee" -> {
				return !hidden.contains(args[0]);
			}
			case "isOnline", "isConnected" -> {
				return online;
			}
			case "isDead" -> {
				return dead;
			}
			case "isOp" -> {
				return op;
			}
			case "getLocation", "getEyeLocation" -> {
				return place.clone();
			}
			case "getWorld" -> {
				return place.getWorld();
			}
			case "getX" -> {
				return place.getX();
			}
			case "getY" -> {
				return place.getY();
			}
			case "getZ" -> {
				return place.getZ();
			}
			case "getTargetBlockExact" -> {
				return lookingAt;
			}
			case "spawnParticle" -> {
				particles.add(new Location(place.getWorld(), (double) args[1], (double) args[2], (double) args[3]));
				return null;
			}
			case "getFoodLevel" -> {
				return food;
			}
			case "teleport" -> {
				place = ((Location) args[0]).clone();
				return true;
			}
			case "getYaw" -> {
				return place.getYaw();
			}
			case "getPitch" -> {
				return place.getPitch();
			}
			case "getGameMode" -> {
				return mode;
			}
			case "setGameMode" -> {
				mode = (GameMode) args[0];
				return null;
			}
			case "openInventory" -> {
				if (!canOpen) return null;
				open.viewers.remove(player());
				open = (FakeInventory) Proxy.getInvocationHandler(args[0]);
				open.viewers.add(player());
				return open.openedBy(this);
			}
			case "getOpenInventory" -> {
				return open.openedBy(this);
			}
			case "closeInventory" -> {
				open.viewers.remove(player());
				open = new FakeInventory(null, 5, null);
				return null;
			}
			case "getInventory" -> {
				return Proxy.newProxyInstance(FakeSender.class.getClassLoader(), new Class<?>[] {PlayerInventory.class}, (_, asked, values) ->
						switch (asked.getName()) {
							case "getItemInMainHand" -> hand;
							case "getItemInOffHand" -> otherHand;
							case "getItem" -> hotbar[(int) values[0]];
							default -> throw new UnsupportedOperationException(asked.toString());
						});
			}
			case "give" -> {
				// The other methods with this name end up here.
				if (args.length == 2) {
					((Collection<?>) args[0]).forEach(item -> shown.add("got " + item));
					return null;
				}
			}
			case "setCooldown" -> {
				shown.add("cooldown " + args[0] + " " + args[1]);
				return null;
			}
			case "hashCode" -> {
				return System.identityHashCode(proxy);
			}
			case "equals" -> {
				return proxy == args[0];
			}
			case "showTitle" -> {
				Title title = (Title) args[0];
				Title.Times times = title.times();
				shown.add("title " + plain(title.title()) + "|" + plain(title.subtitle()) + " " + times.fadeIn().toMillis() / 50 + "+"
						+ times.stay().toMillis() / 50 + "+" + times.fadeOut().toMillis() / 50);
				return null;
			}
			case "openBook" -> {
				shown.add("book " + ((Book) args[0]).pages().stream().map(FakeSender::plain).toList());
				return null;
			}
			case "playSound" -> {
				Sound sound = (Sound) args[0];
				shown.add("sound " + sound.name().value() + " " + sound.volume() + " " + sound.pitch() + (args[1] == Sound.Emitter.self() ? " from " + name : ""));
				return null;
			}
			case "sendActionBar" -> {
				shown.add("action bar " + plain((Component) args[0]));
				return null;
			}
			case "sendPlayerListHeaderAndFooter" -> {
				shown.add("tab list " + plain((Component) args[0]) + "|" + plain((Component) args[1]));
				return null;
			}
			case "showBossBar" -> {
				bossBars.add((BossBar) args[0]);
				return null;
			}
			case "hideBossBar" -> {
				bossBars.remove((BossBar) args[0]);
				return null;
			}
			case "getVirtualHost" -> {
				return joined;
			}
			case "sendResourcePacks" -> {
				pack = (ResourcePackRequest) args[0];
				shown.add("pack " + pack.packs().getFirst().uri() + (pack.required() ? " required " : " ") + plain(pack.prompt()));
				return null;
			}
			case "removeResourcePacks" -> {
				shown.add("no pack");
				return null;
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
