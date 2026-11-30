package net.season6.backpack;

import net.minecraft.world.SimpleContainer;

/** Implemented by Player through a mixin. */
public interface BackpackHolder {
	SimpleContainer backpack$getBackpack();
}
