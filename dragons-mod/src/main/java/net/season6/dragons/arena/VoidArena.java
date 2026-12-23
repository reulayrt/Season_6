package net.season6.dragons.arena;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.block.FogGateBlock;

/**
 * The Ender Dragon's arena (1.17.0): an island adrift in the void under the End's sky. A round floor (radius {@link #R})
 * of end stone bricks laid as a galaxy: two spiral arms of obsidian and blackstone sweeping out from a crying-obsidian
 * heart, purpur rings, crying-obsidian stars scattered through the arms. A low purpur rim with an invisible wall above it
 * keeps everyone on; past it the island's underside hangs into the void, rough end stone tapering to a point
 * {@link #DEPTH} blocks down, with amethyst at its tip. Shards of rock drift round it out to {@link #DEBRIS_R}. A bridge
 * with a low wall runs south over the void to the golden mist. Every block is a pure function of the position, so
 * building again resets it (the dragon's void tears in the floor close, the pillars' bands light up again).
 * <p>
 * Since 1.19.0 six obsidian pillars ({@link Pillar}) ring the floor in place of 1.17.0's short spires, one per crystal
 * trial ({@link Trial}): 18-24 blocks high, banded in the trial's colour, a spiral ramp of purpur slabs winding up round
 * each ({@link #RISE} blocks a turn, walkable without jumping), a crying-obsidian pedestal on top for its end crystal. The
 * parkour and target courses ({@link TrialCourses}) float far out in the void to the north.
 */
public class VoidArena implements ArenaLayout {
	public static final int R = 38;
	/** How far the underside hangs below the floor at the middle; drifting rock out to this radius. */
	public static final int DEPTH = 24, DEBRIS_R = 96;
	private static final int Y_BELOW = 32, Y_ABOVE = 34;
	private static final int FLOOR_TOP = Y_BELOW - 1;
	private static final int BRIDGE_HALF = 3, GATE_Z = R + 11, GATE_HEIGHT = 6;

