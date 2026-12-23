package net.season6.dragons.arena;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;
import net.season6.dragons.boss.DragonBoss;

/**
 * The Ascendant arena's two isolated trial courses (1.19.0), floating in the void {@link #NORTH} blocks north of the
 * island and {@link #UP} above its floor (the dragon puts on a show round them while they run, 1.22.0):
 * <ul>
 * <li>The Leap ({@link Trial#LEAP}, rebuilt in 1.22.0): a parkour run from a start pad to a finish pad, heading north
 * with turns east or west: plain jumps (gaps of 1-3 blocks, steps up and down of one block, single blocks, 2x2
 * platforms and three-block lines, each hanging a tail of purpur into the void), three runs of blinking platforms
 * ({@link Blink}: solid light blue, then glass for 0.6 s with a chime, then gone for 0.6 s; outlined in light while
 * gone), two gauntlets of void gusts ({@link Gust}: a vent of crying obsidian beside the platform glows, hums and marks
 * the platform for 1 s, then blasts anyone on it off sideways) and three checkpoint pads (fall and you are back on your
 * last one). Arches of crying obsidian and amethyst over the way, shards of amethyst and obsidian drifting round it.</li>
 * <li>The Archer ({@link Trial#ARCHER}): a walled deck facing north over {@link #SPOTS} target posts 12-42 blocks out
 * at different heights. Each attempt lights some of them as target blocks; the rest stay dark (obsidian).</li>
 * </ul>
 * Built with the arena (a fixed layout: the same course every fight). Positions here are world positions for the
 * arena at origin {@code o}.
 */
public final class TrialCourses {
	public static final int UP = 36, NORTH = 205, SIDE = 44, SPOTS = 26;
	/** Blinking platforms: a cycle, solid for the first {@link #BLINK_ON} ticks, glass for {@link #BLINK_WARN}, then gone. */
	public static final int BLINK_CYCLE = 60, BLINK_ON = 36, BLINK_WARN = 12;
	/** Void gusts: a cycle, warned for the first {@link #GUST_WARN} ticks, then blowing for {@link #GUST_BLOW}. */
	public static final int GUST_CYCLE = 50, GUST_WARN = 20, GUST_BLOW = 4;
	public static final double GUST_PUSH = 1.15, GUST_LIFT = 0.35;
	/** The Leap's clock: its par (seconds a steady run takes, by kind of jump) times this, rounded up to 5 s. */
	public static final double PAR_SLACK = 1.3;

