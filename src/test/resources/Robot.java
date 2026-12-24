import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.RootCommandNode;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.papermc.paper.adventure.PaperAdventure;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.inventory.ContainerInput;

/** Players without a game. The tests on a real server let them join, use commands and click, and ask what they see. */
public class Robot extends Script {
	private final Map<String, Game> games = new HashMap<>();

	@Override
	public void load() {
		command("robot", "<name> <do:join|leave|use|types|click|sees|heard> [what...]", (sender, args) -> {
			String name = args.text("name");
			String what = args.text("what", "");
			Game game = games.computeIfAbsent(name, Game::new);
			switch (args.text("do")) {
				case "join" -> game.join();
				case "leave" -> game.leave();
				case "use" -> player(name).chat("/" + what);
				case "types" -> {
					// The console leaves out spaces at the end.
					String line = what.replace('_', ' ');
					game.type(line);
					whenSuggested(game, 20, () -> log(name + " types " + what + ": " + (game.accepts(line) ? "fits" : "red") + " " + game.suggestions()));
				}
				case "click" -> game.click(what.split(" "));
				case "sees" -> log(name + " sees " + game.look());
				case "heard" -> game.listen().forEach(message -> log(name + " heard " + message));
			}
		});
	}

	/** The server takes its time to think of them. When there are none, newer versions don't answer at all. */
	private void whenSuggested(Game game, int ticks, Runnable body) {
		later(1, () -> {
			game.tick();
			if (ticks == 0 || !game.suggestions().isEmpty()) body.run();
			else whenSuggested(game, ticks - 1, body);
		});
	}
}

/** What a player's game would know. */
class Game {
	/** Makes the game's own tree of commands. It isn't the same type on all versions of Minecraft. */
	private static final Object COMMAND_BUILDER = Proxy.newProxyInstance(Game.class.getClassLoader(),
			new Class<?>[] {ClientboundCommandsPacket.NodeBuilder.class}, (_, method, args) -> switch (method.getName()) {
				case "createLiteral" -> LiteralArgumentBuilder.literal((String) args[0]);
				case "createArgument" -> RequiredArgumentBuilder.argument((String) args[0], (ArgumentType<?>) args[1]);
				case "configure" -> (boolean) args[1] ? ((ArgumentBuilder<?, ?>) args[0]).executes(_ -> 0) : args[0];
				default -> throw new UnsupportedOperationException(method.toString());
			});

	private final GameProfile profile;
	private ServerPlayer player;
	private EmbeddedChannel channel;

	private String screen = "nothing";
	private String sidebar = "";
	private final Map<String, String> titles = new HashMap<>();
	/** The scores and texts of each line, by the name of what they belong to. */
	private final Map<String, Map<String, Map.Entry<Integer, String>>> lines = new HashMap<>();
	/** How often something on the sidebar changed since the last time. */
	private int changes;
	private final List<String> chat = new ArrayList<>();
	/** The commands that it knows, to show what's right while someone types. */
	private CommandDispatcher<Object> commands = new CommandDispatcher<>();
	private List<String> suggestions = List.of();
	private int questions;

