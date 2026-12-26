package dev.scriptjava;

import java.util.Random;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.block.Chest;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * A place on the ground of a new part of a world, for {@code scatter(1, spot -> spot.set(0, 2, 0, Material.GLOWSTONE))}. The
 * numbers count from there: 0 0 0 is the block on the ground, 0 -1 0 the ground, 0 1 0 one higher and 1 0 0 one to the east.
 */
public final class Spot {
	/** The server makes 16 by 16 blocks at a time, and only the ones next to them are sure to be there. */
	private static final int REACH = 16;

	private final LimitedRegion region;
	private final Random random;
	private final int x;
	private final int y;
	private final int z;

	Spot(LimitedRegion region, Random random, int x, int y, int z) {
		this.region = region;
		this.random = random;
		this.x = x;
		this.y = y;
		this.z = z;
	}

	/** Where it is in the world. */
	public int x() {
		return x;
	}

	public int y() {
		return y;
	}

	public int z() {
		return z;
	}

	/** Which block is there now: {@code spot.get(0, -1, 0)} is the ground. */
	public Material get(int x, int y, int z) {
		return isThere(x, y, z) ? region.getType(this.x + x, this.y + y, this.z + z) : Material.AIR;
	}

	/** Puts a block there: {@code spot.set(0, 1, 0, Material.GLOWSTONE)}. It can be up to 16 blocks away. */
	public void set(int x, int y, int z, Material block) {
		BlockData data = block.createBlockData();
		if (data instanceof Leaves leaves) leaves.setPersistent(true);
		set(x, y, z, data);
		if (!isTwoHigh(data)) return;
		((Bisected) data).setHalf(Bisected.Half.TOP);
		set(x, y + 1, z, data);
	}

	/** Whether it's half of a door or a big flower. */
	private static boolean isTwoHigh(BlockData block) {
		return block instanceof Bisected && !(block instanceof Stairs) && !(block instanceof TrapDoor);
	}

	/** Like the other one, for a block that's turned around: {@code spot.set(0, 0, 0, Bukkit.createBlockData("ladder[facing=east]"))}. */
	public void set(int x, int y, int z, BlockData block) {
		if (!isThere(x, y, z)) return;
		BlockData before = region.getBlockData(this.x + x, this.y + y, this.z + z);
		if (isTwoHigh(before)) {
			// Or the other half of a flower would hang in the air.
			int other = y + (((Bisected) before).getHalf() == Bisected.Half.TOP ? -1 : 1);
			if (get(x, other, z) == before.getMaterial()) region.setType(this.x + x, this.y + other, this.z + z, Material.AIR);
		}
		region.setBlockData(this.x + x, this.y + y, this.z + z, block);
	}

	private boolean isThere(int x, int y, int z) {
		if (Math.abs(x) > REACH || Math.abs(z) > REACH) {
			throw new IllegalArgumentException(x + " " + z + " is too far away. Only blocks up to " + REACH + " away from the spot can change.");
		}
		return region.isInRegion(this.x + x, this.y + y, this.z + z);
	}

	/** Puts a chest there, with these things in random slots. */
	public void chest(int x, int y, int z, ItemStack... items) {
		set(x, y, z, Material.CHEST);
		if (!(region.getBlockState(this.x + x, this.y + y, this.z + z) instanceof Chest chest)) return;
		Inventory inside = chest.getSnapshotInventory();
		for (ItemStack item : items) {
			int slot = random.nextInt(inside.getSize());
			while (inside.getItem(slot) != null) slot = (slot + 1) % inside.getSize();
			inside.setItem(slot, item);
		}
		region.setBlockState(this.x + x, this.y + y, this.z + z, chest);
	}

	/** Lets a tree grow there. It needs earth or grass below it. */
	public void tree(TreeType tree) {
		region.generateTree(new Location(region.getWorld(), x, y, z), random, tree);
	}

	/**
	 * Puts a mob there: {@code spot.spawn(PolarBear.class)}. It stays, also when nobody is around. You can change it with what
	 * this gives back: {@code spot.spawn(Husk.class).customName(text("<red>Guard"))}.
	 */
	public <T extends Entity> T spawn(Class<T> type) {
		// Some of them ride on a chicken, or something rides on them. After this, the server forgets what isn't spawned in here.
		region.getEntities();
		T mob = region.spawn(new Location(region.getWorld(), x + 0.5, y, z + 0.5), type);
		mob.leaveVehicle();
		mob.eject();
		if (mob instanceof LivingEntity living) living.setRemoveWhenFarAway(false);
		return mob;
	}

	/** Everything else that you can do with this part of the world. Its places are the ones in the world. */
	public LimitedRegion region() {
		return region;
	}

	Random random() {
		return random;
	}
}
