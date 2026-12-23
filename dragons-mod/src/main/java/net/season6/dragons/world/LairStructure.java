package net.season6.dragons.world;

import java.util.Arrays;
import java.util.Optional;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.season6.dragons.DragonKind;

/** A dragon's lair entrance: one procedural piece per dragon, on the surface (Glacius), a Nether cave floor (Vorgrath) or the open sea (Mythrax). */
public class LairStructure extends Structure {
	public static final MapCodec<LairStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			settingsCodec(i),
			StringRepresentable.fromEnum(DragonKind::values).fieldOf("dragon").forGetter(s -> s.dragon)
	).apply(i, LairStructure::new));

	private final DragonKind dragon;

	public LairStructure(StructureSettings settings, DragonKind dragon) {
		super(settings);
		this.dragon = dragon;
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
		ChunkPos chunk = ctx.chunkPos();
		int cx = chunk.getMiddleBlockX(), cz = chunk.getMiddleBlockZ();
		if (!LairZones.allowed(dragon, ctx.seed(), cx, cz)) return Optional.empty(); // its own direction, far out
		if (!LairSite.isSite(dragon, ctx, (x, z) -> baseY(ctx, x, z))) return Optional.empty(); // one lair per world (1.20.0)
		return switch (dragon) {
			case GLACIUS -> surface(ctx, cx, cz).map(y -> {
				long seed = ctx.random().nextLong();
				return new GenerationStub(new BlockPos(cx, y, cz), b -> b.addPiece(new FrostLairPiece(cx, y, cz, seed)));
			});
			case VORGRATH -> netherFloor(ctx, cx, cz).map(y -> {
				long seed = ctx.random().nextLong();
				return new GenerationStub(new BlockPos(cx, y, cz), b -> b.addPiece(new AshLairPiece(cx, y, cz, seed)));
			});
			case MYTHRAX -> ocean(ctx, cx, cz).map(y -> {
				long seed = ctx.random().nextLong();
				return new GenerationStub(new BlockPos(cx, y, cz), b -> b.addPiece(new StormLairPiece(cx, y, cz, seed)));
			});
			case ENDER -> Optional.empty(); // no lair: its gate stands in the End (world.EnderGate)
		};
	}

	/** The lair's base y at a candidate spot, by the same terrain check its own chunk uses. */
	private Optional<Integer> baseY(GenerationContext ctx, int x, int z) {
		return switch (dragon) {
			case GLACIUS -> surface(ctx, x, z);
			case VORGRATH -> netherFloor(ctx, x, z);
			case MYTHRAX -> ocean(ctx, x, z);
			case ENDER -> Optional.empty();
		};
	}

	/** A low-ish point of the ground under the platform, so it sits in the terrain rather than on stilts. */
	private static Optional<Integer> surface(GenerationContext ctx, int cx, int cz) {
		ChunkGenerator gen = ctx.chunkGenerator();
		int[] h = new int[9];
		int n = 0;
		for (int dx = -10; dx <= 10; dx += 10)
			for (int dz = -10; dz <= 10; dz += 10)
				h[n++] = gen.getBaseHeight(cx + dx, cz + dz, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
		Arrays.sort(h);
		int baseY = h[3];
		if (baseY <= gen.getSeaLevel() + 1 || h[8] - h[0] > 28) return Optional.empty();
		return Optional.of(baseY);
	}

	/**
	 * Open sea (Mythrax): water at least 3 deep all round under the island, so it stands alone. The landing sits
	 * {@code -StormLairPiece.WATER} blocks over the water's top block.
	 */
	private static Optional<Integer> ocean(GenerationContext ctx, int cx, int cz) {
		ChunkGenerator gen = ctx.chunkGenerator();
		int sea = gen.getSeaLevel();
		for (int dx = -24; dx <= 24; dx += 12)
			for (int dz = -24; dz <= 24; dz += 12) {
				if (Math.abs(dx) + Math.abs(dz) > 36) continue;
				int floor = gen.getBaseHeight(cx + dx, cz + dz, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
				if (floor > sea - 4) return Optional.empty();
			}
		return Optional.of(sea - 1 - StormLairPiece.WATER);
	}

	/**
	 * A cave floor in the Nether (no heightmap there: the ceiling is the "surface"): the lowest open floor above the
	 * lava sea at the centre with room for the arch, and floor near that height at most of 8 points around it.
	 * Returns the first air block above the floor.
	 */
	private static Optional<Integer> netherFloor(GenerationContext ctx, int cx, int cz) {
		ChunkGenerator gen = ctx.chunkGenerator();
		int lowest = Math.max(gen.getSeaLevel() + 3, ctx.heightAccessor().getMinY() + 4);
		NoiseColumn mid = gen.getBaseColumn(cx, cz, ctx.heightAccessor(), ctx.randomState());
		int baseY = -1;
		for (int y = lowest; y <= NETHER_TOP; y++) {
			if (solid(mid.getBlock(y - 1)) && open(mid, y, 14)) {
				baseY = y;
				break;
			}
		}
		if (baseY < 0) return Optional.empty();
		int ok = 0;
		for (int dx = -10; dx <= 10; dx += 10) {
			for (int dz = -10; dz <= 10; dz += 10) {
				if (dx == 0 && dz == 0) continue;
				NoiseColumn c = gen.getBaseColumn(cx + dx, cz + dz, ctx.heightAccessor(), ctx.randomState());
				for (int y = baseY - 6; y <= baseY + 4; y++) {
					if (solid(c.getBlock(y - 1)) && open(c, y, 6)) {
						ok++;
						break;
					}
				}
			}
		}
		return ok >= 6 ? Optional.of(baseY) : Optional.empty();
	}

	/** Highest Nether floor a lair may sit on (the roof is at 128). */
	private static final int NETHER_TOP = 96;

	private static boolean solid(BlockState s) {
		return !s.isAir() && s.getFluidState().isEmpty();
	}

	private static boolean open(NoiseColumn c, int y, int height) {
		for (int i = 0; i < height; i++) if (!c.getBlock(y + i).isAir()) return false;
		return true;
	}

	@Override
	public StructureType<?> type() {
		return LairRegistry.LAIR;
	}
}