	Game(String name) {
		profile = new GameProfile(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes()), name);
	}

	void join() {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
		MinecraftServer server = MinecraftServer.getServer();
		player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		channel = new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
	}

	void leave() {
		MinecraftServer.getServer().getPlayerList().remove(player);
	}

	/** "13 left", "13 right" or "13 shift". */
	void click(String[] how) {
		ContainerInput kind = how[1].equals("shift") ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP;
		player.connection.handleContainerClick(new ServerboundContainerClickPacket(player.containerMenu.containerId,
				player.containerMenu.getStateId(), Short.parseShort(how[0]), (byte) (how[1].equals("right") ? 1 : 0), kind,
				Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
	}

	void type(String line) {
		suggestions = List.of();
		player.connection.handleCustomCommandSuggestions(new ServerboundCommandSuggestionPacket(++questions, "/" + line));
	}

	/** Since 26.3, suggestions are made while the server ticks the player's connection. It doesn't know about this one. */
	void tick() {
		try {
			for (Field field : player.connection.getClass().getDeclaredFields()) {
				if (!field.getName().equals("commandSuggestionsProvider")) continue;
				field.setAccessible(true);
				field.getType().getMethod("tick").invoke(field.get(player.connection));
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Otherwise it turns red while the player types. */
	boolean accepts(String line) {
		receiveAll();
		ParseResults<Object> parsed = commands.parse(line, source());
		return !parsed.getReader().canRead() && parsed.getExceptions().isEmpty() && parsed.getContext().getCommand() != null;
	}

	/** What Minecraft's own types of arguments want to know. */
	private Object source() {
		try {
			return Class.forName("net.minecraft.commands.ServerPlayerSuggestionContext").getConstructor(ServerPlayer.class).newInstance(player);
		} catch (ClassNotFoundException before26_4) {
			return player.createCommandSourceStack();
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** What the server suggested for what was typed last. */
	List<String> suggestions() {
		receiveAll();
		return suggestions;
	}

	/** "Shop" or "nothing", then "Title: line, line" when there's a sidebar, and how much of that was sent just now. */
	String look() {
		changes = 0;
		receiveAll();
		String text = screen;
		if (titles.containsKey(sidebar)) {
			text += " | " + titles.get(sidebar) + ": " + lines.get(sidebar).values().stream()
					.sorted(Map.Entry.<Integer, String>comparingByKey().reversed()).map(Map.Entry::getValue).collect(Collectors.joining(", "));
		}
		return text + " | " + changes;
	}

	/** The messages since the last time. */
	List<String> listen() {
		receiveAll();
		List<String> heard = List.copyOf(chat);
		chat.clear();
		return heard;
	}

	private void receiveAll() {
		channel.flushOutbound();
		for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) receive(packet);
	}

	private void receive(Object packet) {
		switch (packet) {
			case ClientboundSystemChatPacket message -> chat.add(plain(message.content()));
			case ClientboundCommandSuggestionsPacket suggested when suggested.id() == questions ->
					suggestions = suggested.suggestions().stream().map(ClientboundCommandSuggestionsPacket.Entry::text).toList();
			case ClientboundCommandsPacket sent -> {
				// A real game gets it over the network.
				FriendlyByteBuf bytes = new FriendlyByteBuf(Unpooled.buffer());
				ClientboundCommandsPacket.STREAM_CODEC.encode(bytes, sent);
				commands = new CommandDispatcher<>(commandsIn(ClientboundCommandsPacket.STREAM_CODEC.decode(bytes)));
			}
			case ClientboundOpenScreenPacket open -> screen = plain(open.getTitle());
			case ClientboundContainerClosePacket _ -> screen = "nothing";
			case ClientboundSetObjectivePacket objective -> {
				changes++;
				String name = objective.getObjectiveName();
				if (objective.getMethod() == ClientboundSetObjectivePacket.METHOD_REMOVE) {
					titles.remove(name);
					lines.remove(name);
				} else {
					titles.put(name, plain(objective.getDisplayName()));
					lines.putIfAbsent(name, new HashMap<>());
				}
			}
			case ClientboundSetDisplayObjectivePacket display -> {
				changes++;
				if (display.getSlot() == net.minecraft.world.scores.DisplaySlot.SIDEBAR) sidebar = display.getObjectiveName();
			}
			case ClientboundSetScorePacket score -> {
				changes++;
				String text = score.display().map(this::plain).orElse(score.owner());
				lines.get(score.objectiveName()).put(score.owner(), Map.entry(score.score(), text));
			}
			case ClientboundResetScorePacket reset -> {
				changes++;
				// Without a name it's for all of them.
				if (reset.objectiveName() == null) lines.values().forEach(scores -> scores.remove(reset.owner()));
				else lines.get(reset.objectiveName()).remove(reset.owner());
			}
			default -> {}
		}
	}

	@SuppressWarnings("unchecked")
	private static RootCommandNode<Object> commandsIn(ClientboundCommandsPacket packet) {
		Class<?> packets = ClientboundCommandsPacket.class;
		Class<?> builders = ClientboundCommandsPacket.NodeBuilder.class;
		try {
			try {
				return (RootCommandNode<Object>) packets.getMethod("getRoot", builders).invoke(packet, COMMAND_BUILDER);
			} catch (NoSuchMethodException before26_4) {
				MinecraftServer server = MinecraftServer.getServer();
				Object context = CommandBuildContext.class.getMethod("simple", HolderLookup.Provider.class, FeatureFlagSet.class)
						.invoke(null, server.registryAccess(), server.getWorldData().enabledFeatures());
				return (RootCommandNode<Object>) packets.getMethod("getRoot", CommandBuildContext.class, builders)
						.invoke(packet, context, COMMAND_BUILDER);
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private String plain(net.minecraft.network.chat.Component text) {
		return PlainTextComponentSerializer.plainText().serialize(PaperAdventure.asAdventure(text));
	}
}
