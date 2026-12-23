package net.season6.dragons.arena;

import java.util.ArrayList;
import java.util.Arrays;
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
 * Mythrax's arena: a storm-swept sea rock at night. A round plateau (radius {@link #R}) of dark deepslate tiles with
 * verdigris copper rings and the fused scars of old strikes, ringed by a low brick rim with an invisible wall above it;
 * past the rim the cliffs fall away to a dark sea {@link #SEA_DROP} blocks down, out to {@link #SEA_R}, with sea stacks
 * standing in it (some carry lightning rods the storm keeps hitting). Eight tuff spires on the plateau are cover; each
 * is crowned with a lightning rod that catches his strikes from the sky (three, then it melts). A covered causeway runs
 * south over the sea to the golden mist. Every block is a pure function of the position, so building again resets it.
 */
public class StormArena implements ArenaLayout {
	public static final int R = 40;
	/** The sea: out to this radius, its surface this far under the floor. */
	public static final int SEA_R = 100, SEA_DROP = 25;
	private static final int Y_BELOW = 30, Y_ABOVE = 34;
	private static final int FLOOR_TOP = Y_BELOW - 1, SEA_TOP = FLOOR_TOP - SEA_DROP, SLAB = 7;
	private static final int CORRIDOR_HALF = 2, CORRIDOR_HEIGHT = 6, GATE_Z = R + 11;

	private static final BlockState AIR = Blocks.AIR.defaultBlockState(), BARRIER = Blocks.BARRIER.defaultBlockState(),
			WATER = Blocks.WATER.defaultBlockState();
	private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y),
			COBBLED = Blocks.COBBLED_DEEPSLATE.defaultBlockState(), POLISHED = Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
			TILES = Blocks.DEEPSLATE_TILES.defaultBlockState(), CRACKED_TILES = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState(),
			BRICKS = Blocks.DEEPSLATE_BRICKS.defaultBlockState(), CRACKED_BRICKS = Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(),
			CHISELED_DEEPSLATE = Blocks.CHISELED_DEEPSLATE.defaultBlockState(),
			TUFF = Blocks.TUFF.defaultBlockState(), POLISHED_TUFF = Blocks.POLISHED_TUFF.defaultBlockState(),
			TUFF_BRICKS = Blocks.TUFF_BRICKS.defaultBlockState(), CHISELED_TUFF = Blocks.CHISELED_TUFF.defaultBlockState(),
			CHISELED_TUFF_BRICKS = Blocks.CHISELED_TUFF_BRICKS.defaultBlockState(), SMOOTH_BASALT = Blocks.SMOOTH_BASALT.defaultBlockState(),
			GRAVEL = Blocks.GRAVEL.defaultBlockState(), STONE = Blocks.STONE.defaultBlockState(), TINTED = Blocks.TINTED_GLASS.defaultBlockState(),
			SEA_LANTERN = Blocks.SEA_LANTERN.defaultBlockState(), CALCITE = Blocks.CALCITE.defaultBlockState();
	private static final BlockState COPPER = Blocks.CUT_COPPER.waxed().oxidized().defaultBlockState(),
			COPPER_W = Blocks.CUT_COPPER.waxed().weathered().defaultBlockState(),
			COPPER_BAND = Blocks.CHISELED_COPPER.waxed().oxidized().defaultBlockState(),
			GRATE = Blocks.COPPER_GRATE.waxed().oxidized().defaultBlockState(),
			ROD = Blocks.LIGHTNING_ROD.waxed().oxidized().defaultBlockState();
	private static final BlockState LIGHT = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 13);

	/** A spire on the plateau (relative to the origin); its rod sits on top, {@code height} + 1 above the floor. */
	public record Spire(int x, int z, int radius, int height) {}
	/** A sea stack; {@code top} = blocks above the floor (may be negative); a rod on top when it's tall. */
	public record Stack(int x, int z, int radius, int top, boolean rod) {}

	private final List<Spire> spires = new ArrayList<>();
	private final List<Stack> stacks = new ArrayList<>();

	public StormArena() {
		for (int i = 0; i < 8; i++) {
			double ang = i * Math.PI * 2 / 8 + Math.PI / 8 + (hash(i, 5, 7) - 0.5) * 0.5;
			int dist = 14 + (i % 3) * 8;
			if (Math.abs(wrap(ang - Math.PI / 2)) < 0.45) continue; // the way in from the south gate (+z)
			spires.add(new Spire((int) Math.round(Math.cos(ang) * dist), (int) Math.round(Math.sin(ang) * dist), 2, 10 + (int) (hash(i, 13, 5) * 6)));
		}
		for (int i = 0; i < 13; i++) {
			double ang = i * Math.PI * 2 / 13 + (hash(i, 21, 3) - 0.5) * 0.35;
			if (Math.abs(wrap(ang - Math.PI / 2)) < 0.3) continue; // not across the causeway
			int dist = R + 14 + (int) (hash(i, 23, 9) * (SEA_R - R - 30));
			int top = -10 + (int) (hash(i, 27, 11) * 30);
			stacks.add(new Stack((int) Math.round(Math.cos(ang) * dist), (int) Math.round(Math.sin(ang) * dist), 3 + (int) (hash(i, 29, 2) * 3), top, top >= 6));
		}
	}

	public List<Spire> spires() {
		return spires;
	}

	public List<Stack> stacks() {
		return stacks;
	}

	/** Where the spires' lightning rods stand. */
	public List<BlockPos> rodTops(BlockPos o) {
		List<BlockPos> out = new ArrayList<>();
		for (Spire s : spires) out.add(o.offset(s.x, s.height, s.z));
		return out;
	}

	/** Tops of the sea stacks (their rods where they have one): where the storm strikes out at sea. */
	public List<BlockPos> stackTops(BlockPos o) {
		List<BlockPos> out = new ArrayList<>();
		for (Stack s : stacks) out.add(o.offset(s.x, s.top + (s.rod ? 0 : -1), s.z));
		return out;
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
		return 180.0F;
	}

	@Override
	public Vec3 bossSpawn(BlockPos o) {
		return new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 6.5);
	}

	@Override
	public AABB bounds(BlockPos o) {
		int r = SEA_R + 2;
		return new AABB(o.getX() - r, o.getY() - Y_BELOW - 24, o.getZ() - r, o.getX() + r + 1, o.getY() + Y_ABOVE + 64, o.getZ() + r + 1);
	}

	@Override
	public int chunkRadius() {
		return (SEA_R + 16) / 16 + 1;
	}

	@Override
	public void build(ServerLevel level, BlockPos o) {
		int r = SEA_R + 1;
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
		Arrays.fill(col, AIR);
		double d = Math.sqrt(dx * dx + dz * dz), ang = Math.atan2(dz, dx);
		if (d > SEA_R + 1.5) return;
		boolean corridor = Math.abs(dx) <= CORRIDOR_HALF + 1 && dz >= R - 2 && dz <= GATE_Z + 1;
		if (corridor) {
			corridorColumn(dx, dz, d, col);
			return;
		}
		if (d > SEA_R + 0.5) {
			// the sea's edge: an invisible wall holding the water in
			for (int i = 0; i <= SEA_TOP + 1; i++) col[i] = BARRIER;
			return;
		}
		if (d <= R) {
			// the plateau: a thick slab (the top 4 can be dug), hollow under it, inside the cliffs
			for (int i = FLOOR_TOP - SLAB; i < FLOOR_TOP; i++) col[i] = i < FLOOR_TOP - 4 ? DEEPSLATE : hash(dx * 3 + i, dz, 61) < 0.2 ? TUFF : DEEPSLATE;
			col[FLOOR_TOP] = floorBlock(dx, dz, d);
			if (dx % 10 == 0 && dz % 10 == 0 && d < R - 4) col[FLOOR_TOP + 6] = LIGHT;
			for (Spire s : spires) spire(s, dx, dz, col);
			if (d > R - 1) {
				col[FLOOR_TOP + 1] = hash(dx, dz, 81) < 0.2 ? CRACKED_BRICKS : BRICKS;
				for (int i = FLOOR_TOP + 2; i <= FLOOR_TOP + 7; i++) col[i] = BARRIER;
			}
			return;
		}
		// the sea bed, the water, the cliffs and the stacks
		col[0] = hash(dx, dz, 91) < 0.3 ? GRAVEL : STONE;
		col[1] = hash(dx, dz, 93) < 0.5 ? GRAVEL : DEEPSLATE;
		for (int i = 2; i <= SEA_TOP; i++) col[i] = WATER;
		for (int i = 0; i <= FLOOR_TOP; i++) {
			double cr = cliffR(ang, i);
			if (d <= cr) col[i] = cliffBlock(dx, i, dz, d > cr - 1.2);
		}
		for (Stack s : stacks) stack(s, dx, dz, col);
	}

	/** How far out the cliff reaches at index i: a ragged face, wider toward the sea, with ledges. */
	private static double cliffR(double ang, int i) {
		double c = Math.cos(ang), s = Math.sin(ang);
		double depth = FLOOR_TOP - i;
		double r = R + 0.8 + depth * 0.2 + 3.2 * noise(c * 3 + 50, s * 3 + 50 + i * 0.05, 71) + 1.2 * noise(c * 9 + i * 0.15, s * 9, 73);
		if (i <= SEA_TOP + 1) r += 1.5 + 2.0 * noise(c * 6 + 10, s * 6 + 10, 75); // a rocky foot in the surf
		return i >= FLOOR_TOP - 1 ? Math.min(r, R + 2.5) : r;
	}

	private static BlockState cliffBlock(int dx, int i, int dz, boolean surface) {
		double band = noise(dx * 0.05 + i * 0.16, dz * 0.05, 77);
		if (surface && i > SEA_TOP + 1 && hash(dx * 5 + i, dz, 79) < 0.04) return CALCITE; // salt streaks
		if (band > 0.68) return TUFF;
		if (surface && hash(dx, dz * 3 + i, 83) < 0.25) return COBBLED;
		if (band < 0.22) return SMOOTH_BASALT;
		return DEEPSLATE;
	}

	private void corridorColumn(int dx, int dz, double d, BlockState[] col) {
		boolean wall = Math.abs(dx) == CORRIDOR_HALF + 1;
		if (d > R) {
			// the causeway: a solid pier from the sea bed up
			for (int i = 0; i < FLOOR_TOP; i++) col[i] = i <= SEA_TOP + 1 ? DEEPSLATE : hash(dx, dz * 7 + i, 85) < 0.15 ? TUFF : TUFF_BRICKS;
			col[FLOOR_TOP] = wall ? TUFF_BRICKS : dz % 4 == 0 ? CHISELED_TUFF : POLISHED_TUFF;
		} else {
			for (int i = FLOOR_TOP - SLAB; i < FLOOR_TOP; i++) col[i] = DEEPSLATE;
			col[FLOOR_TOP] = floorBlock(dx, dz, d);
		}
		if (dz >= GATE_Z) {
			// the end wall, the gate in front of it
			for (int i = FLOOR_TOP + 1; i <= FLOOR_TOP + CORRIDOR_HEIGHT + 1; i++) col[i] = dz > GATE_Z ? TUFF_BRICKS : AIR;
			if (dz == GATE_Z) {
				for (int i = FLOOR_TOP + 1; i <= FLOOR_TOP + CORRIDOR_HEIGHT; i++) col[i] = wall ? CHISELED_TUFF_BRICKS : gate();
				col[FLOOR_TOP + CORRIDOR_HEIGHT + 1] = COPPER_BAND;
			}
			col[FLOOR_TOP + CORRIDOR_HEIGHT + 2] = COPPER;
			return;
		}
		if (!wall && d <= R) return; // open onto the plateau
		for (int i = FLOOR_TOP + 1; i <= FLOOR_TOP + CORRIDOR_HEIGHT + 1; i++) {
			int h = i - FLOOR_TOP;
			if (!wall && h <= CORRIDOR_HEIGHT) continue;
			if (wall && h <= CORRIDOR_HEIGHT) {
				// windows of copper grate onto the storm
				boolean window = d > R + 1 && dz % 4 != 0 && h >= 2 && h <= 4;
				col[i] = window ? GRATE : dz % 4 == 0 ? CHISELED_TUFF_BRICKS : TUFF_BRICKS;
			} else {
				col[i] = !wall && dz % 4 == 2 ? SEA_LANTERN : COPPER;
			}
		}
		if (wall) col[FLOOR_TOP + CORRIDOR_HEIGHT + 2] = d > R ? COPPER : AIR;
	}

	private BlockState gate() {
		return FogGateBlock.state(DragonKind.MYTHRAX, Direction.SOUTH);
	}

	/** Dark deepslate tiles and polished deepslate, tuff patches, verdigris rings, scars of fused rock where bolts struck. */
	private static BlockState floorBlock(int dx, int dz, double d) {
		if (d < 2.5) return CHISELED_DEEPSLATE;
		if (Math.abs(d - 9) < 0.55 || Math.abs(d - 24) < 0.55) return hash(dx, dz, 43) < 0.3 ? COPPER_W : COPPER;
		if (isScar(dx, dz)) return hash(dx, dz, 47) < 0.08 ? TINTED : CRACKED_TILES;
		double n = noise(dx * 0.07, dz * 0.07, 9);
		if (n > 0.74) return TUFF;
		if (n < 0.3) return POLISHED;
		return hash(dx, dz, 45) < 0.12 ? CRACKED_TILES : TILES;
	}

	/** Branching scars across the floor (two networks of thin lines). */
	private static boolean isScar(int dx, int dz) {
		return contour(dx * 0.11 + 7, dz * 0.11 - 3, 0.11, 5, 0.45) || contour(dx * 0.19 - 11, dz * 0.19 + 23, 0.19, 6, 0.35);
	}

	private static boolean contour(double x, double z, double step, int seed, double width) {
		double n = noise(x, z, seed);
		double gx = (noise(x + step, z, seed) - noise(x - step, z, seed)) * 0.5, gz = (noise(x, z + step, seed) - noise(x, z - step, seed)) * 0.5;
		double g = Math.sqrt(gx * gx + gz * gz);
		return g > 0.008 && Math.abs(n - 0.5) < g * width;
	}

	/** A tuff spire, a band of verdigris copper near the top, a lightning rod on its crown. */
	private static void spire(Spire s, int dx, int dz, BlockState[] col) {
		int px = dx - s.x, pz = dz - s.z;
		double pd = Math.sqrt(px * px + pz * pz);
		if (pd > s.radius + 0.5) return;
		int h = s.height - (pd > 1.5 ? 1 + (int) (hash(dx, dz, 53) * 2) : 0);
		for (int i = 1; i <= h; i++) {
			int idx = FLOOR_TOP + i;
			BlockState b;
			if (i == h - 2 || i == h - 3) b = pd < 0.5 ? TUFF_BRICKS : COPPER_BAND;
			else if (i == h) b = pd < 0.5 ? CHISELED_TUFF : POLISHED_TUFF;
			else if (i % 5 == 0) b = CHISELED_TUFF_BRICKS;
			else b = hash(dx * 7 + i, dz, 57) < 0.2 ? TUFF : TUFF_BRICKS;
			col[idx] = b;
		}
		if (pd < 0.5) col[FLOOR_TOP + h + 1] = ROD;
	}

	/** A sea stack: rough rock out of the water, narrowing upward. */
	private static void stack(Stack s, int dx, int dz, BlockState[] col) {
		int px = dx - s.x, pz = dz - s.z;
		double pd = Math.sqrt(px * px + pz * pz);
		if (pd > s.radius + 2.5) return;
		int top = FLOOR_TOP + s.top;
		for (int i = 0; i <= top && i < col.length; i++) {
			double k = (top - i) / (double) Math.max(1, top);
			double rr = s.radius * (0.55 + 0.45 * k) + 1.2 * noise(px * 0.3 + i * 0.1, pz * 0.3, 87) + (i <= SEA_TOP + 1 ? 1.5 : 0);
			if (pd <= rr) col[i] = cliffBlock(dx, i, dz, pd > rr - 1.2);
		}
		if (s.rod && pd < 0.5 && top + 1 < col.length) {
			col[top] = COPPER_BAND;
			col[top + 1] = ROD;
		}
	}

	private static double wrap(double a) {
		return Math.atan2(Math.sin(a), Math.cos(a));
	}

	static double hash(int x, int z, int salt) {
		return FrostArena.hash(x, z, salt + 2000);
	}

	static double noise(double x, double z, int salt) {
		return FrostArena.noise(x, z, salt + 2000);
	}
}
