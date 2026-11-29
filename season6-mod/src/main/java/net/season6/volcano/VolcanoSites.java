package net.season6.volcano;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Finds generated season6:volcano structures (eruptions only happen at these). */
public final class VolcanoSites {
	/** A player / summon point this close (blocks, horizontal) to a volcano's vent counts as "at" it. Inside the server's simulation distance (16 chunks), so the vent area is ticking. */
	public static final int REACH = 192;

	private static final Identifier VOLCANO = Identifier.fromNamespaceAndPath("season6", "volcano");

	/**
	 * Vent (crater centre, at the surface) of the nearest season6:volcano within REACH blocks of pos,
	 * or null. Checks the structure-placement cell around pos and its neighbours (cells are huge).
	 */
	public static BlockPos ventNear(ServerLevel level, BlockPos pos) {
		Holder<Structure> volcano = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(VOLCANO).orElse(null);
		if (volcano == null) return null;
		Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator()
				.findNearestMapStructure(level, HolderSet.direct(volcano), pos, 1, false);
		if (found == null) return null;
		// locate position = start chunk's min corner; VolcanoStructure centres the cone in that chunk
		int x = found.getFirst().getX() + 8;
		int z = found.getFirst().getZ() + 8;
		double dx = x - pos.getX(), dz = z - pos.getZ();
		if (dx * dx + dz * dz > (double) REACH * REACH) return null;
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		return new BlockPos(x, y, z);
	}

	private VolcanoSites() {}
}
