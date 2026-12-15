package net.season6.dragons.arena;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.block.FogGateBlock;

/**
 * Vorgrath's arena: a round floor of blackstone and basalt (radius {@link #R}) in a crater of basalt cliffs veined
 * with magma, with lava pooled in hollows high up on the cliffs (out of reach, enclosed so it can't flow), obsidian
 * pillars to hide behind (they explode when Vorgrath enters phase 2) and a short corridor on the south side ending in
 * the golden mist. No lava or magma on the walkable floor. Every block is a pure function of the position, so building
 * again resets it (the phase-2 magma fissures too).
 */
public class AshArena implements ArenaLayout {
	public static final int R = 42;
	private static final int CLIFF = 11, Y_BELOW = 6, Y_ABOVE = 56;
	private static final int CORRIDOR_HALF = 2, CORRIDOR_HEIGHT = 6, GATE_Z = R + 8;
	/** Lava only lies in cliff hollows at least this high above the floor. */
	private static final int LAVA_MIN = 14;

	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState BASALT = Blocks.BASALT.defaultBlockState(), SMOOTH_BASALT = Blocks.SMOOTH_BASALT.defaultBlockState(),
			POLISHED_BASALT = Blocks.POLISHED_BASALT.defaultBlockState(), BLACKSTONE = Blocks.BLACKSTONE.defaultBlockState(),
			POLISHED = Blocks.POLISHED_BLACKSTONE.defaultBlockState(), BRICKS = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(),
			CRACKED = Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), CHISELED = Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(),
			GILDED = Blocks.GILDED_BLACKSTONE.defaultBlockState(), MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState(),
			OBSIDIAN = Blocks.OBSIDIAN.defaultBlockState(), CRYING = Blocks.CRYING_OBSIDIAN.defaultBlockState(),
			SHROOMLIGHT = Blocks.SHROOMLIGHT.defaultBlockState(), LAVA = Blocks.LAVA.defaultBlockState(),
			NETHERRACK = Blocks.NETHERRACK.defaultBlockState();
	private static final BlockState LIGHT = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 13);

	/** A cover pillar, relative to the origin. */
	public record Pillar(int x, int z, int radius, int height) {}

	private final List<Pillar> pillars = new ArrayList<>();

	public AshArena() {
		for (int i = 0; i < 8; i++) {
			double ang = i * Math.PI * 2 / 8 + Math.PI / 8 + (hash(i, 5, 7) - 0.5) * 0.5;
			int dist = 15 + (i % 3) * 7;
			// keep the way in from the south gate (+z) clear
			if (Math.abs(Math.atan2(Math.sin(ang - Math.PI / 2), Math.cos(ang - Math.PI / 2))) < 0.45) continue;
			int r = 2 + (i % 2);
			int h = 9 + (int) (hash(i, 13, 5) * 8);
			pillars.add(new Pillar((int) Math.round(Math.cos(ang) * dist), (int) Math.round(Math.sin(ang) * dist), r, h));
		}
	}

	public List<Pillar> pillars() {
		return pillars;
	}

	/** Blocks that belong to the cover pillars (Vorgrath's phase change blows them up). */
	public static boolean isPillarBlock(BlockState s) {
		return s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.BLACKSTONE)
				|| s.is(Blocks.GILDED_BLACKSTONE) || s.is(Blocks.POLISHED_BASALT);
	}

	@Override
	public int version() {
		return 1;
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

	/** Fills one column, index 0 = y0 - Y_BELOW. */
	private void column(int dx, int dz, BlockState[] col) {
		java.util.Arrays.fill(col, AIR);
		double d = Math.sqrt(dx * dx + dz * dz);
		int floorTop = Y_BELOW - 1; // index of the top floor block (y0 - 1)
		boolean corridor = Math.abs(dx) <= CORRIDOR_HALF + 1 && dz >= R - 2 && dz <= GATE_Z;

		if (d > R + CLIFF + 0.5 && !corridor) return; // outside: void

		if (d <= R || corridor) {
			for (int i = 0; i < floorTop; i++) col[i] = i < 2 ? NETHERRACK : BASALT;
			col[floorTop] = corridor && d > R ? BRICKS : floorBlock(dx, dz, d);
			if (!corridor && dx % 10 == 0 && dz % 10 == 0 && d < R - 4) col[floorTop + 6] = LIGHT;
			for (Pillar pl : pillars) pillar(pl, dx, dz, col, floorTop);
		}
		if (corridor) {
			boolean wall = Math.abs(dx) == CORRIDOR_HALF + 1;
			if (dz >= GATE_Z) {
				// end wall behind the gate, the gate itself in front of it
				for (int i = 0; i < col.length; i++) col[i] = i <= floorTop || i > floorTop + CORRIDOR_HEIGHT ? BRICKS : AIR;
				if (dz == GATE_Z) {
					for (int i = floorTop + 1; i <= floorTop + CORRIDOR_HEIGHT; i++)
						col[i] = wall ? CHISELED : gate();
					col[floorTop + CORRIDOR_HEIGHT + 1] = GILDED;
				}
				for (int i = floorTop + CORRIDOR_HEIGHT + 2; i < col.length; i++) col[i] = i < floorTop + 30 ? BASALT : AIR;
				return;
			}
			if (wall || d > R) {
				// corridor walls and roof inside the cliff
				int top = cliffHeight(dx, dz, Math.max(d, R + 3));
				for (int i = floorTop + 1; i <= floorTop + top && i < col.length; i++) {
					boolean inside = !wall && i <= floorTop + CORRIDOR_HEIGHT;
					col[i] = inside ? AIR : wall && i <= floorTop + CORRIDOR_HEIGHT ? (dz % 4 == 0 ? CHISELED : BRICKS) : cliffBlock(dx, i, dz, i == floorTop + top);
				}
				if (!wall && d > R) {
					col[floorTop + CORRIDOR_HEIGHT + 1] = POLISHED; // roof
					if (dz % 4 == 0) col[floorTop + CORRIDOR_HEIGHT] = SHROOMLIGHT;
				}
			}
			return;
		}

		if (d <= R) return; // the fighting floor: flat (pillars only)

		// cliffs
		int top = cliffHeight(dx, dz, d);
		for (int i = 0; i <= floorTop + top && i < col.length; i++)
			col[i] = cliffBlock(dx, i, dz, i == floorTop + top);
		if (top > 4 && hash(dx, dz, 77) < 0.04) col[floorTop + 2 + (int) (hash(dx, dz, 78) * 3)] = SHROOMLIGHT; // warm lights in the cliff foot
		// lava lying in hollows high up: only where every neighbour's surface is at least as high, so it can't flow
		if (top >= LAVA_MIN && floorTop + top < col.length && noise(dx * 0.16, dz * 0.16, 61) > 0.62 && (Math.abs(dx) > CORRIDOR_HALF + 4 || dz < R - 4)
				&& cliffHeight(dx + 1, dz, dist(dx + 1, dz)) >= top && cliffHeight(dx - 1, dz, dist(dx - 1, dz)) >= top
				&& cliffHeight(dx, dz + 1, dist(dx, dz + 1)) >= top && cliffHeight(dx, dz - 1, dist(dx, dz - 1)) >= top
				&& dist(dx + 1, dz) <= R + CLIFF + 0.5 && dist(dx - 1, dz) <= R + CLIFF + 0.5
				&& dist(dx, dz + 1) <= R + CLIFF + 0.5 && dist(dx, dz - 1) <= R + CLIFF + 0.5)
			col[floorTop + top] = LAVA;
	}

	private static double dist(int dx, int dz) {
		return Math.sqrt(dx * dx + dz * dz);
	}

	private BlockState gate() {
		return FogGateBlock.state(DragonKind.VORGRATH, Direction.SOUTH);
	}

	/** Blackstone and basalt in patches, polished-brick rings around the centre, a scatter of gilded blackstone. */
	private static BlockState floorBlock(int dx, int dz, double d) {
		if (d < 2.5) return CHISELED;
		if (Math.abs(d - 9) < 0.55 || Math.abs(d - 24) < 0.55) return hash(dx, dz, 43) < 0.25 ? CRACKED : BRICKS;
		double crack = Math.abs(noise(dx * 0.11, dz * 0.11, 3) - 0.5);
		if (crack < 0.02) return POLISHED;
		if (hash(dx, dz, 45) < 0.012) return GILDED;
		double n = noise(dx * 0.07, dz * 0.07, 9);
		if (n > 0.66) return SMOOTH_BASALT;
		if (n < 0.3) return BLACKSTONE;
		return BASALT;
	}

	/** Cliff height above the floor top for a column at distance d. */
	private static int cliffHeight(int dx, int dz, double d) {
		double ang = Math.atan2(dz, dx);
		double full = 26 + 18 * noise(Math.cos(ang) * 3 + 70, Math.sin(ang) * 3 + 70, 21) + 6 * noise(dx * 0.2, dz * 0.2, 23);
		double t = d - R;
		double lip = 2 + 3 * noise(dx * 0.3, dz * 0.3, 25);
		return (int) Math.min(full, lip + Math.pow(Math.max(0, t), 1.7) * 3.2);
	}

	private static BlockState cliffBlock(int dx, int i, int dz, boolean surface) {
		if (surface) return hash(dx, dz, 33) < 0.5 ? BLACKSTONE : SMOOTH_BASALT;
		// glowing magma veins running down the cliffs (not reachable from the floor: at least 3 up)
		double vein = Math.abs(noise(dx * 0.21 + i * 0.03, dz * 0.21 - i * 0.025, 37) - 0.5);
		if (i > Y_BELOW + 2 && vein < 0.025) return MAGMA;
		double v = noise(dx * 0.18 + i * 0.07, dz * 0.18 - i * 0.05, 31);
		if (v > 0.74) return BLACKSTONE;
		if (v < 0.2) return SMOOTH_BASALT;
		return BASALT.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
	}

	private static void pillar(Pillar pl, int dx, int dz, BlockState[] col, int floorTop) {
		int px = dx - pl.x, pz = dz - pl.z;
		double pd = Math.sqrt(px * px + pz * pz);
		if (pd > pl.radius + 0.5) return;
		int h = pl.height - (int) (pd * 1.3) + (int) (hash(dx, dz, 53) * 3);
		for (int i = 1; i <= h; i++) {
			int idx = floorTop + i;
			if (idx >= col.length) break;
			BlockState s;
			if (pd < pl.radius - 1) s = i % 4 == 2 ? MAGMA : OBSIDIAN; // glowing core showing through the cracks
			else s = hash(dx * 7 + i, dz, 57) < 0.22 ? CRYING : hash(dx, dz * 5 + i, 59) < 0.3 ? BLACKSTONE : OBSIDIAN;
			col[idx] = i == h ? (hash(dx, dz, 63) < 0.3 ? GILDED : BLACKSTONE) : s;
		}
	}

	/** Every position the pillars may occupy (Vorgrath's phase change). */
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
		return FrostArena.hash(x, z, salt + 1000);
	}

	static double noise(double x, double z, int salt) {
		return FrostArena.noise(x, z, salt + 1000);
	}
}
