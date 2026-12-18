package net.season6.dragons.world;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.season6.dragons.Dragons;

/**
 * Lair worldgen: Java gives the structure type and pieces; where lairs spawn is datapack JSON
 * ({@code data/dragons/worldgen/structure/<id>_lair.json}, {@code structure_set}, biome tag
 * {@code has_structure/<id>_lair}).
 */
public final class LairRegistry {
	public static StructureType<LairStructure> LAIR;
	public static StructurePieceType FROST_LAIR, ASH_LAIR, STORM_LAIR;

	public static void init() {
		LAIR = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, Dragons.id("lair"), () -> LairStructure.CODEC);
		FROST_LAIR = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, Dragons.id("frost_lair"),
				(StructurePieceType.ContextlessType) FrostLairPiece::new);
		ASH_LAIR = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, Dragons.id("ash_lair"),
				(StructurePieceType.ContextlessType) AshLairPiece::new);
		STORM_LAIR = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, Dragons.id("storm_lair"),
				(StructurePieceType.ContextlessType) StormLairPiece::new);
	}

	private LairRegistry() {}
}
