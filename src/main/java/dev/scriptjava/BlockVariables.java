package dev.scriptjava;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * The variables of blocks. Most blocks can't have data, so their chunk has it, with the type of the block in front. When
 * there's another type of block now, it's not the same block any more.
 */
final class BlockVariables implements Listener {
	private final Consumer<Runnable> nextTick;

	BlockVariables(Consumer<Runnable> nextTick) {
		this.nextTick = nextTick;
	}

	static AnyVariables of(Block block) {
		return new ThingVariables(new ThingVariables.Place() {
			@Override
			public String read() {
				String text = data(block);
				return text == null || !isOf(block, text) ? null : text.substring(text.indexOf('\n') + 1);
			}

			@Override
			public void write(String text) {
				setData(block, text == null ? null : block.getType() + "\n" + text);
			}
		});
	}

	private static NamespacedKey key(Block block) {
		return new NamespacedKey(Marks.NAMESPACE, "block/" + block.getX() + "_" + block.getY() + "_" + block.getZ());
	}

	private static String data(Block block) {
		return block.getChunk().getPersistentDataContainer().get(key(block), PersistentDataType.STRING);
	}

	private static void setData(Block block, String data) {
		PersistentDataContainer chunk = block.getChunk().getPersistentDataContainer();
		if (data == null) chunk.remove(key(block));
		else chunk.set(key(block), PersistentDataType.STRING, data);
	}

	private static boolean isOf(Block block, String data) {
		return data.startsWith(block.getType() + "\n");
	}

	/** Before the code of scripts, which may give the new block variables. */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onPlace(BlockPlaceEvent event) {
		if (data(event.getBlock()) != null) setData(event.getBlock(), null);
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onBreak(BlockBreakEvent event) {
		forgetWhenGone(event.getBlock());
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onExplode(EntityExplodeEvent event) {
		event.blockList().forEach(this::forgetWhenGone);
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onExplode(BlockExplodeEvent event) {
		event.blockList().forEach(this::forgetWhenGone);
	}

	/** Scripts can still use them in the event itself. */
	private void forgetWhenGone(Block block) {
		if (data(block) == null) return;
		nextTick.accept(() -> {
			String data = data(block);
			if (data != null && !isOf(block, data)) setData(block, null);
		});
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onPush(BlockPistonExtendEvent event) {
		move(event.getBlocks(), event.getDirection());
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onPull(BlockPistonRetractEvent event) {
		move(event.getBlocks(), event.getDirection());
	}

	private static void move(List<Block> blocks, BlockFace direction) {
		Map<Block, String> moved = new HashMap<>();
		for (Block block : blocks) {
			String data = data(block);
			if (data == null) continue;
			setData(block, null);
			moved.put(block.getRelative(direction), data);
		}
		moved.forEach(BlockVariables::setData);
	}
}