	private static final BlockState AIR = Blocks.AIR.defaultBlockState(), BARRIER = Blocks.BARRIER.defaultBlockState();
	private static final BlockState END_STONE = Blocks.END_STONE.defaultBlockState(), BRICKS = Blocks.END_STONE_BRICKS.defaultBlockState(),
			OBSIDIAN = Blocks.OBSIDIAN.defaultBlockState(), CRYING = Blocks.CRYING_OBSIDIAN.defaultBlockState(),
			BLACKSTONE = Blocks.POLISHED_BLACKSTONE.defaultBlockState(), BLACK_BRICKS = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(),
			PURPUR = Blocks.PURPUR_BLOCK.defaultBlockState(), PILLAR = Blocks.PURPUR_PILLAR.defaultBlockState(),
			AMETHYST = Blocks.AMETHYST_BLOCK.defaultBlockState(), BUDDING = Blocks.BUDDING_AMETHYST.defaultBlockState(),
			DEEPSLATE = Blocks.DEEPSLATE_TILES.defaultBlockState();
	private static final BlockState ROD = Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP);
	private static final BlockState RAMP_SLAB = Blocks.PURPUR_SLAB.defaultBlockState();
	private static final BlockState LIGHT = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 12);

	/** A crystal pillar (relative to the origin): its trial, its height (top surface over the floor), where its ramp starts. */
	public record Pillar(int x, int z, int height, Trial trial, double start) {}
	/** Pillars: the core's radius, the ramp's ring, how far from the middle they stand; blocks the ramp climbs per turn. */
	public static final double CORE = 2.6, RAMP_OUT = 4.5, PILLAR_DIST = 26.0;
	public static final int RISE = 8;
	private static final int[] HEIGHTS = { 18, 22, 20, 24, 19, 23 };
	/** A drifting shard of rock: centre, size, its top's height over the floor. */
	private record Shard(int x, int z, int radius, int top, int depth) {}

	private final List<Pillar> pillars = new ArrayList<>();
	private final List<Shard> shards = new ArrayList<>();

	public VoidArena() {
		// six pillars 60 degrees apart, none in line with the way in from the south gate (+z: between the 60 and 120 ones)
		Trial[] trials = Trial.values();
		for (int i = 0; i < 6; i++) {
			double ang = i * Math.PI * 2 / 6;
			int x = (int) Math.round(Math.cos(ang) * PILLAR_DIST), z = (int) Math.round(Math.sin(ang) * PILLAR_DIST);
			pillars.add(new Pillar(x, z, HEIGHTS[i], trials[i], Math.atan2(-z, -x))); // the ramp starts on the side facing the middle
		}
		for (int i = 0; i < 22; i++) {
			double ang = i * Math.PI * 2 / 22 + (hash(i, 21, 3) - 0.5) * 0.25;
			if (Math.abs(wrap(ang - Math.PI / 2)) < 0.28) continue; // not over the bridge
			int dist = R + 16 + (int) (hash(i, 23, 9) * (DEBRIS_R - R - 22));
			int r = 2 + (int) (hash(i, 29, 2) * 4);
			shards.add(new Shard((int) Math.round(Math.cos(ang) * dist), (int) Math.round(Math.sin(ang) * dist), r,
					-14 + (int) (hash(i, 27, 11) * 34), r + 2 + (int) (hash(i, 31, 4) * 6)));
		}
	}

	public List<Pillar> pillars() {
		return pillars;
	}

	public Pillar pillar(Trial t) {
		for (Pillar p : pillars) if (p.trial == t) return p;
		return null;
	}

	/** Where a pillar's crystal stands (on its pedestal). */
	public static Vec3 crystalPos(BlockPos o, Pillar p) {
		return new Vec3(o.getX() + p.x + 0.5, o.getY() + p.height + 1, o.getZ() + p.z + 0.5);
	}

	/** The pillar's coloured blocks (bands, crown ring): they go dark when its crystal is destroyed. */
	public List<BlockPos> bands(BlockPos o, Pillar p) {
		List<BlockPos> out = new ArrayList<>();
		net.minecraft.world.level.block.Block band = p.trial.band();
		int r = (int) Math.ceil(CORE);
		for (int dx = -r; dx <= r; dx++)
			for (int dz = -r; dz <= r; dz++)
				for (int i = 1; i <= p.height; i++) {
					BlockPos pos = new BlockPos(o.getX() + p.x + dx, o.getY() + i - 1, o.getZ() + p.z + dz);
					if (original(o, pos).is(band)) out.add(pos);
				}
		return out;
	}

	/** Within a pillar's footprint (core and ramp) plus {@code margin}: no mobs spawn there. */
	public boolean nearPillar(double dx, double dz, double margin) {
		for (Pillar p : pillars) {
			double ex = dx - p.x - 0.5, ez = dz - p.z - 0.5;
			if (ex * ex + ez * ez < (RAMP_OUT + margin) * (RAMP_OUT + margin)) return true;
		}
		return false;
	}

	@Override
	public int version() {
		return 3;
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
		return 180.0F;
	}

	@Override
	public Vec3 bossSpawn(BlockPos o) {
		return new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 6.5);
	}

	@Override
	public AABB bounds(BlockPos o) {
		int r = DEBRIS_R + 4;
		// the island and its debris, and the trial courses far out to the north
		return new AABB(o.getX() - r, o.getY() - Y_BELOW - 24, o.getZ() - TrialCourses.reachNorth(), o.getX() + r + 1, o.getY() + Y_ABOVE + 64, o.getZ() + r + 1);
	}

	@Override
	public int chunkRadius() {
		return (DEBRIS_R + 16) / 16 + 1;
	}

	/** Lowest y of the island under (dx, dz) (relative to the origin's floor block), or 1 if there is no island there. */
	public static int bottom(int dx, int dz) {
		double d = Math.sqrt(dx * dx + dz * dz);
		if (d > R + 2.5) return 1;
		return -1 - underside(dx, dz, d);
	}

	@Override
	public void build(ServerLevel level, BlockPos o) {
		int r = DEBRIS_R + 3;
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
		TrialCourses.build(level, o);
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
		Arrays.fill(col, AIR);
		double d = Math.sqrt(dx * dx + dz * dz);
		for (Shard s : shards) shard(s, dx, dz, col);
		boolean bridge = Math.abs(dx) <= BRIDGE_HALF && dz >= R - 2 && dz <= GATE_Z + 2;
		if (bridge && d > R - 0.5) {
			bridgeColumn(dx, dz, col);
			return;
		}
		if (d > R + 2.5) return;
		// the island: the floor, its underside hanging into the void
		int low = FLOOR_TOP - underside(dx, dz, d);
		for (int i = Math.max(0, low); i < FLOOR_TOP; i++) col[i] = undersideBlock(dx, i, dz, i == low, FLOOR_TOP - i);
		if (d > R + 0.5) {
			// the outer lip, a step down from the rim
			col[FLOOR_TOP] = hash(dx, dz, 91) < 0.3 ? END_STONE : BRICKS;
			return;
		}
		col[FLOOR_TOP] = floorBlock(dx, dz, d);
		if (dx % 10 == 0 && dz % 10 == 0 && d < R - 4) col[FLOOR_TOP + 7] = LIGHT;
		for (Pillar s : pillars) pillar(s, dx, dz, col);
		if (d > R - 1) {
			col[FLOOR_TOP + 1] = hash(dx, dz, 81) < 0.25 ? PILLAR : PURPUR;
			for (int i = FLOOR_TOP + 2; i <= FLOOR_TOP + 8; i++) col[i] = BARRIER;
		}
	}

	/** How far the island hangs below its floor block at (dx, dz): deep in the middle, a few blocks at the edge, ragged. */
	private static int underside(int dx, int dz, double d) {
		double k = Math.min(1.0, d / (R + 2.5));
		double shape = DEPTH * Math.pow(1.0 - k * k, 0.8);
		double ragged = 5.0 * noise(dx * 0.09 + 31, dz * 0.09 - 17, 41) + 2.5 * noise(dx * 0.27, dz * 0.27, 43) - 3.0;
		return Math.max(3, (int) Math.round(shape + ragged * (0.4 + 0.6 * k)));
	}

	/** End stone with obsidian streaks; amethyst crystals at the tip hanging into the void. */
	private static BlockState undersideBlock(int dx, int i, int dz, boolean tip, int depth) {
		if (tip && depth > DEPTH - 8 && hash(dx, dz, 45) < 0.6) return hash(dx * 3, dz, 47) < 0.3 ? BUDDING : AMETHYST;
		if (depth <= 4) return END_STONE; // the diggable top layers
		double band = noise(dx * 0.06 + i * 0.12, dz * 0.06, 49);
		if (band > 0.74) return OBSIDIAN;
		if (band < 0.18 && depth > 10) return DEEPSLATE;
		return END_STONE;
	}

	/**
	 * A galaxy in stone: end stone bricks, two spiral arms of obsidian and blackstone sweeping out from a crying-obsidian
	 * heart, purpur rings at 12 and 27, crying-obsidian stars strewn through the arms, a few bricks of blackstone.
	 */
	private static BlockState floorBlock(int dx, int dz, double d) {
		if (d < 2.0) return CRYING;
		if (d < 3.2) return OBSIDIAN;
		if (Math.abs(d - 12) < 0.55 || Math.abs(d - 27) < 0.55) return hash(dx, dz, 51) < 0.15 ? PILLAR : PURPUR;
		double ang = Math.atan2(dz, dx);
		double arm = armDistance(ang, d);
		if (arm < 0.16) return hash(dx, dz, 53) < 0.1 ? CRYING : OBSIDIAN;
		if (arm < 0.32) {
			if (hash(dx, dz, 55) < 0.08) return CRYING; // stars in the arms
			return hash(dx, dz, 57) < 0.45 ? BLACK_BRICKS : BLACKSTONE;
		}
		if (hash(dx, dz, 59) < 0.012) return CRYING; // a lone star
		double n = noise(dx * 0.08, dz * 0.08, 61);
		if (n > 0.78) return END_STONE;
		return BRICKS;
	}

	/** Angular distance (0 on an arm, up to 0.5 between them) from (ang, d) to the nearest of the two spiral arms. */
	private static double armDistance(double ang, double d) {
		double phase = ang / Math.PI * 0.5 - Math.log(1.0 + d / 6.0) * 0.55; // turns: two arms, half a turn apart
		double f = phase - Math.floor(phase); // 0..1 over a full turn
		double dd = Math.abs(((f * 2.0) % 1.0) - 0.5); // two arms: 0.5 on an arm, 0 between
		return (0.5 - dd) * (1.0 - Math.min(1.0, d / (R * 1.4))); // arms thin out toward the rim
	}

	/**
	 * A crystal pillar: an obsidian core flecked with crying obsidian, banded every 4 blocks from 6 above the floor in its trial's colour, the
	 * crown ringed with it, a crying-obsidian pedestal in the middle for the crystal. Round it a spiral ramp climbs
	 * {@link #RISE} blocks a turn from the floor (starting on the side facing the middle) to the crown, in half-block
	 * steps (purpur slabs on purpur): walkable without jumping on its outer half.
	 */
	private static void pillar(Pillar s, int dx, int dz, BlockState[] col) {
		int px = dx - s.x, pz = dz - s.z;
		double pd = Math.sqrt(px * px + pz * pz);
		if (pd > RAMP_OUT) return;
		int h = s.height;
		BlockState band = s.trial.band().defaultBlockState();
		if (pd <= CORE) {
			for (int i = 1; i <= h; i++) {
				BlockState b = hash(dx * 7 + i, dz, 65) < 0.12 ? CRYING : OBSIDIAN;
				if (pd > 1.5 && i % 4 == 3 && i >= 7 && i < h - 1) b = band; // the bands, on the outer shell (above the build zone: never "built", never smashed)
				col[FLOOR_TOP + i] = b;
			}
			col[FLOOR_TOP + h] = pd > 1.6 ? band : pd < 0.5 ? CRYING : OBSIDIAN; // the crown
			if (pd < 0.5) col[FLOOR_TOP + h + 1] = CRYING; // the pedestal
			return;
		}
		double f = (Math.atan2(pz, px) - s.start) / (Math.PI * 2);
		f -= Math.floor(f);
		for (int k = 0; ; k++) {
			double level = (f + k) * RISE;
			if (level > h + 0.01) break;
			int half = (int) Math.round(level * 2);
			if (half <= 0) continue;
			int n = (half + 1) / 2; // the block the step is in: surface at n (a full block) or n - 0.5 (a bottom slab)
			if (n > h) break;
			col[FLOOR_TOP + n] = half % 2 == 1 ? RAMP_SLAB : PURPUR;
			if (n >= 2) col[FLOOR_TOP + n - 1] = PURPUR;
		}
	}

	/** The bridge south over the void: purpur on end stone, a low wall each side with an invisible wall above, the gate in an obsidian arch. */
	private void bridgeColumn(int dx, int dz, BlockState[] col) {
		boolean wall = Math.abs(dx) == BRIDGE_HALF;
		int under = 2 + (int) (hash(dx, dz, 71) * 2);
		for (int i = FLOOR_TOP - under; i < FLOOR_TOP; i++) col[i] = i == FLOOR_TOP - under ? OBSIDIAN : END_STONE;
		col[FLOOR_TOP] = wall ? BRICKS : dz % 4 == 0 ? PILLAR : PURPUR;
		if (dz > GATE_Z) {
			// the arch's back wall
			for (int i = FLOOR_TOP + 1; i <= FLOOR_TOP + GATE_HEIGHT + 2; i++) col[i] = OBSIDIAN;
			if (Math.abs(dx) <= 1) col[FLOOR_TOP + GATE_HEIGHT + 2] = CRYING;
			return;
		}
		if (dz == GATE_Z) {
			for (int i = FLOOR_TOP + 1; i <= FLOOR_TOP + GATE_HEIGHT; i++) col[i] = wall ? OBSIDIAN : gate();
			col[FLOOR_TOP + GATE_HEIGHT + 1] = wall ? OBSIDIAN : Math.abs(dx) == 0 ? CRYING : BLACK_BRICKS;
			if (wall) col[FLOOR_TOP + GATE_HEIGHT + 2] = ROD;
			return;
		}
		if (wall) {
			col[FLOOR_TOP + 1] = dz % 4 == 0 ? PILLAR : PURPUR;
			for (int i = FLOOR_TOP + 2; i <= FLOOR_TOP + 8; i++) col[i] = BARRIER;
			if (dz % 6 == 0) col[FLOOR_TOP + 2] = ROD;
		}
	}

	private BlockState gate() {
		return FogGateBlock.state(DragonKind.ENDER, Direction.SOUTH);
	}

	/** A drifting shard of rock: flat-ish top, tapering to a point below. */
	private static void shard(Shard s, int dx, int dz, BlockState[] col) {
		int px = dx - s.x, pz = dz - s.z;
		double pd = Math.sqrt(px * px + pz * pz);
		if (pd > s.radius + 1.5) return;
		int top = FLOOR_TOP + s.top;
		for (int k = 0; k <= s.depth; k++) {
			int i = top - k;
			if (i < 0 || i >= col.length) continue;
			double rr = s.radius * (1.0 - (double) k / (s.depth + 1)) + 0.9 * noise(px * 0.4 + k * 0.2, pz * 0.4, 73);
			if (pd > rr) continue;
			col[i] = k == 0 ? (hash(dx, dz, 75) < 0.2 ? CRYING : END_STONE) : k == s.depth || pd > rr - 1 && hash(dx, dz * 3 + k, 77) < 0.3 ? OBSIDIAN : END_STONE;
		}
	}

	private static double wrap(double a) {
		return Math.atan2(Math.sin(a), Math.cos(a));
	}

	static double hash(int x, int z, int salt) {
		return FrostArena.hash(x, z, salt + 3000);
	}

	static double noise(double x, double z, int salt) {
		return FrostArena.noise(x, z, salt + 3000);
	}
}
