package dev.scriptjava;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** What /script copy does: it shows code for something in the game, and a click on it copies that. */
final class CopyCommand {
	static final List<String> THINGS = List.of("here", "hand", "block", "area");
	/** With more, nobody can read the chat any more. It still copies all of it. */
	private static final int MOST_SHOWN = 200;
	/** Java can't have much longer text, and neither can the chat. */
	private static final int MOST_COPIED = 30_000;
	/** How far away the block can be that someone looks at. */
	private static final int FAR = 50;
	private static final int OUTLINE_PAUSE = 10;
	private static final int OUTLINE_TICKS = 10 * 20;

	/** Someone who clicks on the corners of an area. */
	private static final class Choice {
		/** Null until the first click. */
		private Block corner;
		private boolean done;
	}

	private final Platform platform;
	private final Listener listener = new Listener() {};
	private final Map<Player, Choice> choosing = new HashMap<>();
	private boolean listens;

	CopyCommand(Platform platform) {
		this.platform = platform;
	}

	void run(String what, CommandSender sender) {
		if (!(sender instanceof Player player)) {
			send(sender, NamedTextColor.RED, "Only players can copy something from the game.");
			return;
		}
		switch (what) {
			case "here" -> here(player);
			case "hand" -> hand(player);
			case "block" -> block(player);
			case "area" -> area(player);
			default -> send(sender, NamedTextColor.RED, "Copy what? Use /script copy " + Plural.list(THINGS, "or") + ".");
		}
	}

	private static void here(Player player) {
		Location exact = player.getLocation();
		Location middle = new Location(exact.getWorld(), exact.getBlockX() + 0.5, exact.getY(), exact.getBlockZ() + 0.5,
				Math.round(exact.getYaw() / 45) * 45, 0);
		Map<String, String> codes = new LinkedHashMap<>();
		codes.put(code(exact), "exactly here");
		codes.putIfAbsent(code(middle), "the middle of this block, and straight ahead");
		offer(player, codes);
	}

	private static void hand(Player player) {
		ItemStack item = player.getInventory().getItemInMainHand();
		if (item.isEmpty()) send(player, NamedTextColor.RED, "You don't have anything in your hand.");
		else offer(player, Map.of(code(item), "what you hold"));
	}

	private static void block(Player player) {
		Block block = player.getTargetBlockExact(FAR);
		if (block == null) {
			send(player, NamedTextColor.RED, "Look at a block first.");
			return;
		}
		Map<String, String> codes = new LinkedHashMap<>();
		codes.put(world(block.getWorld().getName()) + ".getBlockAt(" + place(block) + ")", "the block");
		codes.put("Material." + block.getType(), "its type");
		String data = block.getBlockData().getAsString();
		if (data.contains("[")) codes.put("Bukkit.createBlockData(" + quoted(data) + ")", "its type, with how it's turned and the like");
		offer(player, codes);
	}

	private void area(Player player) {
		if (!listens) {
			listens = true;
			platform.listen(listener, PlayerInteractEvent.class, EventPriority.LOWEST, this::click);
			platform.listen(listener, PlayerQuitEvent.class, EventPriority.MONITOR, event -> choosing.remove(event.getPlayer()));
		}
		choosing.put(player, new Choice());
		send(player, NamedTextColor.GOLD, "Click on two blocks: the corners of the area.");
	}

	private void click(PlayerInteractEvent event) {
		Player player = event.getPlayer();
		Choice choice = choosing.get(player);
		Block block = event.getClickedBlock();
		if (choice == null || block == null) return;
		event.setCancelled(true);
		// Who holds the button clicks on the same block again, and a right click comes once for each hand.
		if (choice.done || block.equals(choice.corner) || event.getHand() != EquipmentSlot.HAND) return;
		if (choice.corner == null || !choice.corner.getWorld().equals(block.getWorld())) {
			choice.corner = block;
			send(player, NamedTextColor.GOLD, "One corner is at " + block.getX() + " " + block.getY() + " " + block.getZ() + ". Now the other one.");
			return;
		}
		choice.done = true;
		platform.runLater(1, () -> choosing.remove(player, choice));
		Area area = Area.between(null, choice.corner.getLocation(), block.getLocation());
		offer(player, Map.of(area.code(), area.size() + " blocks"));
		int[] left = {OUTLINE_TICKS / OUTLINE_PAUSE};
		Task[] outline = {null};
		outline[0] = platform.runTimer(1, OUTLINE_PAUSE, () -> {
			if (player.isOnline()) area.drawOutline(player);
			if (--left[0] == 0 || !player.isOnline()) outline[0].cancel();
		});
	}

	/** @param codes what they can copy, and what each of them is */
	private static void offer(Player player, Map<String, String> codes) {
		if (codes.keySet().stream().anyMatch(code -> code.length() > MOST_COPIED)) {
			send(player, NamedTextColor.RED, "There's too much in it to write it as code. Keep it in a variable instead, with vars.set(\"name\", item).");
			return;
		}
		send(player, NamedTextColor.GOLD, "Click on it to copy it:");
		codes.forEach((code, what) -> player.sendMessage(Component.text("  ")
				.append(Component.text(code.length() <= MOST_SHOWN ? code : code.substring(0, MOST_SHOWN) + "...", NamedTextColor.YELLOW)
						.clickEvent(ClickEvent.copyToClipboard(code)).hoverEvent(Component.text("Click to copy")))
				.append(Component.text(" - " + what, NamedTextColor.GRAY))));
	}

	private static String code(Location place) {
		return "new Location(" + world(place.getWorld().getName()) + ", " + number(place.getX()) + ", " + number(place.getY()) + ", "
				+ number(place.getZ()) + ", " + Math.round(Location.normalizeYaw(place.getYaw())) + ", " + Math.round(place.getPitch()) + ")";
	}

	private static String code(ItemStack item) {
		String components = item.hasItemMeta() ? item.getItemMeta().getAsComponentString() : "[]";
		if (components.equals("[]")) {
			return "ItemStack.of(Material." + item.getType() + (item.getAmount() == 1 ? "" : ", " + item.getAmount()) + ")";
		}
		return "item(" + quoted(item.getType().getKey().getKey() + components + (item.getAmount() == 1 ? "" : " " + item.getAmount())) + ")";
	}

	static String world(String name) {
		return "world(" + quoted(name) + ")";
	}

	private static String place(Block block) {
		return block.getX() + ", " + block.getY() + ", " + block.getZ();
	}

	private static String number(double number) {
		return BigDecimal.valueOf(number).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
	}

	/** As text in Java. */
	static String quoted(String text) {
		return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + '"';
	}

	private static void send(CommandSender to, NamedTextColor color, String text) {
		to.sendMessage(Component.text(text, color));
	}
}
