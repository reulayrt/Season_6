package net.season6.dragons.arena;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.block.FogGateBlock;

/**
 * Glacius's arena: a round snowfield (radius {@link #R}) walled in by jagged ice cliffs, with ice pillars to hide
 * behind (they shatter when Glacius enters phase 2) and a short corridor on the south side ending in the golden mist
 * (the way out after a victory). Every block is a pure function of the position, so building again resets it.
 */
public class FrostArena implements ArenaLayout {
	public static final int R = 42;
	private static final int CLIFF = 11, Y_BELOW = 6, Y_ABOVE = 56;
	private static final int CORRIDOR_HALF = 2, CORRIDOR_HEIGHT = 6, GATE_Z = R + 8;

	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();
	private static final BlockState PACKED = Blocks.PACKED_ICE.defaultBlockState();
	private static final BlockState BLUE = Blocks.BLUE_ICE.defaultBlockState();
	private static final BlockState ICE = Blocks.ICE.defaultBlockState();
	private static final BlockState CALCITE = Blocks.CALCITE.defaultBlockState();
	private static final BlockState DIORITE = Blocks.POLISHED_DIORITE.defaultBlockState();
	private static final BlockState LANTERN = Blocks.SEA_LANTERN.defaultBlockState();
	private static final BlockState SNOW_LAYER = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1);
	private static final BlockState LIGHT = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 11);

	/** A cover pillar, relative to the origin. */
	public record Pillar(int x, int z, int radius, int height) {}

	private final List<Pillar> pillars = new ArrayList<>();

	public FrostArena() {
		for (int i = 0; i < 8; i++) {
			double ang = i * Math.PI * 2 / 8 + (hash(i, 3, 7) - 0.5) * 0.5;
			int dist = 15 + (i % 3) * 7;
			// keep the way in from the south gate (+z) clear
			if (Math.abs(Math.atan2(Math.sin(ang - Math.PI / 2), Math.cos(ang - Math.PI / 2))) < 0.45) continue;
			int r = 2 + (i % 2);
			int h = 9 + (int) (hash(i, 11, 5) * 8);
			pillars.add(new Pillar((int) Math.round(Math.cos(ang) * dist), (int) Math.round(Math.sin(ang) * dist), r, h));
		}
	}

	public List<Pillar> pillars() {
		return pillars;
	}

	@Override
	public int version() {
		return 2;
	}

	@Override
	public int radius() {
		return R;
	}

	@Override
	public Vec3 entry(BlockPos o) {
		return new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + R + 4.5);
	}

	@Override
	public float entryYaw() {
		return 180.0F; // facing north, into the arena
	}

	@Override
	public Vec3 bossSpawn(BlockPos o) {
		return new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 6.5);
	}

	@Override
	public AABB bounds(BlockPos o) {
		int r = R + CLIFF + 1;
		return new AABB(o.getX() - r, o.getY() - Y_BELOW - 24, o.getZ() - r, o.getX() + r + 1, o.getY() + Y_ABOVE + 64, o.getZ() + r + 1);
	}

	@Override
	public void build(ServerLevel level, BlockPos o) {
		int r = R + CLIFF + 1;
		for (int cx = (o.getX() - r) >> 4; cx <= (o.getX() + r) >> 4; cx++)
			for (int cz = (o.getZ() - r) >> 4; cz <= (o.getZ() + r) >> 4; cz++)
				level.getChunk(cx, cz);

		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		BlockState[] col = new BlockState[Y_BELOW + Y_ABOVE];
		int y0 = o.getY();
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				column(dx, dz, col);
				for (int i = 0; i < col.length; i++) {
					p.set(o.getX() + dx, y0 - Y_BELOW + i, o.getZ() + dz);
					BlockState s = col[i];
					if (level.getBlockState(p) != s) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
	}

	@Override
	public BlockState original(BlockPos o, BlockPos pos) {
		int i = pos.getY() - (o.getY() - Y_BELOW);
		if (i < 0 || i >= Y_BELOW + Y_ABOVE) return AIR;
		BlockState[] col = new BlockState[Y_BELOW + Y_ABOVE];
		column(pos.getX() - o.getX(), pos.getZ() - o.getZ(), col);
		return col[i];
	}

	/** Fills one column, index 0 = y0 - Y_BELOW. */
	private void column(int dx, int dz, BlockState[] col) {
		java.util.Arrays.fill(col, AIR);
		double d = Math.sqrt(dx * dx + dz * dz);
		int floorTop = Y_BELOW - 1; // index of the top floor block (y0 - 1)
		boolean corridor = Math.abs(dx) <= CORRIDOR_HALF + 1 && dz >= R - 2 && dz <= GATE_Z;

		if (d > R + CLIFF + 0.5 && !corridor) return; // outside: void

		if (d <= R || corridor) {
			// floor
			for (int i = 0; i < floorTop; i++) col[i] = PACKED;
			BlockState top = floorBlock(dx, dz);
			col[floorTop] = top;
			if (top == SNOW && hash(dx, dz, 41) < 0.3) col[floorTop + 1] = SNOW_LAYER;
			if (!corridor && dx % 10 == 0 && dz % 10 == 0 && d < R - 4) col[floorTop + 6] = LIGHT;
			for (Pillar pl : pillars) pillar(pl, dx, dz, col, floorTop);
		}
		if (corridor) {
			boolean wall = Math.abs(dx) == CORRIDOR_HALF + 1;
			if (dz >= GATE_Z) {
				// end wall behind the gate, the gate itself in front of it
				for (int i = 0; i < col.length; i++) col[i] = i <= floorTop || i > floorTop + CORRIDOR_HEIGHT ? PACKED : AIR;
				if (dz == GATE_Z) {
					for (int i = floorTop + 1; i <= floorTop + CORRIDOR_HEIGHT; i++)
						col[i] = wall ? BLUE : gate();
				}
				if (dz == GATE_Z) col[floorTop + CORRIDOR_HEIGHT + 1] = BLUE;
				for (int i = floorTop + CORRIDOR_HEIGHT + 2; i < col.length; i++) col[i] = i < floorTop + 30 ? PACKED : AIR;
				return;
			}
			if (wall || d > R) {
				// corridor walls and roof inside the cliff
				int top = cliffHeight(dx, dz, Math.max(d, R + 3));
				for (int i = floorTop + 1; i <= floorTop + top && i < col.length; i++) {
					boolean inside = !wall && i <= floorTop + CORRIDOR_HEIGHT;
					col[i] = inside ? AIR : cliffBlock(dx, i, dz, i == floorTop + top);
				}
				if (!wall && d > R) {
					col[floorTop + CORRIDOR_HEIGHT + 1] = BLUE; // arch
					if (dz % 4 == 0) col[floorTop + CORRIDOR_HEIGHT] = LANTERN;
				}
			}
			return;
		}

		if (d <= R) return; // the fighting floor: flat (pillars only)

		// cliffs
		int top = cliffHeight(dx, dz, d);
		for (int i = 0; i <= floorTop + top && i < col.length; i++)
			col[i] = cliffBlock(dx, i, dz, i == floorTop + top);
		if (top > 4 && hash(dx, dz, 77) < 0.035) col[floorTop + 2] = LANTERN; // cold lights in the cliff foot
	}

	private BlockState gate() {
		return FogGateBlock.state(DragonKind.GLACIUS, Direction.SOUTH);
	}

	private static BlockState floorBlock(int dx, int dz) {
		double crack = Math.abs(noise(dx * 0.11, dz * 0.11, 3) - 0.5);
		if (crack < 0.018) return PACKED;
		double n = noise(dx * 0.07, dz * 0.07, 9);
		if (n > 0.72) return CALCITE;
		if (n < 0.24) return DIORITE;
		return SNOW;
	}

	/** Cliff height above the floor top for a column at distance d. */
	private static int cliffHeight(int dx, int dz, double d) {
		double ang = Math.atan2(dz, dx);
		double full = 26 + 18 * noise(Math.cos(ang) * 3 + 50, Math.sin(ang) * 3 + 50, 21) + 6 * noise(dx * 0.2, dz * 0.2, 23);
		double t = d - R;
		double lip = 2 + 3 * noise(dx * 0.3, dz * 0.3, 25);
		return (int) Math.min(full, lip + Math.pow(Math.max(0, t), 1.7) * 3.2);
	}

	private static BlockState cliffBlock(int dx, int i, int dz, boolean surface) {
		if (surface) return SNOW;
		double v = noise(dx * 0.18 + i * 0.07, dz * 0.18 - i * 0.05, 31);
		if (v > 0.78) return BLUE;
		if (v < 0.16) return ICE;
		return PACKED;
	}

	private static void pillar(Pillar pl, int dx, int dz, BlockState[] col, int floorTop) {
		int px = dx - pl.x, pz = dz - pl.z;
		double pd = Math.sqrt(px * px + pz * pz);
		if (pd > pl.radius + 0.5) return;
		int h = pl.height - (int) (pd * 1.3) + (int) (hash(dx, dz, 53) * 3);
		for (int i = 1; i <= h; i++) {
			int idx = floorTop + i;
			if (idx >= col.length) break;
			col[idx] = i == h ? SNOW : pd < pl.radius - 1 ? BLUE : PACKED;
		}
	}

	/** Breaks every pillar (Glacius's phase change); the next build restores them. Returns the broken blocks. */
	public List<BlockPos> pillarBlocks(BlockPos o) {
		List<BlockPos> out = new ArrayList<>();
		for (Pillar pl : pillars) {
			for (int dx = -pl.radius; dx <= pl.radius; dx++)
				for (int dz = -pl.radius; dz <= pl.radius; dz++)
					for (int i = 1; i <= pl.height + 3; i++)
						out.add(o.offset(pl.x + dx, i - 1, pl.z + dz));
		}
		return out;
	}

	// --- deterministic noise -------------------------------------------------------------------------------

	static double hash(int x, int z, int salt) {
		long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 11) / (double) (1L << 53);
	}

	static double noise(double x, double z, int salt) {
		int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
		double fx = x - x0, fz = z - z0;
		fx = fx * fx * (3 - 2 * fx);
		fz = fz * fz * (3 - 2 * fz);
		double a = hash(x0, z0, salt), b = hash(x0 + 1, z0, salt), c = hash(x0, z0 + 1, salt), e = hash(x0 + 1, z0 + 1, salt);
		return (a + (b - a) * fx) * (1 - fz) + (c + (e - c) * fx) * fz;
	}
}
