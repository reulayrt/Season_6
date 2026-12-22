package net.season6.dragons.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;

/**
 * One lair per dragon per world (1.20.0; Logan: two piglin maps pointed in different directions, there should be one
 * gate per dragon in the whole world). The structure sets still spread candidate chunks over the world (so vanilla's
 * {@code /locate} and exploration maps find the lair the usual way), but only one of them may hold a lair: the
 * candidate nearest a point just past the start of the dragon's wedge ({@link LairZones}) whose terrain and biome
 * pass. Every other candidate is turned down in {@link LairStructure#findGenerationPoint}. The choice only depends on
 * the seed and the terrain, so every thread, every restart and every map agree on it. Worked out once per world,
 * dimension and dragon, the first time worldgen or a map search asks.
 */
public final class LairSite {
	/** Cells searched round the target point, nearest first, before giving up (that dimension holds no lair). */
	private static final int SEARCH_CELLS = 24;

	private record Key(DragonKind kind, long seed, ChunkGenerator generator) {}

	/** The chosen chunk, or {@link #NONE} when that dimension can't hold the dragon's lair. */
	private static final Map<Key, ChunkPos> SITES = new ConcurrentHashMap<>();
	private static final ChunkPos NONE = new ChunkPos(Integer.MIN_VALUE, Integer.MIN_VALUE);

	/** Checks a candidate chunk's terrain at its middle block: the lair's base y, or empty. */
	public interface Terrain {
		Optional<Integer> baseY(int x, int z);
	}

	private LairSite() {}

	/** True if this chunk is the dragon's one lair site in the context's world and dimension. */
	public static boolean isSite(DragonKind kind, Structure.GenerationContext ctx, Terrain terrain) {
		Key key = new Key(kind, ctx.seed(), ctx.chunkGenerator());
		ChunkPos site = SITES.get(key);
		if (site == null) {
			site = find(kind, ctx, terrain);
			ChunkPos prev = SITES.putIfAbsent(key, site);
			if (prev != null) site = prev;
			else if (site != NONE) Dragons.LOG.info("Dragons: the {} lair of this world is at chunk {}, {} (block {}, {})",
					kind.id, site.x(), site.z(), site.getMiddleBlockX(), site.getMiddleBlockZ());
		}
		return site != NONE && site.equals(ctx.chunkPos());
	}

	private static ChunkPos find(DragonKind kind, Structure.GenerationContext ctx, Terrain terrain) {
		StructureSet set = ctx.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getValue(Dragons.id(kind.id + "_lair"));
		if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement spread)) return NONE;
		long seed = ctx.seed();
		double angle = LairZones.angle(kind, seed);
		// just past the start of the wedge, half a cell further out, so the site is a little beyond the start distance
		double dist = LairZones.minDist(kind, seed) + spread.spacing() * 8.0;
		int tx = (int) Math.round(Math.cos(angle) * dist), tz = (int) Math.round(Math.sin(angle) * dist);
		int cellX = Math.floorDiv(tx >> 4, spread.spacing()), cellZ = Math.floorDiv(tz >> 4, spread.spacing());

		List<ChunkPos> candidates = new ArrayList<>();
		for (int dx = -SEARCH_CELLS; dx <= SEARCH_CELLS; dx++)
			for (int dz = -SEARCH_CELLS; dz <= SEARCH_CELLS; dz++)
				candidates.add(spread.getPotentialStructureChunk(seed, (cellX + dx) * spread.spacing(), (cellZ + dz) * spread.spacing())); // takes chunk coords
		candidates.sort(Comparator.comparingDouble(c -> sq(c.getMiddleBlockX() - tx) + sq(c.getMiddleBlockZ() - tz)));

		ChunkGenerator gen = ctx.chunkGenerator();
		int seaY = gen.getSeaLevel();
		for (ChunkPos c : candidates) {
			int x = c.getMiddleBlockX(), z = c.getMiddleBlockZ();
			if (!LairZones.allowed(kind, seed, x, z)) continue;
			// cheap first look at the biome at sea level (a wrong dimension fails here for every candidate)
			if (!biomeOk(ctx, x, seaY, z)) continue;
			Optional<Integer> y = terrain.baseY(x, z);
			if (y.isEmpty() || !biomeOk(ctx, x, y.get(), z)) continue; // vanilla's own check: the biome at the lair's base
			return c;
		}
		return NONE;
	}

	private static boolean biomeOk(Structure.GenerationContext ctx, int x, int y, int z) {
		return ctx.validBiome().test(ctx.chunkGenerator().getBiomeSource().getNoiseBiome(
				QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), ctx.randomState().sampler()));
	}

	private static double sq(double v) {
		return v * v;
	}

}
