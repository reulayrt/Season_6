package net.season6.wide_hotbar;

import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;

/** Implemented by Inventory through a mixin: the 6 extra hotbar slots. */
public interface ExtraSlotsHolder {
	NonNullList<ItemStack> wide_hotbar$getExtras();
}
