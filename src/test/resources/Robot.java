import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.papermc.paper.adventure.PaperAdventure;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minecraft.network.Connection;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.inventory.ContainerInput;

/** Players without a game. The tests on a real server let them join, use commands and click, and ask what they see. */
public class Robot extends Script {
	private final Map<String, Game> games = new HashMap<>();

	@Override
	public void load() {
		command("robot <name> <join|leave|use|click|sees|heard> [what...]", (sender, args) -> {
			Game game = games.computeIfAbsent(args[0], Game::new);
			switch (args[1]) {
				case "join" -> game.join();
				case "leave" -> game.leave();
				case "use" -> player(args[0]).performCommand(args[2]);
				case "click" -> game.click(args[2].split(" "));
				case "sees" -> log(args[0] + " sees " + game.look());
				case "heard" -> game.listen().forEach(message -> log(args[0] + " heard " + message));
			}
		});
	}
}

/** What a player's game would know. */
class Game {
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

	private String plain(net.minecraft.network.chat.Component text) {
		return PlainTextComponentSerializer.plainText().serialize(PaperAdventure.asAdventure(text));
	}
}
