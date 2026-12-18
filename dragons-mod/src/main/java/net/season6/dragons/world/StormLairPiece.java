package net.season6.dragons.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.season6.dragons.DragonKind;
import net.season6.dragons.block.FogGateBlock;

/**
 * Mythrax's lair: a storm-blasted island alone in the ocean, holding nothing but the way in. Beaches of sand and
 * gravel streaked with fulgurite (glass fused where lightning struck), rough tuff and deepslate rising to a crag on the
 * north side with the golden mist in a tuff-and-copper arch (facing south), a tall spire on the crag crowned with
 * lightning rods, broken pillars round a paved landing with lit copper bulbs, scorched rock. Its root goes down to the
 * sea floor (filling only water). Every block is a function of the position, so chunks line up.
 */
public class StormLairPiece extends StructurePiece {
	/** Island radius at the waterline; the paved landing's radius; box half-size, depth under the landing, height over it. */
	private static final int ISLAND = 24, R = 11, HALF = 36, BELOW = 64, ABOVE = 34;
	/** The water's top block, relative to the landing (dy 0). */
	public static final int WATER = -4;
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState TUFF = Blocks.TUFF.defaultBlockState(), POLISHED_TUFF = Blocks.POLISHED_TUFF.defaultBlockState(),
			TUFF_BRICKS = Blocks.TUFF_BRICKS.defaultBlockState(), CHISELED_TUFF = Blocks.CHISELED_TUFF.defaultBlockState(),
			CHISELED_TUFF_BRICKS = Blocks.CHISELED_TUFF_BRICKS.defaultBlockState(),
			DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y),
			COBBLED = Blocks.COBBLED_DEEPSLATE.defaultBlockState(), TILES = Blocks.DEEPSLATE_TILES.defaultBlockState(),
			CRACKED_TILES = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState(), SMOOTH_BASALT = Blocks.SMOOTH_BASALT.defaultBlockState(),
			CALCITE = Blocks.CALCITE.defaultBlockState(), SAND = Blocks.SAND.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState(),
			TINTED = Blocks.TINTED_GLASS.defaultBlockState(), STONE = Blocks.STONE.defaultBlockState(), FILL = Blocks.TUFF.defaultBlockState(),
			STAIRS = Blocks.TUFF_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
	private static final BlockState COPPER = Blocks.CUT_COPPER.waxed().oxidized().defaultBlockState(),
			COPPER_W = Blocks.CUT_COPPER.waxed().weathered().defaultBlockState(),
			COPPER_BAND = Blocks.CHISELED_COPPER.waxed().oxidized().defaultBlockState(),
			ROD = Blocks.LIGHTNING_ROD.waxed().oxidized().defaultBlockState(),
			BULB = Blocks.COPPER_BULB.waxed().unaffected().defaultBlockState().setValue(CopperBulbBlock.LIT, true);
	/** "fill only if air / replaceable / fluid" marker. */
	private static final BlockState FOUNDATION = Blocks.STRUCTURE_VOID.defaultBlockState();

	private final int cx, baseY, cz;
	private final long seed;

	public StormLairPiece(int cx, int baseY, int cz, long seed) {
		super(LairRegistry.STORM_LAIR, 0, new BoundingBox(cx - HALF, baseY - BELOW, cz - HALF, cx + HALF, baseY + ABOVE, cz + HALF));
		this.cx = cx;
		this.baseY = baseY;
		this.cz = cz;
		this.seed = seed;
	}

	public StormLairPiece(CompoundTag tag) {
		this(tag.getIntOr("cx", 0), tag.getIntOr("baseY", 66), tag.getIntOr("cz", 0), tag.getLongOr("seed", 0L));
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
		tag.putInt("cx", cx);
		tag.putInt("baseY", baseY);
		tag.putInt("cz", cz);
		tag.putLong("seed", seed);
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator gen, RandomSource random,
			BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int x = Math.max(chunkBox.minX(), boundingBox.minX()); x <= Math.min(chunkBox.maxX(), boundingBox.maxX()); x++) {
			for (int z = Math.max(chunkBox.minZ(), boundingBox.minZ()); z <= Math.min(chunkBox.maxZ(), boundingBox.maxZ()); z++) {
				for (int dy = -BELOW; dy <= ABOVE; dy++) {
					int y = baseY + dy;
					if (y < chunkBox.minY() || y > chunkBox.maxY()) continue;
					BlockState s = at(x - cx, dy, z - cz);
					if (s == null) continue;
					p.set(x, y, z);
					if (s == FOUNDATION) {
						BlockState cur = level.getBlockState(p);
						if (cur.isAir() || cur.canBeReplaced() || !cur.getFluidState().isEmpty()) level.setBlock(p, FILL, 2);
						continue;
					}
					level.setBlock(p, s, 2);
				}
			}
		}
	}

	/** Block at an offset from the landing's centre (dy 0 = the landing's floor); null = leave the world alone. */
	private BlockState at(int dx, int dy, int dz) {
		double d = Math.sqrt(dx * dx + dz * dz), ang = Math.atan2(dz, dx);
		double shore = shore(ang);

		// gate in its arch (dz -10 / -9), set into the crag
		if (dz == -10 && Math.abs(dx) <= 2 && dy >= 1 && dy <= 6) return FogGateBlock.state(DragonKind.MYTHRAX, Direction.SOUTH);
		if ((dz == -10 || dz == -9) && Math.abs(dx) <= 4 && dy >= 1 && dy <= 9) {
			int ax = Math.abs(dx);
			if (ax >= 3 && dy <= 8) return dy == 1 || dy == 8 ? CHISELED_TUFF_BRICKS : dy == 4 ? COPPER_BAND : brick(dx, dy, dz);
			if (dy >= 7 && dy <= 8) return dx == 0 && dy == 8 && dz == -9 ? COPPER_BAND : brick(dx, dy, dz);
			if (dy == 9) return ax <= 1 && dz == -9 ? CHISELED_TUFF : ax == 4 && dz == -9 ? BULB : null;
		}

		// under the water: the island's root, flaring down to the sea floor
		if (dy <= WATER) {
			double root = shore + (WATER - dy) * 0.35 + 1.5 * noise(dx * 0.15, dz * 0.15 + dy * 0.05, 31);
			if (d <= Math.min(root, HALF - 0.5)) return dy >= WATER - 1 && d > shore - 2 ? sandOrGravel(dx, dz) : FOUNDATION;
			return null;
		}

		// the crag behind the gate and round the north side, with the spire on it
		int crag = cragHeight(dx, dz, d);
		if (crag > 0) {
			if (dy <= crag) return dy == crag ? cragTop(dx, dz) : rock(dx, dy, dz);
			BlockState sp = spire(dx, dy, dz, crag);
			if (sp != null) return sp;
			return dy <= crag + 4 ? AIR : null;
		}

		if (d > shore) return null; // the sea

		int ground = groundHeight(dx, dz, d, shore);
		if (dy < ground) return dy < ground - 3 ? FOUNDATION : d > shore - 4.5 && dy >= ground - 2 ? sandOrGravel(dx, dz) : rock(dx, dy, dz);
		if (dy == ground) {
			if (d <= R + 0.5 && dz >= -10) return landing(dx, dz, d);
			if (dz > R && dz <= R + 3 && Math.abs(dx) <= 2) return STAIRS;
			if (d > shore - 4.5) return beach(dx, dz);
			return ground(dx, dz);
		}
		BlockState f = feature(dx, dy, dz, ground);
		if (f != null) return f;
		return dy <= ground + 10 ? AIR : null;
	}

	/** The waterline's distance from the centre by angle (a ragged shore). */
	private double shore(double ang) {
		double c = Math.cos(ang), s = Math.sin(ang);
		return ISLAND + 3.5 * noise(c * 2.5 + 30, s * 2.5 + 30, 3) + 1.5 * noise(c * 7 + 5, s * 7 + 5, 4) - 2;
	}

	/** Ground height (dy of the top block): the landing at 0, rough ground round it, beaches down to just over the water. */
	private int groundHeight(int dx, int dz, double d, double shore) {
		if (d <= R + 0.5 && dz >= -10) return 0;
		double beach = shore - d; // 0 at the waterline
		if (beach < 4.5) return WATER + 1 + (int) (beach * 0.45);
		double h = -1 + (beach - 4.5) * 0.35 + 2.5 * noise(dx * 0.12, dz * 0.12, 5) - 1.2;
		if (dz > R && Math.abs(dx) <= 2) h = Math.min(h, -(dz - R)); // the steps down to the south beach
		return (int) Math.round(Math.min(h, 3));
	}

	private int cragHeight(int dx, int dz, double d) {
		if (d > ISLAND - 3) return 0;
		int h = 0;
		if (dz <= -11 && Math.abs(dx) <= 15) {
			h = 12 + (int) (6 * noise(dx * 0.2, dz * 0.2, 7)) + (int) (hash(dx, dz, 8) * 3);
			if (Math.abs(dx) > 10) h -= (Math.abs(dx) - 10) * 2;
			h -= Math.max(0, (int) ((d - (ISLAND - 9)) * 1.5));
		}
		if (d >= R + 1 && dz <= 1 && dz > -11) {
			int w = 2 + (int) ((1 - dz) / 12.0 * 8 + 3 * noise(dx * 0.3, dz * 0.3, 9)) - (int) Math.max(0, (d - (ISLAND - 7)) * 1.2);
			h = Math.max(h, w);
		}
		return Math.max(0, h);
	}

	/** The spire on the crag: tuff brick narrowing upward, copper bands, lightning rods. */
	private BlockState spire(int dx, int dy, int dz, int crag) {
		int sx = 0, sz = -15, top = 30;
		int px = dx - sx, pz = dz - sz;
		double pd = Math.sqrt(px * px + pz * pz);
		if (dy > top + 1) return null;
		double r = 2.3 - (dy / (double) top) * 1.5;
		if (pd <= r) {
			if (dy == top + 1) return pd < 0.5 ? ROD : null;
			if (dy == top) return pd < 0.5 ? COPPER_BAND : null;
			if (dy % 6 == 0) return COPPER_BAND;
			return hash(dx * 5 + dy, dz, 11) < 0.15 ? TUFF : TUFF_BRICKS;
		}
		// two smaller rods on the crag either side
		for (int s = -1; s <= 1; s += 2) {
			int rx = s * 7, rz = -13;
			if (dx == rx && dz == rz && crag > 0) {
				int ch = cragHeight(rx, rz, Math.sqrt(rx * rx + rz * rz));
				if (dy == ch + 1 || dy == ch + 2) return COPPER;
				if (dy == ch + 3) return ROD;
			}
		}
		return null;
	}

	private BlockState landing(int dx, int dz, double d) {
		if (d < 1.6) return CHISELED_TUFF;
		if (d >= 5.5 && d <= 6.5) return hash(dx, dz, 13) < 0.25 ? COPPER_W : COPPER;
		double n = noise(dx * 0.25, dz * 0.25, 15);
		if (n > 0.74) return TUFF;
		if (hash(dx, dz, 17) < 0.06) return CRACKED_TILES;
		return n < 0.25 ? POLISHED_TUFF : brick(dx, 0, dz);
	}

	private BlockState beach(int dx, int dz) {
		if (scar(dx, dz)) return hash(dx, dz, 19) < 0.5 ? TINTED : SMOOTH_BASALT;
		return sandOrGravel(dx, dz);
	}

	private BlockState sandOrGravel(int dx, int dz) {
		return noise(dx * 0.2, dz * 0.2, 21) > 0.55 ? GRAVEL : SAND;
	}

	private BlockState ground(int dx, int dz) {
		if (scar(dx, dz)) return hash(dx, dz, 23) < 0.15 ? TINTED : SMOOTH_BASALT;
		double n = noise(dx * 0.18, dz * 0.18, 25);
		return n > 0.7 ? CALCITE : n > 0.45 ? TUFF : n > 0.25 ? COBBLED : STONE;
	}

	private BlockState cragTop(int dx, int dz) {
		if (scar(dx, dz)) return SMOOTH_BASALT;
		return hash(dx, dz, 27) < 0.3 ? COBBLED : TUFF;
	}

	/** Where lightning has struck: branching streaks of fused glass and black rock. */
	private boolean scar(int dx, int dz) {
		double x = dx * 0.16, z = dz * 0.16;
		double n = noise(x, z, 29), gx = noise(x + 0.16, z, 29) - noise(x - 0.16, z, 29), gz = noise(x, z + 0.16, 29) - noise(x, z - 0.16, 29);
		double g = Math.sqrt(gx * gx + gz * gz) * 0.5;
		return g > 0.01 && Math.abs(n - 0.5) < g * 0.4;
	}

	/** Broken pillars round the landing (a lit copper bulb on one), scattered rods on the rocks, a toppled column. */
	private BlockState feature(int dx, int dy, int dz, int ground) {
		for (int k = 0; k < 6; k++) {
			double a = Math.toRadians(20 + k * 28);
			int px = (int) Math.round(Math.cos(a) * 10), pz = (int) Math.round(Math.sin(a) * 10);
			if ((dx == px || dx == px + 1) && (dz == pz || dz == pz + 1)) {
				int h = 2 + (int) (hash(k, 1, 33) * 6) - (int) (hash(dx, dz, 35) * 2);
				if (dy <= ground) return null;
				if (dy < ground + h) return brick(dx, dy, dz);
				if (dy == ground + h) return (k == 1 || k == 4) && dx == px && dz == pz ? BULB : POLISHED_TUFF;
				return null;
			}
		}
		// rods standing on the rocks
		int[][] rods = { { -16, 6 }, { 15, 9 }, { -9, 17 }, { 18, -4 } };
		for (int[] r : rods) {
			if (dx == r[0] && dz == r[1]) {
				if (dy == ground + 1) return COPPER;
				if (dy == ground + 2) return ROD;
			}
		}
		// a toppled column on the east side, lying east-west
		if (dz == 3 && dx >= 13 && dx <= 18 && dy == ground + 1) return hash(dx, dz, 37) < 0.3 ? CHISELED_TUFF_BRICKS : TUFF_BRICKS;
		return null;
	}

	private BlockState brick(int dx, int dy, int dz) {
		return hash(dx * 31 + dy, dz, 39) < 0.25 ? TILES : TUFF_BRICKS;
	}

	private BlockState rock(int dx, int dy, int dz) {
		double v = noise(dx * 0.2 + dy * 0.1, dz * 0.2 - dy * 0.08, 41);
		return v > 0.72 ? TUFF : v < 0.22 ? SMOOTH_BASALT : v > 0.6 ? CALCITE : DEEPSLATE;
	}

	private double hash(int x, int z, int salt) {
		long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ (salt + seed) * 0x165667B19E3779F9L;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 11) / (double) (1L << 53);
	}

	private double noise(double x, double z, int salt) {
		int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
		double fx = x - x0, fz = z - z0;
		fx = fx * fx * (3 - 2 * fx);
		fz = fz * fz * (3 - 2 * fz);
		double a = hash(x0, z0, salt), b = hash(x0 + 1, z0, salt), c = hash(x0, z0 + 1, salt), e = hash(x0 + 1, z0 + 1, salt);
		return (a + (b - a) * fx) * (1 - fz) + (c + (e - c) * fx) * fz;
	}
}
