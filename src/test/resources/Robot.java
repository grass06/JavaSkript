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
	private record Game(ServerPlayer player, EmbeddedChannel channel) {}

	private final Map<String, Game> games = new HashMap<>();

	@Override
	public void load() {
		command("robot <name> <join|leave|use|click|sees> [what...]", (sender, args) -> {
			Game game = games.get(args[0]);
			switch (args[1]) {
				case "join" -> join(args[0]);
				case "leave" -> MinecraftServer.getServer().getPlayerList().remove(game.player());
				case "use" -> player(args[0]).performCommand(args[2]);
				case "click" -> click(game.player(), args[2].split(" "));
				case "sees" -> log(args[0] + " sees " + drain(game.channel()));
			}
		});
	}

	private void join(String name) {
		GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes()), name);
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
		MinecraftServer server = MinecraftServer.getServer();
		ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		drain(channel);
		games.put(name, new Game(player, channel));
	}

	/** "13 left", "13 right" or "13 shift". */
	private void click(ServerPlayer player, String[] how) {
		ContainerInput kind = how[1].equals("shift") ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP;
		player.connection.handleContainerClick(new ServerboundContainerClickPacket(player.containerMenu.containerId,
				player.containerMenu.getStateId(), Short.parseShort(how[0]), (byte) (how[1].equals("right") ? 1 : 0), kind,
				Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
	}

	/** Everything the server sent since the last time that a player would notice. */
	private List<String> drain(EmbeddedChannel channel) {
		List<String> seen = new ArrayList<>();
		for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) {
			String text = switch (packet) {
				case ClientboundSystemChatPacket chat -> "chat " + plain(chat.content());
				case ClientboundOpenScreenPacket open -> "open " + plain(open.getTitle());
				case ClientboundContainerClosePacket close -> "close";
				case ClientboundSetObjectivePacket objective -> objective.getMethod() + " objective " + objective.getObjectiveName() + " " + plain(objective.getDisplayName());
				case ClientboundSetDisplayObjectivePacket display -> "display " + display.getSlot() + " " + display.getObjectiveName();
				case ClientboundSetScorePacket score -> "score " + score.owner() + " " + score.score() + " " + score.display().map(this::plain).orElse("-");
				case ClientboundResetScorePacket reset -> "reset " + reset.owner();
				default -> null;
			};
			if (text != null) seen.add(text);
		}
		return seen;
	}

	private String plain(net.minecraft.network.chat.Component text) {
		return PlainTextComponentSerializer.plainText().serialize(PaperAdventure.asAdventure(text));
	}
}
