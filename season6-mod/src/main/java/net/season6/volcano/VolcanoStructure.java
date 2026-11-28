package net.season6.volcano;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/** A large procedural volcano. Size range comes from the structure JSON. */
public class VolcanoStructure extends Structure {
	public static final MapCodec<VolcanoStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			settingsCodec(i),
			Codec.intRange(16, 200).fieldOf("min_radius").forGetter(s -> s.minRadius),
			Codec.intRange(16, 200).fieldOf("max_radius").forGetter(s -> s.maxRadius),
			Codec.intRange(16, 200).fieldOf("min_height").forGetter(s -> s.minHeight),
			Codec.intRange(16, 200).fieldOf("max_height").forGetter(s -> s.maxHeight)
	).apply(i, VolcanoStructure::new));

	private final int minRadius, maxRadius, minHeight, maxHeight;

	public VolcanoStructure(StructureSettings settings, int minRadius, int maxRadius, int minHeight, int maxHeight) {
		super(settings);
		this.minRadius = Math.min(minRadius, maxRadius);
		this.maxRadius = Math.max(minRadius, maxRadius);
		this.minHeight = Math.min(minHeight, maxHeight);
		this.maxHeight = Math.max(minHeight, maxHeight);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
		WorldgenRandom random = ctx.random();
		ChunkPos chunk = ctx.chunkPos();
		int cx = chunk.getMiddleBlockX();
		int cz = chunk.getMiddleBlockZ();
		ChunkGenerator gen = ctx.chunkGenerator();

		int radius = minRadius + random.nextInt(maxRadius - minRadius + 1);
		int height = minHeight + random.nextInt(maxHeight - minHeight + 1);
		long seed = random.nextLong();

		// Base = lowest ground (ignoring water) around the inner half of the cone, so it never floats.
		int baseY = floor(gen, ctx, cx, cz);
		int ring = radius / 2;
		for (int a = 0; a < 8; a++) {
			double ang = a * Math.PI / 4;
			baseY = Math.min(baseY, floor(gen, ctx, cx + (int) (Math.cos(ang) * ring), cz + (int) (Math.sin(ang) * ring)));
		}

		int maxY = ctx.heightAccessor().getMaxY() - 8;
		if (baseY + height > maxY) height = maxY - baseY;
		// Ocean volcanoes must actually break the surface to be islands.
		if (baseY + height < gen.getSeaLevel() + 20) return Optional.empty();

		VolcanoPiece piece = new VolcanoPiece(cx, baseY, cz, radius, height, seed);
		return Optional.of(new GenerationStub(new BlockPos(cx, baseY, cz), b -> b.addPiece(piece)));
	}

	private static int floor(ChunkGenerator gen, GenerationContext ctx, int x, int z) {
		return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState()) - 1;
	}

	@Override
	public StructureType<?> type() {
		return VolcanoRegistry.VOLCANO;
	}
}
