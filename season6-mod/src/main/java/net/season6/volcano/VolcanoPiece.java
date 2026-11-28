package net.season6.volcano;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * One volcano. postProcess is called once per chunk the volcano overlaps, so every block choice is a
 * pure function of (x, y, z, seed): chunks generate independently and still line up seamlessly.
 */
public class VolcanoPiece extends StructurePiece {
	private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	// Stored in NBT.
	private final int cx, baseY, cz, radius, height;
	private final long seed;

	// Derived from seed (not stored).
	private final double rimT;          // crater radius as a fraction of the cone radius
	private final int craterDepth;      // crater floor depth below the rim
	private final int lavaY;            // lava lake surface
	private final double[] lobeAmp = new double[4], lobePhase = new double[4];
	private final double[] streamAngle, streamPhase;

	public VolcanoPiece(int cx, int baseY, int cz, int radius, int height, long seed) {
		super(VolcanoRegistry.VOLCANO_PIECE, 0, box(cx, baseY, cz, radius, height));
		this.cx = cx; this.baseY = baseY; this.cz = cz; this.radius = radius; this.height = height; this.seed = seed;
		Random r = new Random(seed);
		this.rimT = 0.17 + r.nextDouble() * 0.06;
		this.craterDepth = Math.max(8, (int) (height * (0.22 + r.nextDouble() * 0.08)));
		this.lavaY = baseY + height - (int) Math.round(craterDepth * 0.55);
		for (int k = 0; k < 4; k++) {
			lobeAmp[k] = (0.03 + r.nextDouble() * 0.05) / (1 + k * 0.5);
			lobePhase[k] = r.nextDouble() * Math.PI * 2;
		}
		int streams = 3 + r.nextInt(3);
		streamAngle = new double[streams];
		streamPhase = new double[streams];
		for (int i = 0; i < streams; i++) {
			streamAngle[i] = (i + r.nextDouble() * 0.6) * (Math.PI * 2 / streams);
			streamPhase[i] = r.nextDouble() * Math.PI * 2;
		}
	}

	public VolcanoPiece(CompoundTag tag) {
		this(tag.getIntOr("cx", 0), tag.getIntOr("baseY", 64), tag.getIntOr("cz", 0),
				tag.getIntOr("radius", 64), tag.getIntOr("height", 64), tag.getLongOr("seed", 0L));
	}

