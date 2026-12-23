package net.season6.dragons.arena;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * One kind of boss arena. Arenas are built in the kind's own arena dimension, one per fight slot, at
 * {@link #origin(int)}. {@link #build} must overwrite its whole region (air included), so building again resets the
 * arena (broken pillars, leftover ice from attacks).
 */
public interface ArenaLayout {
	/** Bump when the layout changes: built arenas with an older version are rebuilt on their next fight. */
	int version();

	/** Centre of the arena floor (players stand at this y). */
	default BlockPos origin(int slot) {
		return new BlockPos(slot * 4096, 96, 0);
	}

	void build(ServerLevel level, BlockPos origin);

	/**
	 * The block {@link #build} puts at pos for the arena at origin (air outside it). Pure, so clients get the same
	 * answer ({@link ArenaRules}: what players built, what they may break).
	 */
	BlockState original(BlockPos origin, BlockPos pos);

	/** Where players arrive (inside the arena, near its gate). */
	Vec3 entry(BlockPos origin);

	float entryYaw();

	/** Where the boss sleeps until the gate seals. */
	Vec3 bossSpawn(BlockPos origin);

	/** Radius of the fighting floor around the origin. */
	int radius();

	/** Everything that belongs to the arena (players outside it are pulled back in). */
	AABB bounds(BlockPos origin);

	/** Chunk radius to keep loaded around the origin while a fight runs. */
	default int chunkRadius() {
		return (radius() + 16) / 16 + 1;
	}
}
