package net.season6.volcano;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.season6.Season6;

/**
 * Volcano worldgen. Java only provides the structure type and the piece that shapes the cone;
 * where/how often volcanoes spawn and their size range are datapack JSON:
 *   data/season6/worldgen/structure/volcano.json      (size range, biomes)
 *   data/season6/worldgen/structure_set/volcano.json  (rarity: spacing/separation)
 *   data/season6/tags/worldgen/biome/has_structure/volcano.json
 */
public final class VolcanoRegistry {
	public static StructureType<VolcanoStructure> VOLCANO;
	public static StructurePieceType VOLCANO_PIECE;

	public static void init() {
		VOLCANO = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, Season6.id("volcano"), () -> VolcanoStructure.CODEC);
		VOLCANO_PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, Season6.id("volcano"),
				(StructurePieceType.ContextlessType) VolcanoPiece::new);
	}

	private VolcanoRegistry() {}
}