	private static BoundingBox box(int cx, int baseY, int cz, int radius, int height) {
		int r = (int) Math.ceil(radius * 1.2) + 2; // lobes can push the edge out ~15%
		return new BoundingBox(cx - r, baseY - 12, cz - r, cx + r, baseY + height + 6, cz + r);
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
		tag.putInt("cx", cx); tag.putInt("baseY", baseY); tag.putInt("cz", cz);
		tag.putInt("radius", radius); tag.putInt("height", height); tag.putLong("seed", seed);
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator gen, RandomSource random,
			BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
		int x0 = Math.max(chunkBox.minX(), boundingBox.minX()), x1 = Math.min(chunkBox.maxX(), boundingBox.maxX());
		int z0 = Math.max(chunkBox.minZ(), boundingBox.minZ()), z1 = Math.min(chunkBox.maxZ(), boundingBox.maxZ());
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				double dx = x - cx, dz = z - cz;
				double dist = Math.sqrt(dx * dx + dz * dz);
				double theta = Math.atan2(dz, dx);
				double t = dist / (radius * (1 + lobes(theta)));
				if (t >= 1) continue;

				boolean crater = t < rimT;
				int topY = baseY + (int) Math.round(profile(t) + roughness(x, z, t, crater));
				int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
				if (!crater && topY <= ground) continue; // existing terrain is already higher here

				int stream = crater ? 0 : stream(theta, dist, t);
				boolean vent = t < rimT * 0.25;
				int yStart = Math.min(ground + 1, topY - 3);
				int yEnd = crater ? Math.max(Math.max(topY, ground), lavaY) : topY;

				for (int y = yStart; y <= yEnd; y++) {
					BlockState state;
					if (y > topY) {
						state = y <= lavaY ? LAVA : AIR; // crater lake / carve out higher terrain
					} else if (vent && y > topY - 12) {
						state = LAVA;
					} else {
						state = material(x, y, z, topY - y, t, crater, stream);
					}
					level.setBlock(pos.set(x, y, z), state, 2);
				}
			}
		}
	}

	/** Height above baseY at normalized distance t (0 = center, 1 = edge). */
	private double profile(double t) {
		if (t < rimT) {
			double u = t / rimT;
			return height - craterDepth * (1 - u * u);
		}
		return height * Math.pow((1 - t) / (1 - rimT), 1.35);
	}

	/** Small bumps on the flanks, fading out at the edge so the cone blends into the terrain. */
	private double roughness(int x, int z, double t, boolean crater) {
		if (crater) return 0;
		double fade = Math.min(1, (1 - t) * 5);
		return (valueNoise(x, z, 14) * 2.5 + valueNoise(x + 9173, z - 3121, 5) * 0.8) * fade;
	}

	/** Irregular outline: a few smooth lobes around the circle. */
	private double lobes(double theta) {
		double v = 0;
		for (int k = 0; k < 4; k++) v += lobeAmp[k] * Math.sin((k + 2) * theta + lobePhase[k]);
		return v;
	}

	/** 0 = none, 1 = stream edge, 2 = stream core (magma). */
	private int stream(double theta, double dist, double t) {
		if (t < rimT || t > 0.92) return 0;
		int best = 0;
		for (int i = 0; i < streamAngle.length; i++) {
			double center = streamAngle[i] + 0.18 * Math.sin(t * 9 + streamPhase[i]);
			double d = Math.abs(Math.atan2(Math.sin(theta - center), Math.cos(theta - center))) * dist;
			double width = 1.2 + 1.6 * (1 - t);
			if (d < width * 0.5) return 2;
			if (d < width + 1.5) best = 1;
		}
		return best;
	}

	private BlockState material(int x, int y, int z, int depth, double t, boolean crater, int stream) {
		double r = hash01(x, y, z);
		if (crater) {
			if (depth == 0) return r < 0.45 ? Blocks.OBSIDIAN.defaultBlockState()
					: r < 0.75 ? Blocks.MAGMA_BLOCK.defaultBlockState() : Blocks.BASALT.defaultBlockState();
			if (depth <= 2) return r < 0.5 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.BASALT.defaultBlockState();
		}
		if (depth == 0) {
			if (stream == 2) return Blocks.MAGMA_BLOCK.defaultBlockState();
			if (stream == 1) return r < 0.55 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.BASALT.defaultBlockState();
			if (t < 0.5) {
				double magma = 0.12 * (1 - t / 0.5);
				if (r < magma) return Blocks.MAGMA_BLOCK.defaultBlockState();
				if (r < 0.35) return Blocks.BASALT.defaultBlockState();
				if (r < 0.60) return Blocks.BLACKSTONE.defaultBlockState();
				if (r < 0.80) return Blocks.TUFF.defaultBlockState();
				return Blocks.SMOOTH_BASALT.defaultBlockState();
			}
			if (r < 0.30) return Blocks.TUFF.defaultBlockState();
			if (r < 0.50) return Blocks.SMOOTH_BASALT.defaultBlockState();
			if (r < 0.65) return Blocks.BASALT.defaultBlockState();
			if (r < 0.78) return Blocks.BLACKSTONE.defaultBlockState();
			if (r < 0.90) return Blocks.GRAVEL.defaultBlockState();
			return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
		}
		if (depth <= 3) {
			if (r < 0.40) return Blocks.BASALT.defaultBlockState();
			if (r < 0.70) return Blocks.BLACKSTONE.defaultBlockState();
			return Blocks.TUFF.defaultBlockState();
		}
		if (t < 0.2 && r < 0.15) return Blocks.MAGMA_BLOCK.defaultBlockState();
		if (r < 0.30) return Blocks.TUFF.defaultBlockState();
		if (r < 0.55) return Blocks.BLACKSTONE.defaultBlockState();
		if (r < 0.75) return Blocks.BASALT.defaultBlockState();
		return Blocks.STONE.defaultBlockState();
	}

	// ---- deterministic noise (no world RNG, so chunks agree with each other) ----

	private double hash01(int x, int y, int z) {
		long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
		h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
		h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
		h ^= h >>> 31;
		return (h >>> 11) * 0x1.0p-53;
	}

	/** Smooth 2D value noise in [-1, 1] with the given cell size in blocks. */
	private double valueNoise(int x, int z, int cell) {
		int gx = Math.floorDiv(x, cell), gz = Math.floorDiv(z, cell);
		double fx = smooth((x - gx * (double) cell) / cell), fz = smooth((z - gz * (double) cell) / cell);
		double a = hash01(gx, 0, gz), b = hash01(gx + 1, 0, gz);
		double c = hash01(gx, 0, gz + 1), d = hash01(gx + 1, 0, gz + 1);
		double v = (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz;
		return v * 2 - 1;
	}

	private static double smooth(double f) {
		return f * f * (3 - 2 * f);
	}
}
