package net.season6.dragons.arena;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Ascendant arena's two isolated trial courses (1.19.0), floating in the void {@link #NORTH} blocks north of the
 * island and {@link #UP} above its floor (out of sight in the fog; the dragon waits while they run):
 * <ul>
 * <li>The Leap ({@link Trial#LEAP}): a parkour run of {@link #JUMPS} jumps from a start pad to a finish pad, heading
 * north with turns east or west, gaps of 1-3 blocks, steps up and down of one block (gaps of at most 2 going up),
 * single blocks, 2x2 platforms and three-block lines, each hanging a tail of purpur into the void. Fall off and you are
 * back on the start pad (the clock runs on).</li>
 * <li>The Archer ({@link Trial#ARCHER}): a walled deck facing north over {@link #SPOTS} target posts 12-42 blocks out
 * at different heights. Each attempt lights some of them as target blocks; the rest stay dark (obsidian).</li>
 * </ul>
 * Built with the arena (a fixed layout: the same course every fight). Positions here are world positions for the
 * arena at origin {@code o}.
 */
public final class TrialCourses {
	public static final int UP = 36, NORTH = 205, SIDE = 44, JUMPS = 24, SPOTS = 26;

	private static final BlockState PURPUR = Blocks.PURPUR_BLOCK.defaultBlockState(), PILLAR = Blocks.PURPUR_PILLAR.defaultBlockState(),
			BRICKS = Blocks.END_STONE_BRICKS.defaultBlockState(), OBSIDIAN = Blocks.OBSIDIAN.defaultBlockState(), CRYING = Blocks.CRYING_OBSIDIAN.defaultBlockState();
	private static final BlockState ROD = Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP);
	public static final BlockState TARGET = Blocks.TARGET.defaultBlockState(), DARK = OBSIDIAN;
	/** Hidden light (the arena has no daylight): over every platform, the pads, the deck and each target. */
	private static final BlockState LIGHT = Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 15);

	/** The Leap, relative to its start (the start pad's middle, at the height players stand). */
	private static final Map<BlockPos, BlockState> LEAP = new LinkedHashMap<>();
	/** The finish pad's middle (where players stand), relative to the start. */
	private static BlockPos leapFinish = BlockPos.ZERO;
	/** The Archer's deck and posts, relative to the deck's middle (standing height); and the target spots. */
	private static final Map<BlockPos, BlockState> ARCHER = new LinkedHashMap<>();
	private static final List<BlockPos> SPOT_LIST = new ArrayList<>();

	static {
		leap();
		archer();
	}

	private TrialCourses() {}

	public static BlockPos leapStart(BlockPos o) {
		return o.offset(-SIDE, UP, -NORTH);
	}

	public static BlockPos archerDeck(BlockPos o) {
		return o.offset(SIDE, UP, -NORTH);
	}

	/** The Leap's finish pad (its middle, where players stand). */
	public static BlockPos leapFinish(BlockPos o) {
		return leapStart(o).offset(leapFinish);
	}

	/** Standing on the finish pad. */
	public static boolean atFinish(BlockPos o, Vec3 p) {
		BlockPos f = leapStart(o).offset(leapFinish);
		return Math.abs(p.x - (f.getX() + 0.5)) <= 2.6 && Math.abs(p.z - (f.getZ() + 0.5)) <= 2.6 && p.y >= f.getY() - 0.2 && p.y <= f.getY() + 2.5;
	}

	/** Fallen off the course: this far below where it starts. */
	public static boolean fallen(BlockPos start, Vec3 p) {
		return p.y < start.getY() - 14;
	}

	/** The target spots (world positions), in a fixed order. */
	public static List<BlockPos> spots(BlockPos o) {
		BlockPos d = archerDeck(o);
		List<BlockPos> out = new ArrayList<>(SPOT_LIST.size());
		for (BlockPos s : SPOT_LIST) out.add(d.offset(s));
		return out;
	}

	/** Everything that belongs to the courses (arrows, dropped bows are cleared from it after a trial). */
	public static AABB area(BlockPos o) {
		BlockPos a = leapStart(o), b = archerDeck(o);
		return new AABB(a.getX() - 50, a.getY() - 30, a.getZ() - 110, b.getX() + 50, b.getY() + 40, a.getZ() + 20);
	}

	/** Builds both courses (every target spot dark). */
	public static void build(ServerLevel level, BlockPos o) {
		AABB box = area(o);
		for (int cx = ((int) box.minX) >> 4; cx <= ((int) box.maxX) >> 4; cx++)
			for (int cz = ((int) box.minZ) >> 4; cz <= ((int) box.maxZ) >> 4; cz++)
				level.getChunk(cx, cz);
		BlockPos s = leapStart(o);
		for (Map.Entry<BlockPos, BlockState> e : LEAP.entrySet()) set(level, s.offset(e.getKey()), e.getValue());
		BlockPos d = archerDeck(o);
		for (Map.Entry<BlockPos, BlockState> e : ARCHER.entrySet()) set(level, d.offset(e.getKey()), e.getValue());
	}

	/** Lights {@code lit} of the target spots (the rest dark); returns the lit ones. */
	public static List<BlockPos> lightTargets(ServerLevel level, BlockPos o, int lit, RandomSource random) {
		List<BlockPos> all = spots(o);
		List<BlockPos> order = new ArrayList<>(all);
		Collections.shuffle(order, new java.util.Random(random.nextLong()));
		List<BlockPos> on = new ArrayList<>(order.subList(0, Math.min(lit, order.size())));
		for (BlockPos p : all) set(level, p, on.contains(p) ? TARGET : DARK);
		return on;
	}

	public static void darkenTargets(ServerLevel level, BlockPos o) {
		for (BlockPos p : spots(o)) set(level, p, DARK);
	}

	private static void set(ServerLevel level, BlockPos p, BlockState s) {
		if (level.getBlockState(p) != s) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	// --- the Leap ---------------------------------------------------------------------------------------------

	private static void pad(Map<BlockPos, BlockState> m, BlockPos c, BlockState edge, BlockState mid) {
		m.put(c.offset(0, 3, 0), LIGHT);
		for (int x = -2; x <= 2; x++)
			for (int z = -2; z <= 2; z++) {
				boolean rim = Math.abs(x) == 2 || Math.abs(z) == 2;
				m.put(c.offset(x, -1, z), rim ? edge : mid);
				m.put(c.offset(x, -2, z), OBSIDIAN);
				if (Math.abs(x) <= 1 && Math.abs(z) <= 1) m.put(c.offset(x, -3, z), OBSIDIAN);
			}
		m.put(c.offset(0, -4, 0), CRYING);
	}

	/**
	 * A fixed parkour run (same seed every time): jumps along a heading (north, then east or west, then north...),
	 * gap 1-3 blocks between platform edges (at most 2 going up a block, 2-3 going down), lateral shifts of a block on
	 * single-wide platforms (so the edge-to-edge gap stays the same).
	 */
	private static void leap() {
		RandomSource r = RandomSource.create(0x5EEDL * 31 + 1);
		BlockState lb = Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState();
		pad(LEAP, BlockPos.ZERO, lb, PURPUR);
		// the cursor: the far edge of the last platform along the heading, its lateral middle, its standing height
		Direction dir = Direction.NORTH;
		int y = 0, sinceTurn = 0;
		Direction lastSide = Direction.EAST;
		int px = 0, pz = -2; // the cursor: the last platform's far cell along the heading
		for (int i = 0; i < JUMPS; i++) {
			if (sinceTurn >= 6 + r.nextInt(3) && i < JUMPS - 2) {
				// turn: north -> east/west (alternating), east/west -> north
				Direction nd = dir == Direction.NORTH ? (lastSide == Direction.EAST ? Direction.WEST : Direction.EAST) : Direction.NORTH;
				if (dir == Direction.NORTH) lastSide = nd;
				dir = nd;
				sinceTurn = 0;
			}
			int roll = r.nextInt(100);
			int dy = roll < 25 ? -1 : roll < 70 ? 0 : 1;
			if (y <= -6) dy = Math.max(dy, 0);
			if (y >= 9) dy = Math.min(dy, 0);
			int g;
			int gr = r.nextInt(100);
			if (dy > 0) g = gr < 30 ? 1 : 2;
			else if (dy == 0) g = gr < 15 ? 1 : gr < 60 ? 2 : 3;
			else g = gr < 40 ? 2 : 3;
			int tr = r.nextInt(100);
			int len = tr < 45 ? 1 : tr < 80 ? 2 : 3; // along the heading
			int wid = len == 2 ? 2 : 1; // across it
			int shift = wid == 1 && g < 3 ? r.nextInt(3) - 1 : 0; // no sideways step on the longest gaps
			y += dy;
			// the near edge of the new platform is g blocks past the cursor
			int sx = dir.getStepX(), sz = dir.getStepZ();
			int lx = -sz, lz = sx; // lateral axis
			int nearX = px + sx * (g + 1) + lx * shift, nearZ = pz + sz * (g + 1) + lz * shift;
			BlockState b = i % 3 == 0 ? BRICKS : i % 3 == 1 ? PURPUR : OBSIDIAN;
			for (int a = 0; a < len; a++)
				for (int w = 0; w < wid; w++) {
					int x = nearX + sx * a + lx * w, z = nearZ + sz * a + lz * w;
					LEAP.put(new BlockPos(x, y - 1, z), b);
					if (a == 0 && w == 0) LEAP.putIfAbsent(new BlockPos(x, y + 3, z), LIGHT); // the arena has no daylight
					// a tail hanging into the void under it
					int tail = 1 + (int) (r.nextFloat() * 3);
					for (int t = 2; t <= tail + 1; t++) LEAP.put(new BlockPos(x, y - t, z), PILLAR);
				}
			px = nearX + sx * (len - 1);
			pz = nearZ + sz * (len - 1);
			sinceTurn++;
		}
		// the finish pad, two blocks past the last jump, level with it
		int sx = dir.getStepX(), sz = dir.getStepZ();
		BlockPos fin = new BlockPos(px + sx * 5, y, pz + sz * 5);
		pad(LEAP, fin, lb, CRYING);
		for (int[] c : new int[][] { { -2, -2 }, { 2, -2 }, { -2, 2 }, { 2, 2 } }) LEAP.put(fin.offset(c[0], 0, c[1]), ROD);
		leapFinish = fin;
	}

	// --- the Archer ---------------------------------------------------------------------------------------------

	/** A deck 9 wide and 5 deep with a low wall on three sides, facing north; target posts spread out in front of it. */
	private static void archer() {
		BlockState mg = Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.MAGENTA).defaultBlockState();
		for (int x = -4; x <= 4; x++)
			for (int z = -2; z <= 2; z++) {
				boolean rim = Math.abs(x) == 4 || Math.abs(z) == 2;
				ARCHER.put(new BlockPos(x, -1, z), rim ? mg : PURPUR);
				ARCHER.put(new BlockPos(x, -2, z), OBSIDIAN);
				// a low wall on the sides and back; the front is open (low shots would hit a wall there)
				if (rim && z != -2) ARCHER.put(new BlockPos(x, 0, z), Math.abs(x) == 4 && z == 2 ? PILLAR : BRICKS);
			}
		ARCHER.put(new BlockPos(0, 3, 0), LIGHT);
		ARCHER.put(new BlockPos(-4, 1, -2), ROD);
		ARCHER.put(new BlockPos(4, 1, -2), ROD);
		RandomSource r = RandomSource.create(0xA4C4E2L);
		int tries = 0;
		while (SPOT_LIST.size() < SPOTS && tries++ < 4000) {
			double a = (r.nextDouble() - 0.5) * Math.toRadians(110); // within 55 degrees of straight ahead (north)
			double d = 12 + r.nextDouble() * 30;
			int x = (int) Math.round(Math.sin(a) * d), z = (int) Math.round(-Math.cos(a) * d);
			int y = -6 + r.nextInt(19);
			BlockPos s = new BlockPos(x, y, z);
			boolean clear = true;
			for (BlockPos o : SPOT_LIST) if (o.distSqr(s) < 16) clear = false;
			if (!clear) continue;
			SPOT_LIST.add(s);
			ARCHER.put(s, DARK);
			ARCHER.put(s.below(), BRICKS);
			ARCHER.put(s.above(2), LIGHT);
			int tail = 1 + r.nextInt(3);
			for (int t = 2; t <= tail + 1; t++) ARCHER.put(s.below(t), PILLAR);
		}
	}
}
