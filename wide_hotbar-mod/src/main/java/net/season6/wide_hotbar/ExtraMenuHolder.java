package net.season6.wide_hotbar;

import net.minecraft.world.entity.player.Player;

/**
 * Implemented by every AbstractContainerMenu through a mixin: where its added slots (hotbar 10-15, then tool slots
 * 1-6) start; -1 = none.
 */
public interface ExtraMenuHolder {
	int wide_hotbar$getFirstExtraSlot();

	void wide_hotbar$setFirstExtraSlot(int slot);

	/** Whether {@link #wide_hotbar$appendSlots} added them (any menu but the player's InventoryMenu and creative's). */
	boolean wide_hotbar$isOtherMenu();

	/**
	 * Append hotbar slots 10-15 and the tool slots at the end of this menu if the player's client has the mod (decided
	 * the same way on both sides). Call it once the menu has added all its own slots (and after the backpack's); later
	 * calls do nothing.
	 */
	void wide_hotbar$appendSlots(Player player);
}