	private static final BlockState PURPUR = Blocks.PURPUR_BLOCK.defaultBlockState(), PILLAR = Blocks.PURPUR_PILLAR.defaultBlockState(),
			BRICKS = Blocks.END_STONE_BRICKS.defaultBlockState(), OBSIDIAN = Blocks.OBSIDIAN.defaultBlockState(), CRYING = Blocks.CRYING_OBSIDIAN.defaultBlockState(),
			AMETHYST = Blocks.AMETHYST_BLOCK.defaultBlockState(), CLUSTER = Blocks.AMETHYST_CLUSTER.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState ROD = Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP);
	private static final BlockState LIGHT_BLUE = Blocks.CONCRETE.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
	/** A blinking platform: solid, about to go (glass), gone. */
	public static final BlockState BLINK_SOLID = LIGHT_BLUE, BLINK_GLASS = Blocks.STAINED_GLASS.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
	public static final BlockState TARGET = Blocks.TARGET.defaultBlockState(), DARK = OBSIDIAN;
	/** Hidden light (the arena has no daylight): over every platform, the pads, the deck and each target. */
	private static final BlockState LIGHT = Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 15);
	/** Softer hidden light, so the arches and the drifting shards read out in the dark. */
	private static final BlockState GLOW = LIGHT.setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 11);
	private static final int LEAP_RGB = 0x4FC8FF;

	/** A run of platforms that blink out in turn: their blocks (relative to the start) and where each is in the cycle. */
	public record Blink(List<BlockPos> cells, int offset) {}
	/** A void gust: the platform it sweeps, its vent, the way it blows (x, z), where it is in the cycle. */
	public record Gust(List<BlockPos> cells, BlockPos vent, int pushX, int pushZ, int offset) {}
	/** A checkpoint pad: its middle (standing height, relative to the start) and the way the course goes on (yaw). */
	public record Checkpoint(BlockPos centre, float yaw) {}

	/** The Leap, relative to its start (the start pad's middle, at the height players stand). */
	private static final Map<BlockPos, BlockState> LEAP = new LinkedHashMap<>();
	/** Blocks of the Leap as it was up to 1.21.0 (cleared from slots built then). */
	private static final Set<BlockPos> LEGACY = new HashSet<>();
	private static final List<Blink> BLINKS = new ArrayList<>();
	private static final List<Gust> GUSTS = new ArrayList<>();
	private static final List<Checkpoint> CHECKPOINTS = new ArrayList<>();
	/** The lowest standing height of each stretch: from the start (0), then after each checkpoint. */
	private static final List<Integer> FLOORS = new ArrayList<>();
	/** The finish pad's middle (where players stand), relative to the start. */
	private static BlockPos leapFinish = BlockPos.ZERO;
	private static BlockPos leapMin = BlockPos.ZERO, leapMax = BlockPos.ZERO;
	private static int leapJumps, leapSeconds;
	private static double leapPar;
	/** The Archer's deck and posts, relative to the deck's middle (standing height); and the target spots. */
	private static final Map<BlockPos, BlockState> ARCHER = new LinkedHashMap<>();
	private static final List<BlockPos> SPOT_LIST = new ArrayList<>();
	/** The last tick each runner was blown off by a gust (one blast, not four). */
	private static final Map<UUID, Long> GUSTED = new HashMap<>();

	static {
		leap();
		legacyLeap();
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

	/** Fallen off the Archer's deck: this far below it. */
	public static boolean fallen(BlockPos start, Vec3 p) {
		return p.y < start.getY() - 14;
	}

	/** Fallen off the Leap: well below the lowest platform of the stretch after checkpoint {@code checkpoint} (-1: the start). */
	public static boolean fallenLeap(BlockPos o, int checkpoint, Vec3 p) {
		int i = Mth.clamp(checkpoint + 1, 0, FLOORS.size() - 1);
		return p.y < leapStart(o).getY() + FLOORS.get(i) - 6;
	}

	/** The checkpoint pad {@code p} stands on, or -1. */
	public static int checkpointAt(BlockPos o, Vec3 p) {
		BlockPos s = leapStart(o);
		for (int i = 0; i < CHECKPOINTS.size(); i++) {
			BlockPos c = s.offset(CHECKPOINTS.get(i).centre());
			if (Math.abs(p.x - (c.getX() + 0.5)) <= 1.6 && Math.abs(p.z - (c.getZ() + 0.5)) <= 1.6 && p.y >= c.getY() - 0.2 && p.y <= c.getY() + 2.5) return i;
		}
		return -1;
	}

	public static int checkpoints() {
		return CHECKPOINTS.size();
	}

	/** Where the i-th runner is put back on checkpoint {@code k}, and which way they face (yaw). */
	public static Vec3 checkpointSpot(BlockPos o, int k, int i) {
		BlockPos c = leapStart(o).offset(CHECKPOINTS.get(k).centre());
		int[][] offs = { { 0, 0 }, { -1, 0 }, { 1, 0 }, { 0, -1 }, { 0, 1 } };
		int[] d = offs[Math.floorMod(i, offs.length)];
		return new Vec3(c.getX() + 0.5 + d[0], c.getY(), c.getZ() + 0.5 + d[1]);
	}

	public static float checkpointYaw(int k) {
		return CHECKPOINTS.get(k).yaw();
	}

	/** The Leap's clock in seconds, worked out from its jumps ({@link #PAR_SLACK} over par). */
	public static int leapSeconds() {
		return leapSeconds;
	}

	public static int leapJumps() {
		return leapJumps;
	}

	public static double leapPar() {
		return leapPar;
	}

	/** Round the Leap (its platforms), world positions. */
	public static AABB leapBounds(BlockPos o) {
		BlockPos s = leapStart(o);
		return new AABB(s.getX() + leapMin.getX(), s.getY() + leapMin.getY(), s.getZ() + leapMin.getZ(), s.getX() + leapMax.getX() + 1, s.getY() + leapMax.getY() + 1,
				s.getZ() + leapMax.getZ() + 1);
	}

	/** Round the Archer's deck and its target posts, world positions. */
	public static AABB archerBounds(BlockPos o) {
		BlockPos d = archerDeck(o);
		int minX = -4, maxX = 4, minY = -2, maxY = 1, minZ = -2, maxZ = 2;
		for (BlockPos p : SPOT_LIST) {
			minX = Math.min(minX, p.getX());
			maxX = Math.max(maxX, p.getX());
			minY = Math.min(minY, p.getY());
			maxY = Math.max(maxY, p.getY());
			minZ = Math.min(minZ, p.getZ());
		}
		return new AABB(d.getX() + minX, d.getY() + minY, d.getZ() + minZ, d.getX() + maxX + 1, d.getY() + maxY + 1, d.getZ() + maxZ + 1);
	}

	/** How far north of the arena's origin the courses (and what they need round them) reach. */
	public static int reachNorth() {
		return NORTH - leapMin.getZ() + 60;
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
		return new AABB(a.getX() + Math.min(-50, leapMin.getX() - 30), a.getY() - 34, a.getZ() + Math.min(-110, leapMin.getZ() - 30), b.getX() + 50, b.getY() + 44,
				a.getZ() + 30);
	}

	/** Builds both courses (every target spot dark, every blinking platform solid), clearing the old Leap's blocks. */
	public static void build(ServerLevel level, BlockPos o) {
		AABB box = area(o);
		for (int cx = ((int) box.minX) >> 4; cx <= ((int) box.maxX) >> 4; cx++)
			for (int cz = ((int) box.minZ) >> 4; cz <= ((int) box.maxZ) >> 4; cz++)
				level.getChunk(cx, cz);
		BlockPos s = leapStart(o);
		for (BlockPos p : LEGACY) if (!LEAP.containsKey(p)) set(level, s.offset(p), AIR);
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

	// --- the Leap while it runs ----------------------------------------------------------------------------------

	/**
	 * Every tick of a Leap run ({@code t}: ticks since the runners arrived): the platforms blink, the gusts gather and
	 * blow (anyone on the platform is thrown off sideways), stars drift round the runners.
	 */
	public static void tickLeap(ServerLevel level, BlockPos o, long t, List<ServerPlayer> runners) {
		BlockPos s = leapStart(o);
		DustParticleOptions outline = new DustParticleOptions(LEAP_RGB, 1.1F);
		for (Blink b : BLINKS) {
			int ph = (int) Math.floorMod(t + b.offset(), (long) BLINK_CYCLE);
			BlockState want = ph < BLINK_ON ? BLINK_SOLID : ph < BLINK_ON + BLINK_WARN ? BLINK_GLASS : AIR;
			BlockPos first = s.offset(b.cells().get(0));
			Vec3 mid = Vec3.atCenterOf(first).add(0.5, 0.6, 0.5);
			if (level.getBlockState(first) != want) {
				for (BlockPos c : b.cells()) set(level, s.offset(c), want);
				if (want == BLINK_GLASS) level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2.0F, 1.6F);
				else if (want == AIR) level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 1.6F, 0.8F);
				else level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1.2F, 1.2F);
			}
			if (want == AIR && ph % 3 == 0) {
				// outlined where it will come back; rising light just before it does
				boolean soon = ph >= BLINK_CYCLE - 6;
				for (BlockPos c : b.cells()) {
					BlockPos w = s.offset(c);
					level.sendParticles(soon ? ParticleTypes.END_ROD : outline, true, true, w.getX() + 0.5, w.getY() + 0.9, w.getZ() + 0.5, 2, 0.3, 0.05, 0.3, 0.0);
				}
			}
			if (want == BLINK_GLASS && ph % 3 == 0)
				for (BlockPos c : b.cells()) {
					BlockPos w = s.offset(c);
					level.sendParticles(Dragons.VOID_MARK, true, true, w.getX() + 0.5, w.getY() + 1.05, w.getZ() + 0.5, 1, 0.25, 0.0, 0.25, 0.0);
				}
		}
		long now = level.getGameTime();
		for (Gust g : GUSTS) {
			int ph = (int) Math.floorMod(t + g.offset(), (long) GUST_CYCLE);
			Vec3 vent = Vec3.atCenterOf(s.offset(g.vent())).add(0, 1.0, 0);
			Vec3 push = new Vec3(g.pushX(), 0, g.pushZ());
			if (ph == 0) level.playSound(null, vent.x, vent.y, vent.z, Dragons.ENDER_GUST_WARN, SoundSource.HOSTILE, 2.5F, 1.0F);
			if (ph < GUST_WARN) {
				if (ph % 2 == 0) for (BlockPos c : g.cells()) {
					BlockPos w = s.offset(c);
					level.sendParticles(ph >= GUST_WARN - 6 ? Dragons.VOID_MARK_LOCKED : Dragons.VOID_MARK, true, true, w.getX() + 0.5, w.getY() + 1.05, w.getZ() + 0.5, 1, 0.3, 0.0, 0.3, 0.0);
				}
				// the void drawn into the vent
				for (int i = 0; i < 2; i++) {
					Vec3 from = vent.add(level.getRandom().nextGaussian() * 1.6, level.getRandom().nextGaussian() * 1.2, level.getRandom().nextGaussian() * 1.6);
					Vec3 v = vent.subtract(from).scale(0.12);
					level.sendParticles(Dragons.VOID_MOTE, true, true, from.x, from.y, from.z, 0, v.x, v.y, v.z, 1.0);
				}
				continue;
			}
			if (ph == GUST_WARN) {
				level.playSound(null, vent.x, vent.y, vent.z, Dragons.ENDER_GUST, SoundSource.HOSTILE, 3.0F, 0.9F + level.getRandom().nextFloat() * 0.2F);
				for (int i = 0; i < 14; i++) {
					Vec3 from = vent.add(0, level.getRandom().nextDouble() * 2.0 - 0.5, 0).add(new Vec3(-g.pushZ(), 0, g.pushX()).scale(level.getRandom().nextGaussian() * 0.8));
					Vec3 v = push.scale(0.6 + level.getRandom().nextDouble() * 0.5);
					level.sendParticles(Dragons.VOID_PUFF, true, true, from.x, from.y, from.z, 0, v.x, v.y, v.z, 1.0);
				}
			}
			if (ph < GUST_WARN + GUST_BLOW) {
				for (ServerPlayer p : runners) {
					if (now - GUSTED.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) < 8) continue;
					if (!onCells(s, g.cells(), p.position())) continue;
					GUSTED.put(p.getUUID(), now);
					DragonBoss.fling(p, push.x * GUST_PUSH, GUST_LIFT, push.z * GUST_PUSH);
					DragonBoss.throwNow(p);
				}
			}
		}
		if (t % 5 == 0)
			for (ServerPlayer p : runners) {
				RandomSource r = level.getRandom();
				double a = r.nextDouble() * Mth.TWO_PI, d = 8 + r.nextDouble() * 10;
				level.sendParticles(Dragons.VOID_STAR, true, true, p.getX() + Math.cos(a) * d, p.getY() + r.nextGaussian() * 5, p.getZ() + Math.sin(a) * d, 1, 0, 0, 0, 0);
			}
	}

	private static boolean onCells(BlockPos s, List<BlockPos> cells, Vec3 p) {
		for (BlockPos c : cells) {
			BlockPos w = s.offset(c);
			if (p.x >= w.getX() - 0.35 && p.x <= w.getX() + 1.35 && p.z >= w.getZ() - 0.35 && p.z <= w.getZ() + 1.35 && p.y >= w.getY() + 0.5 && p.y <= w.getY() + 4.0) return true;
		}
		return false;
	}

	/** After a Leap run: every blinking platform solid again. */
	public static void resetLeap(ServerLevel level, BlockPos o) {
		BlockPos s = leapStart(o);
		for (Blink b : BLINKS) for (BlockPos c : b.cells()) set(level, s.offset(c), BLINK_SOLID);
		GUSTED.clear();
	}

	// --- building the Leap -------------------------------------------------------------------------------------------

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

	/** The course as it is laid: a cursor (the last platform's far cell along the heading, its standing height). */
	private static final class Gen {
		final RandomSource r = RandomSource.create(0x5EEDL * 31 + 22);
		Direction dir = Direction.NORTH, lastSide = Direction.EAST;
		int y, sinceTurn, px, pz = -2, noTurn, floor, jumps;
		double par = 2.0; // the start pad
		final List<BlockPos[]> arches = new ArrayList<>();

		/** Turns now and then on plain stretches: north, then east or west (whichever keeps it near the middle), then north. */
		void maybeTurn() {
			if (noTurn > 0) {
				noTurn--;
				return;
			}
			if (sinceTurn < 5 + r.nextInt(3)) return;
			if (dir == Direction.NORTH) {
				Direction nd = px > 16 ? Direction.WEST : px < -26 ? Direction.EAST : lastSide == Direction.EAST ? Direction.WEST : Direction.EAST;
				lastSide = nd;
				dir = nd;
			} else dir = Direction.NORTH;
			sinceTurn = 0;
		}

		/** Heads north before a section that has to run straight. */
		void faceNorth() {
			if (dir != Direction.NORTH) {
				dir = Direction.NORTH;
				sinceTurn = 0;
			}
		}

		/** Lays a platform {@code g} blocks past the cursor, {@code dy} up; returns its blocks. */
		List<BlockPos> place(int g, int dy, int len, int wid, int shift, BlockState b, boolean tail) {
			y += dy;
			floor = Math.min(floor, y);
			int sx = dir.getStepX(), sz = dir.getStepZ(), lx = -sz, lz = sx;
			int nearX = px + sx * (g + 1) + lx * shift, nearZ = pz + sz * (g + 1) + lz * shift;
			List<BlockPos> cells = new ArrayList<>();
			for (int a = 0; a < len; a++)
				for (int w = 0; w < wid; w++) {
					int x = nearX + sx * a + lx * w, z = nearZ + sz * a + lz * w;
					BlockPos c = new BlockPos(x, y - 1, z);
					LEAP.put(c, b);
					cells.add(c);
					if (a == 0 && w == 0) LEAP.putIfAbsent(new BlockPos(x, y + 3, z), LIGHT); // the arena has no daylight
					if (tail) {
						int t = 1 + (int) (r.nextFloat() * 3);
						for (int k = 2; k <= t + 1; k++) LEAP.put(new BlockPos(x, y - k, z), PILLAR);
					}
				}
			px = nearX + sx * (len - 1);
			pz = nearZ + sz * (len - 1);
			sinceTurn++;
			jumps++;
			return cells;
		}

		/** A plain jump: gaps of 1-3 blocks (at most 2 going up a block, 2-3 going down), single blocks, 2x2s and lines of three. */
		void plain() {
			maybeTurn();
			int roll = r.nextInt(100);
			int dy = roll < 25 ? -1 : roll < 70 ? 0 : 1;
			if (y <= -6) dy = Math.max(dy, 0);
			if (y >= 9) dy = Math.min(dy, 0);
			int gr = r.nextInt(100), g;
			if (dy > 0) g = gr < 30 ? 1 : 2;
			else if (dy == 0) g = gr < 15 ? 1 : gr < 60 ? 2 : 3;
			else g = gr < 40 ? 2 : 3;
			int tr = r.nextInt(100);
			int len = tr < 45 ? 1 : tr < 80 ? 2 : 3, wid = len == 2 ? 2 : 1;
			int shift = wid == 1 && g < 3 ? r.nextInt(3) - 1 : 0; // no sideways step on the longest gaps
			BlockState b = jumps % 3 == 0 ? BRICKS : jumps % 3 == 1 ? PURPUR : OBSIDIAN;
			place(g, dy, len, wid, shift, b, true);
			par += 1.3 + (g == 3 ? 0.2 : 0.0) + (wid == 1 && len == 1 ? 0.2 : 0.0);
		}

		/** Four platforms (2x2) that blink out in turn, the order set by {@code offsets}. */
		void blinks(int[] offsets) {
			faceNorth();
			for (int off : offsets) {
				List<BlockPos> cells = place(2, 0, 2, 2, 0, BLINK_SOLID, false);
				BLINKS.add(new Blink(cells, off));
				par += 1.9;
			}
			noTurn = 1;
		}

		/** Three platforms (2x2), each swept by a void gust from a vent beside it. */
		void gusts(int first) {
			faceNorth();
			for (int i = 0; i < 3; i++) {
				List<BlockPos> cells = place(2, i == 1 ? 1 : 0, 2, 2, 0, i % 2 == 0 ? OBSIDIAN : PURPUR, true);
				int sx = dir.getStepX(), sz = dir.getStepZ(), lx = -sz, lz = sx;
				boolean right = r.nextBoolean();
				// the vent: two blocks of crying obsidian two blocks out to the side, blowing across the platform
				BlockPos base = cells.get(0);
				int out = right ? 4 : -3;
				BlockPos vent = base.offset(lx * out + sx * (r.nextBoolean() ? 1 : 0), 0, lz * out + sz * (r.nextBoolean() ? 1 : 0));
				LEAP.put(vent, CRYING);
				LEAP.put(vent.above(), CRYING);
				LEAP.put(vent.below(), PILLAR);
				LEAP.put(vent.below(2), PILLAR);
				LEAP.put(vent.above(2), Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP));
				GUSTS.add(new Gust(cells, vent, right ? -lx : lx, right ? -lz : lz, first + i * 17));
				par += 2.6;
			}
			noTurn = 1;
		}

		/** A 3x3 checkpoint pad (crying obsidian heart, light blue rim, end rods at its back corners). */
		void checkpoint() {
			FLOORS.add(floor);
			floor = y;
			place(2, 0, 3, 3, -1, PURPUR, false);
			int sx = dir.getStepX(), sz = dir.getStepZ(), lx = -sz, lz = sx;
			// the cursor back on the pad's middle column (place() leaves it on its first, one to the side)
			px += lx;
			pz += lz;
			// the middle: one back from the cursor along the heading, lateral 0
			BlockPos mid = new BlockPos(px - sx, y, pz - sz);
			for (int a = -1; a <= 1; a++)
				for (int w = -1; w <= 1; w++) {
					BlockPos c = new BlockPos(mid.getX() + sx * a + lx * w, y - 1, mid.getZ() + sz * a + lz * w);
					LEAP.put(c, a == 0 && w == 0 ? CRYING : LIGHT_BLUE);
					LEAP.put(c.below(), OBSIDIAN);
				}
			LEAP.put(new BlockPos(mid.getX(), y - 3, mid.getZ()), CRYING);
			LEAP.put(mid.above(3), LIGHT);
			float yaw = dir == Direction.NORTH ? 180.0F : dir == Direction.EAST ? -90.0F : 90.0F;
			CHECKPOINTS.add(new Checkpoint(mid, yaw));
			par += 2.0;
			noTurn = 0;
			sinceTurn = 0;
		}

		/** An arch over the way here (crying obsidian, obsidian, amethyst), open underneath so it never catches a fall. */
		void arch() {
			int sx = dir.getStepX(), sz = dir.getStepZ(), lx = -sz, lz = sx;
			BlockPos c = new BlockPos(px, y + 1, pz);
			List<BlockPos> ring = new ArrayList<>();
			for (int k = 0; k < 48; k++) {
				double a = k * Mth.TWO_PI / 48; // 0: straight up
				double down = Math.cos(a);
				if (down < -0.62) continue; // the bottom left open
				int w = (int) Math.round(Math.sin(a) * 7.0), h = (int) Math.round(Math.cos(a) * 7.0);
				ring.add(c.offset(lx * w, h, lz * w));
			}
			arches.add(ring.toArray(new BlockPos[0]));
			noTurn = Math.max(noTurn, 3);
		}
	}

	/**
	 * The Leap (1.22.0): a fixed run (same seed every time), its sections in order: plain jumps, a checkpoint, blinking
	 * platforms, plain, gusts, a checkpoint, plain, blinking, plain, a checkpoint, gusts, blinking, plain, the finish. Its
	 * par is the sum of each jump's steady time; the clock is that times {@link #PAR_SLACK}, rounded up to 5 s.
	 */
	private static void leap() {
		pad(LEAP, BlockPos.ZERO, LIGHT_BLUE, PURPUR);
		Gen g = new Gen();
		for (int i = 0; i < 8; i++) {
			g.plain();
			if (i == 4) g.arch();
		}
		g.checkpoint();
		g.blinks(new int[] { 0, 12, 24, 36 });
		for (int i = 0; i < 6; i++) {
			g.plain();
			if (i == 2) g.arch();
		}
		g.gusts(0);
		g.checkpoint();
		for (int i = 0; i < 8; i++) {
			g.plain();
			if (i == 3) g.arch();
		}
		g.blinks(new int[] { 36, 24, 12, 0 });
		for (int i = 0; i < 5; i++) g.plain();
		g.checkpoint();
		g.gusts(9);
		g.blinks(new int[] { 0, 30, 12, 42 });
		for (int i = 0; i < 4; i++) {
			g.plain();
			if (i == 1) g.arch();
		}
		FLOORS.add(g.floor);
		// the finish pad, two blocks past the last jump, level with it
		int sx = g.dir.getStepX(), sz = g.dir.getStepZ();
		BlockPos fin = new BlockPos(g.px + sx * 5, g.y, g.pz + sz * 5);
		pad(LEAP, fin, LIGHT_BLUE, CRYING);
		for (int[] c : new int[][] { { -2, -2 }, { 2, -2 }, { -2, 2 }, { 2, 2 } }) LEAP.put(fin.offset(c[0], 0, c[1]), ROD);
		leapFinish = fin;
		g.par += 1.5;
		leapJumps = g.jumps;
		leapPar = g.par;
		leapSeconds = (int) Math.ceil(g.par * PAR_SLACK / 5.0) * 5;

		// the bounds of the way itself (before the scenery)
		int minX = 0, minY = 0, minZ = 0, maxX = 0, maxY = 0, maxZ = 0;
		List<BlockPos> path = new ArrayList<>(LEAP.keySet());
		for (BlockPos p : path) {
			minX = Math.min(minX, p.getX());
			minY = Math.min(minY, p.getY());
			minZ = Math.min(minZ, p.getZ());
			maxX = Math.max(maxX, p.getX());
			maxY = Math.max(maxY, p.getY());
			maxZ = Math.max(maxZ, p.getZ());
		}
		leapMin = new BlockPos(minX, minY, minZ);
		leapMax = new BlockPos(maxX, maxY, maxZ);

		// arches: every block of them well clear of the way
		for (BlockPos[] ring : g.arches) {
			for (int i = 0; i < ring.length; i++) {
				BlockPos b = ring[i];
				if (near(path, b, 0.0, 3.0)) continue;
				LEAP.put(b, i % 4 == 0 ? AMETHYST : i % 2 == 0 ? CRYING : OBSIDIAN);
			}
			// lit from inside, under its crown (ring[0] is the top)
			LEAP.putIfAbsent(ring[0].below(2), GLOW);
		}
		// shards of amethyst and obsidian drifting round the course, never under or beside the way (nothing to land on)
		RandomSource r = RandomSource.create(0xA3E7157L);
		int placed = 0;
		for (int tries = 0; tries < 600 && placed < 34; tries++) {
			int x = minX - 22 + r.nextInt(maxX - minX + 45), z = minZ - 22 + r.nextInt(maxZ - minZ + 45), y = minY - 12 + r.nextInt(maxY - minY + 30);
			BlockPos c = new BlockPos(x, y, z);
			if (near(path, c, 9.0, 10.0)) continue;
			shard(r, c);
			placed++;
		}
	}

	/** Within {@code flat} blocks (horizontally) or {@code full} blocks of any of {@code path}. */
	private static boolean near(List<BlockPos> path, BlockPos b, double flat, double full) {
		for (BlockPos p : path) {
			double dx = p.getX() - b.getX(), dz = p.getZ() - b.getZ(), dy = p.getY() - b.getY();
			if (dx * dx + dz * dz < flat * flat || dx * dx + dy * dy + dz * dz < full * full) return true;
		}
		return false;
	}

	/** A drifting shard: a lump of amethyst or obsidian, crystals on top, a tail of crying obsidian, now and then an end rod. */
	private static void shard(RandomSource r, BlockPos c) {
		boolean amethyst = r.nextInt(3) != 0;
		BlockState core = amethyst ? AMETHYST : OBSIDIAN, skin = amethyst ? Blocks.BUDDING_AMETHYST.defaultBlockState() : CRYING;
		int rad = 1 + r.nextInt(2);
		for (int dx = -rad; dx <= rad; dx++)
			for (int dy = -rad; dy <= rad; dy++)
				for (int dz = -rad; dz <= rad; dz++) {
					if (dx * dx + dy * dy * 1.6 + dz * dz > rad * rad + 0.6 + r.nextFloat()) continue;
					LEAP.putIfAbsent(c.offset(dx, dy, dz), r.nextInt(4) == 0 ? skin : core);
				}
		int tail = 2 + r.nextInt(4);
		for (int k = 1; k <= tail; k++) LEAP.putIfAbsent(c.offset(0, -rad - k, 0), k % 2 == 0 ? CRYING : OBSIDIAN);
		LEAP.putIfAbsent(c.offset(rad + 1, 0, 0), GLOW);
		LEAP.putIfAbsent(c.offset(-rad - 1, 0, 0), GLOW);
		BlockPos top = c.offset(0, rad + 1, 0);
		if (amethyst) {
			LEAP.putIfAbsent(top, CLUSTER);
			if (r.nextBoolean()) LEAP.putIfAbsent(c.offset(1, rad, 0), CLUSTER);
		} else if (r.nextBoolean()) LEAP.putIfAbsent(top, ROD);
	}

	/**
	 * The Leap as it was from 1.19.0 to 1.21.0 (24 jumps; the same seed and rules as then), only to know which blocks to
	 * clear from arena slots built with it.
	 */
	private static void legacyLeap() {
		Map<BlockPos, BlockState> m = new LinkedHashMap<>();
		RandomSource r = RandomSource.create(0x5EEDL * 31 + 1);
		pad(m, BlockPos.ZERO, LIGHT_BLUE, PURPUR);
		Direction dir = Direction.NORTH;
		int y = 0, sinceTurn = 0;
		Direction lastSide = Direction.EAST;
		int px = 0, pz = -2;
		for (int i = 0; i < 24; i++) {
			if (sinceTurn >= 6 + r.nextInt(3) && i < 22) {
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
			int len = tr < 45 ? 1 : tr < 80 ? 2 : 3;
			int wid = len == 2 ? 2 : 1;
			int shift = wid == 1 && g < 3 ? r.nextInt(3) - 1 : 0;
			y += dy;
			int sx = dir.getStepX(), sz = dir.getStepZ();
			int lx = -sz, lz = sx;
			int nearX = px + sx * (g + 1) + lx * shift, nearZ = pz + sz * (g + 1) + lz * shift;
			for (int a = 0; a < len; a++)
				for (int w = 0; w < wid; w++) {
					int x = nearX + sx * a + lx * w, z = nearZ + sz * a + lz * w;
					m.put(new BlockPos(x, y - 1, z), BRICKS);
					if (a == 0 && w == 0) m.putIfAbsent(new BlockPos(x, y + 3, z), LIGHT);
					int tail = 1 + (int) (r.nextFloat() * 3);
					for (int t = 2; t <= tail + 1; t++) m.put(new BlockPos(x, y - t, z), PILLAR);
				}
			px = nearX + sx * (len - 1);
			pz = nearZ + sz * (len - 1);
			sinceTurn++;
		}
		int sx = dir.getStepX(), sz = dir.getStepZ();
		BlockPos fin = new BlockPos(px + sx * 5, y, pz + sz * 5);
		pad(m, fin, LIGHT_BLUE, CRYING);
		for (int[] c : new int[][] { { -2, -2 }, { 2, -2 }, { -2, 2 }, { 2, 2 } }) m.put(fin.offset(c[0], 0, c[1]), ROD);
		LEGACY.addAll(m.keySet());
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
