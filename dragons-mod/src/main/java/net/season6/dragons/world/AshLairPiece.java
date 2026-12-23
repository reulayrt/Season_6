package net.season6.dragons.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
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
 * Vorgrath's lair entrance, on a Nether floor: a ruined blackstone platform in front of a wall of basalt columns
 * veined with magma, the golden mist set in a blackstone arch in the wall (facing south), broken pillars on the south
 * rim, the burnt rib cage of something huge on the east side, basalt spikes, stairs down on the south side, all on a
 * blackstone foundation that fills lava and gaps below. Every block is a function of the position, so chunks line up.
 */
public class AshLairPiece extends StructurePiece {
	private static final int R = 12, BELOW = 14, ABOVE = 22, HALF = 18;
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState BRICK = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(),
			CRACKED = Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), CHISELED = Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(),
			GILDED = Blocks.GILDED_BLACKSTONE.defaultBlockState(), BLACKSTONE = Blocks.BLACKSTONE.defaultBlockState(),
			POLISHED = Blocks.POLISHED_BLACKSTONE.defaultBlockState(),
			BASALT = Blocks.BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y),
			SMOOTH = Blocks.SMOOTH_BASALT.defaultBlockState(), MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState(),
			BONE = Blocks.BONE_BLOCK.defaultBlockState(), FILL = Blocks.BLACKSTONE.defaultBlockState(),
			SHROOMLIGHT = Blocks.SHROOMLIGHT.defaultBlockState(),
			LANTERN = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false),
			STAIRS = Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
	/** "fill only if air / replaceable / fluid" marker. */
	private static final BlockState FOUNDATION = Blocks.STRUCTURE_VOID.defaultBlockState();

	private final int cx, baseY, cz;
	private final long seed;

	public AshLairPiece(int cx, int baseY, int cz, long seed) {
		super(LairRegistry.ASH_LAIR, 0, new BoundingBox(cx - HALF, baseY - BELOW, cz - HALF, cx + HALF, baseY + ABOVE, cz + HALF));
		this.cx = cx;
		this.baseY = baseY;
		this.cz = cz;
		this.seed = seed;
	}

	public AshLairPiece(CompoundTag tag) {
		this(tag.getIntOr("cx", 0), tag.getIntOr("baseY", 64), tag.getIntOr("cz", 0), tag.getLongOr("seed", 0L));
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

	/** Block at an offset from the platform centre (dy 0 = platform floor); null = leave the terrain alone. */
	private BlockState at(int dx, int dy, int dz) {
		double d = Math.sqrt(dx * dx + dz * dz);

		// gate in its arch (dz -10 / -9), set into the basalt wall
		if (dz == -10 && Math.abs(dx) <= 2 && dy >= 1 && dy <= 6)
			return FogGateBlock.state(DragonKind.VORGRATH, Direction.SOUTH);
		if ((dz == -10 || dz == -9) && Math.abs(dx) <= 4 && dy >= 1 && dy <= 9) {
			int ax = Math.abs(dx);
			if (ax >= 3 && dy <= 8) return dy == 1 || dy == 8 ? CHISELED : dy == 4 ? GILDED : brick(dx, dy, dz);
			if (dy >= 7 && dy <= 8) return dx == 0 && dy == 8 && dz == -9 ? GILDED : brick(dx, dy, dz);
			if (dy == 9) return ax <= 1 && dz == -9 ? CHISELED : ax == 4 && dz == -9 ? LANTERN : null;
		}

		// wall of basalt columns behind the gate and around the north half
		int wall = wallHeight(dx, dz, d);
		if (wall > 0) {
			if (dy <= 0) return dy >= -8 ? FOUNDATION : null;
			if (dy > wall) return dy <= wall + 3 ? AIR : null;
			return dy == wall ? BLACKSTONE : rock(dx, dy, dz);
		}

		boolean platform = d <= R + 0.5 && dz >= -10;
		if (platform) {
			if (dy < 0) return dy >= -12 ? FOUNDATION : null;
			if (dy == 0) return floor(dx, dz, d);
			BlockState feature = feature(dx, dy, dz);
			if (feature != null) return feature;
			return dy <= 14 ? AIR : null;
		}

		// stairs down the south side
		if (dz > R && dz <= R + 5 && Math.abs(dx) <= 2) {
			int step = -(dz - R);
			if (dy < step) return dy >= step - 6 ? FOUNDATION : null;
			if (dy == step) return STAIRS;
			return dy <= step + 6 ? AIR : null;
		}
		return null;
	}

	private int wallHeight(int dx, int dz, double d) {
		if (d > HALF - 0.5) return 0;
		int h = 0;
		if (dz <= -11 && Math.abs(dx) <= 16) {
			h = 13 + (int) (5 * noise(dx * 0.22, dz * 0.22, 3)) + (int) (hash(dx, dz, 4) * 3); // ragged column tops
			if (Math.abs(dx) > 11) h -= (Math.abs(dx) - 11) * 2;
		}
		if (d >= R + 1 && dz <= 3) {
			int w = 5 + (int) ((dz <= -11 ? 1.0 : (3 - dz) / 14.0) * 8 + 4 * noise(dx * 0.3, dz * 0.3, 7)) + (int) (hash(dx, dz, 8) * 2);
			h = Math.max(h, w);
		}
		return Math.max(0, h);
	}

	private BlockState floor(int dx, int dz, double d) {
		if (d < 1.6) return CHISELED;
		if (d >= 4.5 && d <= 5.5) return hash(dx, dz, 9) < 0.7 ? GILDED : BRICK;
		double n = noise(dx * 0.25, dz * 0.25, 11);
		if (n > 0.72) return BASALT;
		if (n < 0.2) return BLACKSTONE;
		if (n > 0.6 && n < 0.64) return POLISHED;
		return brick(dx, 0, dz);
	}

	/** Broken pillars on the south rim, basalt spikes, the burnt rib cage. */
	private BlockState feature(int dx, int dy, int dz) {
		for (int k = 0; k < 6; k++) {
			double a = Math.toRadians(20 + k * 28);
			int px = (int) Math.round(Math.cos(a) * 10), pz = (int) Math.round(Math.sin(a) * 10);
			if ((dx == px || dx == px + 1) && (dz == pz || dz == pz + 1)) {
				int h = 2 + (int) (hash(k, 1, 13) * 6) - (int) (hash(dx, dz, 17) * 2);
				if (dy < h) return brick(dx, dy, dz);
				if (dy == h) return k == 2 && dx == px && dz == pz ? SHROOMLIGHT : POLISHED;
				return null;
			}
		}
		int[][] spikes = { { -9, 4, 8 }, { -7, -4, 6 }, { -10, -1, 5 } };
		for (int[] s : spikes) {
			double sd = Math.sqrt((dx - s[0]) * (dx - s[0]) + (dz - s[1]) * (dz - s[1]));
			double r = 1.8 * (1 - (dy - 1) / (double) s[2]);
			if (dy >= 1 && dy <= s[2] && sd <= r) return dy == s[2] ? BLACKSTONE : sd < r - 0.8 && dy % 3 == 1 ? MAGMA : BASALT;
		}
		// rib cage on its side: arcs in the x-y plane at dz -4, -1, 2, 5, spine along the top
		if (dx >= 3 && dx <= 12 && dz >= -4 && dz <= 5) {
			if (dy == 4 && dx == 8) return BONE;
			if ((dz + 4) % 3 == 0) {
				for (int i = 0; i <= 12; i++) {
					double a = Math.toRadians(8 + i * 13.5);
					int rx = 8 + (int) Math.round(Math.cos(a) * 4.5), ry = -1 + (int) Math.round(Math.sin(a) * 5);
					if (rx == dx && ry == dy) return hash(dx, dz * 3 + dy, 21) < 0.3 ? BLACKSTONE : BONE; // charred in places
				}
			}
		}
		return null;
	}

	private BlockState brick(int dx, int dy, int dz) {
		double h = hash(dx * 31 + dy, dz, 19);
		return h < 0.3 ? CRACKED : BRICK;
	}

	private BlockState rock(int dx, int dy, int dz) {
		double vein = Math.abs(noise(dx * 0.25 + dy * 0.05, dz * 0.25 - dy * 0.04, 23) - 0.5);
		if (dy > 2 && vein < 0.03) return MAGMA;
		double v = noise(dx * 0.2 + dy * 0.1, dz * 0.2 - dy * 0.08, 25);
		return v > 0.75 ? BLACKSTONE : v < 0.2 ? SMOOTH : BASALT;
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
