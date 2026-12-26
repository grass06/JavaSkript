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
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.HashedStack;
import net.minecraft.network.PacketListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.common.custom.DiscardedPayload;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.configuration.ClientboundSelectKnownPacks;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.configuration.ServerboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ServerboundSelectKnownPacks;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundCooldownPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.network.protocol.game.ClientboundOpenBookPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.network.protocol.login.ServerboundLoginAcknowledgedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.Action;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.inventory.CraftItemStack;

/** Players without a game. The tests on a real server let them join, use commands and click, and ask what they see. */
public class Robot extends Script {
	private final Map<String, Game> games = new HashMap<>();
	private final Map<String, RealGame> realGames = new HashMap<>();

	@Override
	public void load() {
		command("robot", "<name> <do:join|returns|leave|use|say|types|click|press|touch|fill|edit|wait|sees|reads|heard|copied|shown|sounds|maps|proxy|face|connects|disconnects> [what...]", (sender, args) -> {
			String name = args.text("name");
			String what = args.text("what", "");
			Game game = games.computeIfAbsent(name, Game::new);
			switch (args.text("do")) {
				case "join" -> game.join();
				case "returns" -> game.comeBack();
				case "leave" -> game.leave();
				case "use" -> player(name).chat("/" + what);
				case "say" -> player(name).chat(what);
				case "types" -> {
					// The console leaves out spaces at the end.
					String line = what.replace('_', ' ');
					game.type(line);
					whenSuggested(game, 20, () -> log(name + " types " + what + ": " + (game.accepts(line) ? "fits" : "red") + " " + game.suggestions()));
				}
				case "click" -> game.click(what.split(" "));
				case "press" -> game.press(what);
				case "touch" -> game.touch(what.split(" "));
				case "fill" -> game.fill(what.split(" "));
				case "edit" -> game.edit(what.split(" ", 2));
				case "wait" -> later(2, () -> log(name + " waited"));
				case "sees" -> log(name + " sees " + game.look());
				case "reads" -> log(name + " reads " + game.nameOf(what));
				case "heard" -> game.listen().forEach(message -> log(name + " heard " + message));
				case "copied" -> game.copy().forEach(text -> log(name + " copied " + text));
				case "shown" -> game.watch().forEach(thing -> log(name + " shown " + thing));
				case "sounds" -> game.sounds().forEach(sound -> log(name + " sounds " + sound));
				case "proxy" -> game.comeThroughAProxy();
				case "face" -> log(name + " face of " + what + " " + game.skinOf(what));
				case "maps" -> game.maps().forEach(map -> log(name + " maps " + map));
				case "connects" -> {
					RealGame real = new RealGame(name, !what.equals("no"), this::log);
					realGames.put(name, real);
					real.connect();
				}
				case "disconnects" -> realGames.remove(name).leave();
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
	/** Which numbers are below the names of players. */
	private String belowNames = "";
	private final Map<String, ClientboundSetPlayerTeamPacket.Parameters> teams = new HashMap<>();
	private final Map<String, String> teamOf = new HashMap<>();
	private final List<String> chat = new ArrayList<>();
	/** What a click on something in the chat would copy. */
	private final List<String> copies = new ArrayList<>();
	/** What else showed on the screen, like titles. */
	private final List<String> shown = new ArrayList<>();
	private final List<String> sounds = new ArrayList<>();
	/** What came into the inventory last. */
	private ItemStack newest = ItemStack.empty();
	/** The commands that it knows, to show what's right while someone types. */
	private CommandDispatcher<Object> commands = new CommandDispatcher<>();
	private List<String> suggestions = List.of();
	private int questions;
	private List<ActionButton> formButtons = List.of();
	/** What Escape does in the form that's open. */
	private Optional<Action> formEscape = Optional.empty();
	/** Where to type in there. */
	private List<Input> formInputs = List.of();
	/** The numbers of the colors on each one, by its id. */
	private final Map<Integer, byte[]> maps = new TreeMap<>();
	/** What other players look like, by their names. */
	private final Map<String, String> skins = new HashMap<>();

	Game(String name) {
		profile = new GameProfile(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes()), name);
	}

	/** Always like someone new, even when the server knows them. */
	void join() {
		join(new ServerPlayer(server(), server().overworld(), profile, CommonListenerCookie.createInitial(profile, false).clientInformation()));
	}

	/** With everything that the server saved, like real players. */
	void comeBack() {
		ValueInput saved = TagValueInput.create(ProblemReporter.DISCARDING, server().registryAccess(),
				server().getPlayerList().loadPlayerData(new NameAndId(profile)).orElseThrow());
		ServerPlayer.SavedPosition place = saved.read(ServerPlayer.SavedPosition.MAP_CODEC).orElseThrow();
		ServerPlayer known = new ServerPlayer(server(), server().getLevel(place.dimension().orElseThrow()), profile,
				CommonListenerCookie.createInitial(profile, false).clientInformation());
		known.load(saved);
		known.snapTo(place.position().orElseThrow(), place.rotation().orElseThrow().x, place.rotation().orElseThrow().y);
		join(known);
	}

	private static MinecraftServer server() {
		return MinecraftServer.getServer();
	}

	private void join(ServerPlayer who) {
		player = who;
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		connection.virtualHost = InetSocketAddress.createUnresolved("localhost", Bukkit.getPort());
		channel = new EmbeddedChannel(connection);
		server().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
	}

	/** Then the server can ask the proxy for things. */
	void comeThroughAProxy() {
		player.getBukkitEntity().addChannel("bungeecord:main");
	}

	void leave() {
		if (player != null) MinecraftServer.getServer().getPlayerList().remove(player);
	}

	/** "13 left", "13 right", "13 shift", or "13 key2" to swap it with the third slot of the hotbar. */
	void click(String[] how) {
		boolean isKey = how[1].startsWith("key");
		ContainerInput kind = how[1].equals("shift") ? ContainerInput.QUICK_MOVE : isKey ? ContainerInput.SWAP : ContainerInput.PICKUP;
		int button = isKey ? Integer.parseInt(how[1].substring(3)) : how[1].equals("right") ? 1 : 0;
		player.connection.handleContainerClick(new ServerboundContainerClickPacket(player.containerMenu.containerId,
				player.containerMenu.getStateId(), Short.parseShort(how[0]), (byte) button, kind,
				Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
	}

	/** The mouse buttons while no menu is open, Escape, or the number of a button in an enchanting table. */
	void press(String what) {
		switch (what) {
			// It looks down.
			case "right" -> player.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 0, 90));
			// The same button, on the block below its feet.
			case "use" -> {
				receiveAll();
				player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(
						Vec3.atBottomCenterOf(player.blockPosition()), Direction.UP, player.blockPosition().below(), false), 1));
			}
			case "left" -> player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
					ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, player.blockPosition().below(), Direction.UP, 1));
			case "escape" -> {
				player.connection.handleContainerClose(new ServerboundContainerClosePacket(player.containerMenu.containerId));
				screen = "nothing";
			}
			default -> player.connection.handleContainerButtonClick(
					new ServerboundContainerButtonClickPacket(player.containerMenu.containerId, Integer.parseInt(what)));
		}
	}

	/** Clicks on the mob with this name, or on something of this kind: "Bob right" or "item_frame left". */
	void touch(String[] what) {
		int target = player.getBukkitEntity().getWorld().getEntities().stream()
				.filter(each -> each.customName() != null && Script.plain(each.customName()).equals(what[0]) || each.getType().getKey().getKey().equals(what[0]))
				.findFirst().orElseThrow().getEntityId();
		if (what[1].equals("left")) {
			player.connection.handleAttack(new ServerboundAttackPacket(target));
			return;
		}
		// A game tries both hands.
		for (InteractionHand hand : InteractionHand.values()) {
			player.connection.handleInteract(new ServerboundInteractPacket(target, hand, Vec3.ZERO, false));
		}
	}

	/** Presses a button of a form: "0 who=Alex again=true". With "escape" it's that key. */
	void fill(String[] what) {
		CompoundTag answers = new CompoundTag();
		for (int i = 1; i < what.length; i++) {
			String[] parts = what[i].split("=");
			switch (parts[1]) {
				case "true", "false" -> answers.putBoolean(parts[0], Boolean.parseBoolean(parts[1]));
				case String number when number.matches("\\d+") -> answers.putFloat(parts[0], Float.parseFloat(number));
				default -> answers.putString(parts[0], parts[1]);
			}
		}
		receiveAll();
		pressButton(what[0], answers);
	}

	private void pressButton(String button, CompoundTag answers) {
		CustomAll action = (CustomAll) (button.equals("escape") ? formEscape : formButtons.get(Integer.parseInt(button)).action()).orElseThrow();
		// With this, the server finds the code again.
		action.additions().ifPresent(answers::merge);
		// A real server gets it over the network, and not when it's too long.
		FriendlyByteBuf bytes = new FriendlyByteBuf(Unpooled.buffer());
		ServerboundCustomClickActionPacket.STREAM_CODEC.encode(bytes, new ServerboundCustomClickActionPacket(action.id(), Optional.of(answers)));
		player.connection.handleCustomClickAction(ServerboundCustomClickActionPacket.STREAM_CODEC.decode(bytes));
	}

	/** Changes the text that's in a form already, and presses a button: "0 old->new", or "0 full" to type until nothing fits any more. */
	void edit(String[] what) {
		receiveAll();
		TextInput input = (TextInput) formInputs.getFirst().control();
		String text = input.initial();
		if (what.length > 1 && what[1].equals("full")) {
			text += "// " + "x".repeat(input.maxLength() - text.length() - 3);
		} else if (what.length > 1) {
			String[] change = what[1].split("->", 2);
			if (!text.contains(change[0])) throw new IllegalArgumentException("There's no " + change[0] + " in " + text);
			text = text.replace(change[0], change[1]);
		}
		CompoundTag answers = new CompoundTag();
		answers.putString(formInputs.getFirst().key(), text);
		pressButton(what[0], answers);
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

	/** What's above a player's head. */
	String nameOf(String who) {
		receiveAll();
		String text = who;
		if (teamOf.containsKey(who)) {
			ClientboundSetPlayerTeamPacket.Parameters team = teams.get(teamOf.get(who));
			if (team.nameTagVisibility() == net.minecraft.world.scores.Team.Visibility.NEVER) return "nothing";
			text = plain(team.playerPrefix()) + who + plain(team.playerSuffix()) + team.color().map(color -> " in " + color).orElse("");
		}
		Map.Entry<Integer, String> number = lines.getOrDefault(belowNames, Map.of()).get(who);
		return number == null ? text : text + " | " + number.getKey() + " " + titles.get(belowNames);
	}

	private void teamChanged(ClientboundSetPlayerTeamPacket team) {
		String name = team.getName();
		if (team.getTeamAction() == ClientboundSetPlayerTeamPacket.Action.REMOVE) {
			teams.remove(name);
			teamOf.values().removeIf(name::equals);
			return;
		}
		team.getParameters().ifPresent(look -> teams.put(name, look));
		if (team.getPlayerAction() == ClientboundSetPlayerTeamPacket.Action.ADD) {
			team.getPlayers().forEach(player -> teamOf.put(player, name));
		} else if (team.getPlayerAction() == ClientboundSetPlayerTeamPacket.Action.REMOVE) {
			for (String player : team.getPlayers()) {
				// A real game would crash.
				if (!teamOf.remove(player, name)) throw new IllegalStateException(player + " isn't in " + name);
			}
		}
	}

	/** The messages since the last time. */
	List<String> listen() {
		receiveAll();
		List<String> heard = List.copyOf(chat);
		chat.clear();
		return heard;
	}

	/** Clicks on everything in the chat that can be copied. */
	List<String> copy() {
		receiveAll();
		List<String> copied = List.copyOf(copies);
		copies.clear();
		return copied;
	}

	private void findCopies(Component message) {
		if (message.clickEvent() != null && message.clickEvent().payload() instanceof ClickEvent.Payload.Text text
				&& message.clickEvent().action().equals(ClickEvent.Action.COPY_TO_CLIPBOARD)) copies.add(text.value());
		message.children().forEach(this::findCopies);
	}

	/** Titles, action bars, boss bars, the text around the tab list, cooldowns and forms since the last time. */
	List<String> watch() {
		receiveAll();
		List<String> now = List.copyOf(shown);
		shown.clear();
		return now;
	}

	String skinOf(String who) {
		receiveAll();
		return skins.get(who);
	}

	/** Like "3 #ff0000 #ffffff", with the colors in the top left and in the bottom right corner. */
	List<String> maps() {
		// A real connection does that every tick. Since 26.3 this is what sends maps that changed.
		player.doTick();
		receiveAll();
		return maps.entrySet().stream().map(map -> map.getKey() + " " + color(map.getValue()[0]) + " " + color(map.getValue()[128 * 128 - 1])).toList();
	}

	@SuppressWarnings("removal")
	private static String color(byte number) {
		return number == 0 ? "nothing" : String.format("#%06x", org.bukkit.map.MapPalette.getColor(number).getRGB() & 0xffffff);
	}

	/** What there was to hear since the last time. */
	List<String> sounds() {
		receiveAll();
		List<String> now = List.copyOf(sounds);
		sounds.clear();
		return now;
	}

	private void receiveAll() {
		channel.flushOutbound();
		for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) receive(packet);
	}

	/** Since 26.4, a game also says where it is. */
	private ServerboundAcceptTeleportationPacket accept(ClientboundPlayerPositionPacket place) {
		var constructor = ServerboundAcceptTeleportationPacket.class.getConstructors()[0];
		Object[] all = {place.id(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()};
		try {
			return (ServerboundAcceptTeleportationPacket) constructor.newInstance(java.util.Arrays.copyOf(all, constructor.getParameterCount()));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private void receive(Object packet) {
		switch (packet) {
			case ClientboundSystemChatPacket message -> {
				chat.add(plain(message.content()));
				findCopies(PaperAdventure.asAdventure(message.content()));
			}
			case ClientboundCommandSuggestionsPacket suggested when suggested.id() == questions ->
					suggestions = suggested.suggestions().stream().map(ClientboundCommandSuggestionsPacket.Entry::text).toList();
			case ClientboundCommandsPacket sent -> {
				// A real game gets it over the network.
				FriendlyByteBuf bytes = new FriendlyByteBuf(Unpooled.buffer());
				ClientboundCommandsPacket.STREAM_CODEC.encode(bytes, sent);
				commands = new CommandDispatcher<>(commandsIn(ClientboundCommandsPacket.STREAM_CODEC.decode(bytes)));
			}
			// Until a game says that it's there, the server ignores some of its clicks.
			case ClientboundPlayerPositionPacket place -> player.connection.handleAcceptTeleportPacket(accept(place));
			// It's in another world now.
			case ClientboundRespawnPacket _ -> player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			case ClientboundSetTitleTextPacket title -> shown.add("title " + plain(title.text()));
			case ClientboundSetSubtitleTextPacket title -> shown.add("subtitle " + plain(title.text()));
			case ClientboundSetTitlesAnimationPacket times -> shown.add("for " + times.getFadeIn() + "+" + times.getStay() + "+" + times.getFadeOut());
			case ClientboundSetActionBarTextPacket bar -> shown.add("action bar " + plain(bar.text()));
			case ClientboundTabListPacket text -> shown.add("tab list " + plain(text.header()) + "|" + plain(text.footer()));
			case ClientboundBossEventPacket bar -> bar.dispatch(new BossBars());
			case ClientboundCooldownPacket cooldown -> shown.add("cooldown " + cooldown.cooldownGroup() + " " + cooldown.duration());
			case ClientboundShowDialogPacket dialog -> {
				Dialog form = dialog.dialog().value();
				formButtons = form instanceof MultiActionDialog many ? many.actions() : ((ConfirmationDialog) form).mainActions();
				formEscape = form.onCancel();
				formInputs = form.common().inputs();
				shown.add("form " + plain(form.common().title()) + " | "
						+ form.common().body().stream().map(part -> plain(((PlainMessage) part).contents())).collect(Collectors.joining(", ")) + " | "
						+ form.common().inputs().stream().map(input -> input.key() + " " + input.control().getClass().getSimpleName())
								.collect(Collectors.joining(", ")) + " | "
						+ formButtons.stream().map(button -> plain(button.button().label())).collect(Collectors.joining(", ")));
			}
			case ClientboundClearDialogPacket _ -> shown.add("no form");
			case ClientboundResourcePackPushPacket pack -> shown.add("pack " + pack.url() + " " + pack.hash() + (pack.required() ? " required" : ""));
			case ClientboundResourcePackPopPacket _ -> shown.add("no pack");
			case ClientboundCustomPayloadPacket message when message.payload() instanceof DiscardedPayload payload
					&& payload.id().toString().equals("bungeecord:main") -> {
				var words = com.google.common.io.ByteStreams.newDataInput(payload.data());
				shown.add("to the proxy: " + words.readUTF() + " " + words.readUTF());
			}
			case ClientboundOpenScreenPacket open -> screen = plain(open.getTitle());
			case ClientboundBundlePacket many -> many.subPackets().forEach(this::receive);
			case ClientboundSetPlayerInventoryPacket slot -> newest = CraftItemStack.asBukkitCopy(slot.contents());
			case ClientboundOpenBookPacket _ -> shown.add("book " + ((BookMeta) newest.getItemMeta()).pages().stream().map(Script::plain).toList());
			case ClientboundSoundEntityPacket sound -> sounds.add(sound.getSound().value().location() + " " + sound.getVolume() + " " + sound.getPitch()
					+ (sound.getId() == player.getId() ? " with me" : ""));
			case ClientboundSoundPacket sound -> sounds.add(sound.getSound().value().location() + " " + sound.getVolume() + " " + sound.getPitch());
			case ClientboundPlayerInfoUpdatePacket players when players.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER) ->
					players.entries().forEach(entry -> skins.put(entry.profile().name(),
							entry.profile().properties().get("textures").stream().map(skin -> skin.value()).findFirst().orElse("nothing")));
			case ClientboundMapItemDataPacket map -> map.colorPatch().ifPresent(part -> {
				byte[] colors = maps.computeIfAbsent(map.mapId().id(), _ -> new byte[128 * 128]);
				for (int i = 0; i < part.mapColors().length; i++) {
					colors[part.startX() + i % part.width() + (part.startY() + i / part.width()) * 128] = part.mapColors()[i];
				}
			});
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
				if (display.getSlot() == net.minecraft.world.scores.DisplaySlot.BELOW_NAME) belowNames = display.getObjectiveName();
			}
			case ClientboundSetPlayerTeamPacket team -> teamChanged(team);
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

	private class BossBars implements ClientboundBossEventPacket.Handler {
		@Override
		public void add(UUID id, net.minecraft.network.chat.Component name, float progress, BossEvent.BossBarColor color,
				BossEvent.BossBarOverlay overlay, boolean darkenScreen, boolean playMusic, boolean createWorldFog) {
			shown.add("boss bar " + plain(name) + " " + progress + " " + color);
		}

		@Override
		public void remove(UUID id) {
			shown.add("no boss bar");
		}

		@Override
		public void updateProgress(UUID id, float progress) {
			shown.add("boss bar " + progress);
		}

		@Override
		public void updateName(UUID id, net.minecraft.network.chat.Component name) {
			shown.add("boss bar " + plain(name));
		}

		@Override
		public void updateStyle(UUID id, BossEvent.BossBarColor color, BossEvent.BossBarOverlay overlay) {
			shown.add("boss bar " + color);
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

/** Joins over the network, with everything that comes before the world. */
class RealGame implements InvocationHandler {
	private final String name;
	private final boolean takesPacks;
	private final Consumer<String> log;
	private Connection connection;

	RealGame(String name, boolean takesPacks, Consumer<String> log) {
		this.name = name;
		this.takesPacks = takesPacks;
		this.log = log;
	}

	void connect() throws ReflectiveOperationException {
		InetSocketAddress server = new InetSocketAddress("localhost", Bukkit.getPort());
		connection = Connection.connectToServer(server, EventLoopGroupHolder.remote(false), null);
		ClientLoginPacketListener login = listener(ClientLoginPacketListener.class);
		try {
			Connection.class.getMethod("initiateServerboundPlayConnection", String.class, int.class, ClientLoginPacketListener.class)
					.invoke(connection, "localhost", server.getPort(), login);
		} catch (NoSuchMethodException since26_4) {
			// Then a game also says what's in its list of servers.
			Class<?> details = Class.forName("net.minecraft.network.ServerConnectionDetails");
			Class<?> more = Class.forName("net.minecraft.network.QueryProperties");
			Object address = details.getMethod("remoteConnection", String.class, int.class, InetSocketAddress.class, more)
					.invoke(null, "play.example.com", 25565, server, more.getField("EMPTY").get(null));
			Connection.class.getMethod("initiateServerboundPlayConnection", details, ClientLoginPacketListener.class).invoke(connection, address, login);
		}
		connection.send(new ServerboundHelloPacket(name, UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes())));
	}

	void leave() {
		connection.disconnect(net.minecraft.network.chat.Component.literal("Bye"));
	}

	private <T extends PacketListener> T listener(Class<T> type) {
		return type.cast(Proxy.newProxyInstance(RealGame.class.getClassLoader(), new Class<?>[] {type}, this));
	}

	@Override
	public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
		switch (method.getName()) {
			case "isAcceptingMessages" -> {
				return connection.isConnected();
			}
			case "handleLoginFinished" -> {
				connection.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, listener(ClientConfigurationPacketListener.class));
				connection.send(ServerboundLoginAcknowledgedPacket.INSTANCE);
				connection.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
				connection.send(new ServerboundClientInformationPacket(ClientInformation.createDefault()));
			}
			case "handleSelectKnownPacks" -> connection.send(new ServerboundSelectKnownPacks(((ClientboundSelectKnownPacks) args[0]).knownPacks()));
			case "handleResourcePackPush" -> download((ClientboundResourcePackPushPacket) args[0]);
			case "handleConfigurationFinished" -> {
				var bytes = RegistryFriendlyByteBuf.decorator(MinecraftServer.getServer().registryAccess());
				connection.setupInboundProtocol(GameProtocols.CLIENTBOUND_TEMPLATE.bind(bytes), listener(ClientGamePacketListener.class));
				connection.send(ServerboundFinishConfigurationPacket.INSTANCE);
				connection.setupOutboundProtocol(GameProtocols.SERVERBOUND_TEMPLATE.bind(bytes, new GameProtocols.Context() {
					@Override
					public boolean hasInfiniteMaterials() {
						return false;
					}

					@Override
					public boolean canUseCommandBlocks() {
						return false;
					}
				}));
			}
			case "handleLogin" -> log.accept(name + " is in the world");
			case "handleKeepAlive" -> connection.send(new ServerboundKeepAlivePacket(((ClientboundKeepAlivePacket) args[0]).getId()));
			case "handlePing" -> connection.send(new ServerboundPongPacket(((ClientboundPingPacket) args[0]).getId()));
			default -> {
				if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
			}
		}
		return null;
	}

	private void download(ClientboundResourcePackPushPacket pack) {
		if (!takesPacks) {
			log.accept(name + " doesn't want " + pack.url());
			answer(pack, ServerboundResourcePackPacket.Action.DECLINED);
			return;
		}
		answer(pack, ServerboundResourcePackPacket.Action.ACCEPTED);
		HttpClient.newHttpClient().sendAsync(HttpRequest.newBuilder(URI.create(pack.url())).build(), HttpResponse.BodyHandlers.ofByteArray())
				.whenComplete((response, error) -> {
					try {
						boolean fits = error == null && pack.hash().equals(HexFormat.of().formatHex(
								java.security.MessageDigest.getInstance("SHA-1").digest(response.body())));
						log.accept(name + " downloaded " + pack.url() + (fits ? ", and it fits" : ", but it's something else"));
						answer(pack, fits ? ServerboundResourcePackPacket.Action.DOWNLOADED : ServerboundResourcePackPacket.Action.FAILED_DOWNLOAD);
						if (fits) answer(pack, ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED);
					} catch (java.security.NoSuchAlgorithmException e) {
						throw new IllegalStateException(e);
					}
				});
	}

	private void answer(ClientboundResourcePackPushPacket pack, ServerboundResourcePackPacket.Action action) {
		connection.send(new ServerboundResourcePackPacket(pack.id(), action));
	}
}
