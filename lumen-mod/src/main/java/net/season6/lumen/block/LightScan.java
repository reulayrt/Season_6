package net.season6.lumen.block;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/** Finds lights in loaded chunks around a point (both sides; unloaded chunks are skipped, never loaded). */
public final class LightScan {
	/** Every light within {@code radius} blocks (a cube) of {@code center}; {@code group} -1 = any group. */
	public static List<LightBlockEntity> near(Level level, BlockPos center, int radius, int group) {
		List<LightBlockEntity> found = new ArrayList<>();
		int minX = (center.getX() - radius) >> 4, maxX = (center.getX() + radius) >> 4;
		int minZ = (center.getZ() - radius) >> 4, maxZ = (center.getZ() + radius) >> 4;
		for (int cx = minX; cx <= maxX; cx++) {
			for (int cz = minZ; cz <= maxZ; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (!(be instanceof LightBlockEntity light) || light.isRemoved()) continue;
					if (group >= 0 && light.group() != group) continue;
					BlockPos p = light.getBlockPos();
					if (Math.abs(p.getX() - center.getX()) > radius || Math.abs(p.getY() - center.getY()) > radius
							|| Math.abs(p.getZ() - center.getZ()) > radius) continue;
					found.add(light);
				}
			}
		}
		return found;
	}

	private LightScan() {}
}
