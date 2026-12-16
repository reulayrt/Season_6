package net.season6.dragons.arena;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.block.FogGateBlock;

/**
 * Vorgrath's arena: a chamber in the throat of a volcano at night. A round floor of near-black blackstone and basalt
 * (radius {@link #R}) split by open lava cracks (about a block wide, lava a block down: step in and you burn), ringed
 * by a low brick rim with an invisible wall above it, then a lava moat two blocks
 * down, then sheer basalt walls veined with magma that lean inward toward the top (a crater throat, open to the night
 * sky in the middle), lava pouring down them in falls. Obsidian pillars to hide behind, each crowned with fire (they
 * explode when Vorgrath enters phase 2), and a tunnel south across the moat ending in the golden mist. Every block is
 * a pure function of the position, so building again resets it (the phase-2 magma fissures too).
 */
public class AshArena implements ArenaLayout {
	public static final int R = 42;
	/** Moat from the rim to the wall face; wall thickness; heights. */
	private static final int WALL_MIN = R + 7, WALL_THICK = 11, OUT = WALL_MIN + 3 + WALL_THICK;
	private static final int Y_BELOW = 6, Y_ABOVE = 62;
	private static final int CORRIDOR_HALF = 2, CORRIDOR_HEIGHT = 6, GATE_Z = R + 11;
	/** Moat lava: two layers, the surface two blocks below the floor. */
	private static final int MOAT_LAVA_LO = 2, MOAT_LAVA_HI = 3;
	private static final int FALLS = 12;
	/** Halfway between two lavafalls (they come every 30 degrees). */
	private static final List<Double> CLING = List.of(0.0, -Math.PI / 3, -Math.PI * 2 / 3, Math.PI);

