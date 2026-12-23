package net.season6.dragons.world;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;

/**
 * Lair maps made in code (Vorgrath's come from piglin bartering, where a loot-table exploration map can't work: the
 * barter loot context has no origin). Glacius's maps are a librarian trade in data. Same result as vanilla's
 * {@code exploration_map}: the nearest lair in a chunk not generated yet, red X, named "Map to the … Lair".
 */
public final class LairMaps {
	/** A piglin barter gives a Vorgrath lair map instead of its normal loot this often (1.18.1: 1 in 200; 1.18.0: 1 in 40; up to 1.17.1: 1 in 470). */
	public static final float BARTER_CHANCE = 1.0F / 200.0F;
	private static final int SEARCH_RADIUS = 50;

	private LairMaps() {}

	public static TagKey<Structure> mapTag(DragonKind kind) {
		return TagKey.create(Registries.STRUCTURE, Dragons.id("on_" + kind.id + "_maps"));
	}

	/** The map, or empty if no lair can be found from here (e.g. a piglin bartering in the Overworld). */
	public static ItemStack create(ServerLevel level, DragonKind kind, BlockPos from) {
		BlockPos pos = level.findNearestMapStructure(mapTag(kind), from, SEARCH_RADIUS, false);
		if (pos == null) return ItemStack.EMPTY;
		ItemStack map = MapItem.create(level, pos.getX(), pos.getZ(), (byte) 2, true, true);
		MapItem.renderBiomePreviewMap(level, map);
		MapItemSavedData.addTargetDecoration(map, pos, "+", MapDecorationTypes.RED_X);
		map.set(DataComponents.ITEM_NAME, Component.translatable("filled_map.dragons." + kind.id + "_lair").withStyle(ChatFormatting.GOLD));
		return map;
	}
}