	private static final BlockState AIR = Blocks.AIR.defaultBlockState(), BARRIER = Blocks.BARRIER.defaultBlockState();
	private static final BlockState BASALT = Blocks.BASALT.defaultBlockState(), POLISHED_BASALT = Blocks.POLISHED_BASALT.defaultBlockState(),
			BLACKSTONE = Blocks.BLACKSTONE.defaultBlockState(), POLISHED = Blocks.POLISHED_BLACKSTONE.defaultBlockState(),
			BRICKS = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), CRACKED = Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState(),
			CHISELED = Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(), GILDED = Blocks.GILDED_BLACKSTONE.defaultBlockState(),
			MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState(), OBSIDIAN = Blocks.OBSIDIAN.defaultBlockState(),
			CRYING = Blocks.CRYING_OBSIDIAN.defaultBlockState(), SHROOMLIGHT = Blocks.SHROOMLIGHT.defaultBlockState(),
			NETHERRACK = Blocks.NETHERRACK.defaultBlockState(), FIRE = Blocks.FIRE.defaultBlockState(),
			COBBLED_DEEPSLATE = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
	private static final BlockState LAVA = Blocks.LAVA.defaultBlockState(), LAVA_SPOUT = LAVA.setValue(LiquidBlock.LEVEL, 1),
			LAVA_FALLING = LAVA.setValue(LiquidBlock.LEVEL, 8);
	private static final BlockState LIGHT = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15);

	/** A cover pillar, relative to the origin. */
	public record Pillar(int x, int z, int radius, int height) {}
	/** A lavafall: falls in column (fx, fz) from {@code top} blocks above the floor, fed by a source in the wall at (bx, bz). */
	private record Fall(int fx, int fz, int bx, int bz, int top) {}

	private final List<Pillar> pillars = new ArrayList<>();
	private final List<Fall> falls = new ArrayList<>();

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
		for (int i = 0; i < FALLS; i++) {
			double ang = Math.PI / 2 + (i + 0.5) * Math.PI * 2 / FALLS + (hash(i, 31, 3) - 0.5) * 0.25;
			if (Math.abs(Math.atan2(Math.sin(ang - Math.PI / 2), Math.cos(ang - Math.PI / 2))) < 0.5) continue; // not over the tunnel
			boolean nearCling = false;
			for (double c : CLING) if (Math.abs(Math.atan2(Math.sin(ang - c), Math.cos(ang - c))) < 0.15) nearCling = true;
			if (nearCling) continue; // leave the wall clear where Vorgrath clings
			double face = wallInner(ang);
			int top = 22 + (int) (hash(i, 37, 9) * 12);
			// three columns side by side: a broad curtain of lava
			for (int k = -1; k <= 1; k++) {
				double a = ang + k / (face - 1.2);
				double c = Math.cos(a), s = Math.sin(a);
				int fx = (int) Math.round(c * (face - 1.2)), fz = (int) Math.round(s * (face - 1.2));
				// one step outward along the main axis: the source sits in the wall behind the fall
				int bx = fx, bz = fz;
				if (Math.abs(c) > Math.abs(s)) bx += c > 0 ? 1 : -1;
				else bz += s > 0 ? 1 : -1;
				if (fallAt(fx, fz) == null && fallAt(bx, bz) == null) falls.add(new Fall(fx, fz, bx, bz, top));
			}
		}
	}

	public List<Pillar> pillars() {
		return pillars;
	}

	/** Blocks that belong to the cover pillars and their fires (Vorgrath's phase change blows them up). */
	public static boolean isPillarBlock(BlockState s) {
		return s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.BLACKSTONE)
				|| s.is(Blocks.GILDED_BLACKSTONE) || s.is(Blocks.POLISHED_BASALT) || s.is(Blocks.NETHERRACK) || s.is(Blocks.FIRE);
	}

	@Override
	public int version() {
		return 4;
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
		int r = OUT + 1;
		return new AABB(o.getX() - r, o.getY() - Y_BELOW - 24, o.getZ() - r, o.getX() + r + 1, o.getY() + Y_ABOVE + 64, o.getZ() + r + 1);
	}

	@Override
	public int chunkRadius() {
		return (OUT + 16) / 16 + 1;
	}

	@Override
	public void build(ServerLevel level, BlockPos o) {
		int r = OUT + 1;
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
		double d = Math.sqrt(dx * dx + dz * dz), ang = Math.atan2(dz, dx);
		int floorTop = Y_BELOW - 1; // index of the top floor block (y0 - 1)
		boolean corridor = Math.abs(dx) <= CORRIDOR_HALF + 1 && dz >= R - 2 && dz <= GATE_Z;
		double inner = wallInner(ang);

		if (d > OUT + 0.5 && !corridor) return; // outside: void

		if (corridor) {
			corridorColumn(dx, dz, d, inner, col, floorTop);
			return;
		}

		if (d <= R) {
			// the floor
			for (int i = 0; i < floorTop; i++) col[i] = i < 2 ? NETHERRACK : edgeRock(dx, i, dz, d);
			if (d <= R - 2 && d > 3 && isCrack(dx, dz) && !underPillar(dx, dz)) {
				// an open crack: lava a block down
				col[floorTop] = AIR;
				col[floorTop - 1] = LAVA;
			} else {
				col[floorTop] = floorBlock(dx, dz, d);
			}
			if (dx % 10 == 0 && dz % 10 == 0 && d < R - 4) col[floorTop + 6] = LIGHT;
			for (Pillar pl : pillars) pillar(pl, dx, dz, col, floorTop);
			if (d > R - 1) {
				// the rim: a low brick wall with an invisible one above it, so nobody falls into the moat
				col[floorTop + 1] = hash(dx, dz, 81) < 0.2 ? CRACKED : BRICKS;
				for (int i = floorTop + 2; i <= floorTop + 7; i++) col[i] = BARRIER;
			}
			overhang(dx, dz, d, ang, inner, col, floorTop);
			return;
		}

		Fall fall = fallAt(dx, dz);
		boolean front = fall != null && fall.fx == dx && fall.fz == dz, back = fall != null && !front;
		if (front || d < inner && !back) {
			// the moat
			col[0] = BASALT;
			col[1] = BASALT;
			for (int i = MOAT_LAVA_LO; i <= MOAT_LAVA_HI; i++) col[i] = LAVA;
			overhang(dx, dz, d, ang, inner, col, floorTop);
			if (front) {
				// a lavafall: pouring out of the wall at its top, straight down into the moat
				for (int i = MOAT_LAVA_HI + 1; i < floorTop + fall.top; i++) col[i] = LAVA_FALLING;
				col[floorTop + fall.top] = LAVA_SPOUT;
			}
			return;
		}

		// the crater wall
		int top = Math.max(wallTop(dx, dz, ang), back ? fall.top + 2 : 0);
		for (int i = 0; i <= floorTop + top && i < col.length; i++) col[i] = wallBlock(dx, i, dz, i == floorTop + top);
		if (back) col[floorTop + fall.top] = LAVA; // the source feeding the fall
	}

	private void corridorColumn(int dx, int dz, double d, double inner, BlockState[] col, int floorTop) {
		boolean wall = Math.abs(dx) == CORRIDOR_HALF + 1;
		for (int i = 0; i < floorTop; i++) col[i] = i < 2 ? NETHERRACK : BASALT;
		col[floorTop] = d > R ? BRICKS : floorBlock(dx, dz, d);
		boolean inWall = d >= inner - 1;
		int above = inWall ? wallTop(dx, dz, Math.atan2(dz, dx)) : 0;
		if (dz >= GATE_Z) {
			// end wall behind the gate, the gate itself in front of it
			for (int i = 0; i < col.length; i++) col[i] = i <= floorTop || i > floorTop + CORRIDOR_HEIGHT ? BRICKS : AIR;
			if (dz == GATE_Z) {
				for (int i = floorTop + 1; i <= floorTop + CORRIDOR_HEIGHT; i++) col[i] = wall ? CHISELED : gate();
				col[floorTop + CORRIDOR_HEIGHT + 1] = GILDED;
			}
			for (int i = floorTop + CORRIDOR_HEIGHT + 2; i < col.length; i++) col[i] = i <= floorTop + above ? BASALT : AIR;
			return;
		}
		if (!wall && d <= R) return; // the tunnel mouth on the floor: open
		// tunnel walls and roof; inside the crater wall the rock goes on above it
		for (int i = floorTop + 1; i <= floorTop + CORRIDOR_HEIGHT + 1; i++) {
			boolean inside = !wall && i <= floorTop + CORRIDOR_HEIGHT;
			col[i] = inside ? AIR : wall && i <= floorTop + CORRIDOR_HEIGHT ? (dz % 4 == 0 ? CHISELED : BRICKS) : POLISHED;
		}
		if (!wall && dz % 4 == 0) col[floorTop + CORRIDOR_HEIGHT] = SHROOMLIGHT;
		if (inWall) for (int i = floorTop + CORRIDOR_HEIGHT + 2; i <= floorTop + above && i < col.length; i++) col[i] = wallBlock(dx, i, dz, i == floorTop + above);
	}

	/** The crater wall leaning inward near the top: rock from some height up to the wall top, further in the higher. */
	private static void overhang(int dx, int dz, double d, double ang, double inner, BlockState[] col, int floorTop) {
		double start = 30 + 6 * noise(Math.cos(ang) * 3 + 40, Math.sin(ang) * 3 + 40, 91) + (inner - d) * 1.6;
		int top = wallTop(dx, dz, ang);
		for (int i = floorTop + (int) Math.ceil(start); i <= floorTop + top && i < col.length; i++)
			col[i] = wallBlock(dx, i, dz, i == floorTop + top);
	}

	/** Where Vorgrath clings to the crater wall (radians, x = cos, z = sin): east, two to the north, west; between two lavafalls. */
	public List<Double> clingAngles() {
		return CLING;
	}

	private Fall fallAt(int dx, int dz) {
		for (Fall f : falls) if (f.fx == dx && f.fz == dz || f.bx == dx && f.bz == dz) return f;
		return null;
	}

	private boolean underPillar(int dx, int dz) {
		for (Pillar pl : pillars) {
			int px = dx - pl.x, pz = dz - pl.z;
			if (px * px + pz * pz <= (pl.radius + 1) * (pl.radius + 1)) return true;
		}
		return false;
	}

	private BlockState gate() {
		return FogGateBlock.state(DragonKind.VORGRATH, Direction.SOUTH);
	}

	/** Where the moat ends and the wall starts, by angle (jagged). */
	private static double wallInner(double ang) {
		return WALL_MIN + 2.4 * noise(Math.cos(ang) * 4 + 20, Math.sin(ang) * 4 + 20, 71) + 0.8 * noise(Math.cos(ang) * 11 + 5, Math.sin(ang) * 11 + 5, 72);
	}

	/** Wall height above the floor top: 40-58, jagged. */
	private static int wallTop(int dx, int dz, double ang) {
		return (int) (40 + 14 * noise(Math.cos(ang) * 3 + 70, Math.sin(ang) * 3 + 70, 21) + 4 * noise(dx * 0.2, dz * 0.2, 23));
	}

	/** Crack lines across the floor (two networks), about a block wide wherever they run (no pools where the noise is flat). */
	private static boolean isCrack(int dx, int dz) {
		return contour(dx * 0.085, dz * 0.085, 0.085, 3) || contour(dx * 0.06 + 31, dz * 0.06 - 17, 0.06, 4);
	}

	/** True within ~0.6 blocks of where the noise crosses 0.5 (distance = difference / gradient). */
	private static boolean contour(double x, double z, double step, int seed) {
		double n = noise(x, z, seed);
		double gx = (noise(x + step, z, seed) - noise(x - step, z, seed)) * 0.5, gz = (noise(x, z + step, seed) - noise(x, z - step, seed)) * 0.5;
		double g = Math.sqrt(gx * gx + gz * gz);
		return g > 0.006 && Math.abs(n - 0.5) < g * 0.6;
	}

	/** Near-black: blackstone with polished patches; polished-brick rings around the centre, a few gilded flecks. */
	private static BlockState floorBlock(int dx, int dz, double d) {
		if (d < 2.5) return CHISELED;
		if (Math.abs(d - 9) < 0.55 || Math.abs(d - 24) < 0.55) return hash(dx, dz, 43) < 0.25 ? CRACKED : BRICKS;
		if (hash(dx, dz, 45) < 0.006) return GILDED;
		double n = noise(dx * 0.07, dz * 0.07, 9);
		if (n > 0.7) return POLISHED;
		return BLACKSTONE;
	}

	/** The plateau's sides above the moat: basalt with a glowing seam now and then. */
	private static BlockState edgeRock(int dx, int i, int dz, double d) {
		if (d > R - 1.5 && i >= MOAT_LAVA_HI && hash(dx * 3 + i, dz, 83) < 0.18) return MAGMA;
		return BASALT;
	}

	private static BlockState wallBlock(int dx, int i, int dz, boolean surface) {
		if (surface) return hash(dx, dz, 33) < 0.5 ? BLACKSTONE : BASALT;
		// glowing magma veins running down the wall (not reachable: the moat is in front)
		double vein = Math.abs(noise(dx * 0.2 + i * 0.035, dz * 0.2 - i * 0.03, 37) - 0.5);
		if (vein < 0.04) return MAGMA;
		if (i <= MOAT_LAVA_HI + 2 && hash(dx, dz * 7 + i, 39) < 0.25) return MAGMA; // seared at the lava line
		double v = noise(dx * 0.18 + i * 0.07, dz * 0.18 - i * 0.05, 31);
		if (v > 0.72) return BLACKSTONE;
		if (v < 0.22) return BLACKSTONE;
		return BASALT.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
	}

	/** An obsidian pillar with a magma core showing through, crowned with netherrack burning forever. */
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
			col[idx] = i == h ? (pd < 1.5 ? NETHERRACK : hash(dx, dz, 63) < 0.3 ? GILDED : BLACKSTONE) : s;
		}
		if (pd < 1.5 && floorTop + h + 1 < col.length) col[floorTop + h + 1] = FIRE;
	}

	/** Every position the pillars (and their fires) may occupy (Vorgrath's phase change). */
	public List<BlockPos> pillarBlocks(BlockPos o) {
		List<BlockPos> out = new ArrayList<>();
		for (Pillar pl : pillars) {
			for (int dx = -pl.radius; dx <= pl.radius; dx++)
				for (int dz = -pl.radius; dz <= pl.radius; dz++)
					for (int i = 1; i <= pl.height + 4; i++)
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
