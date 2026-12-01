package net.season6.backpack;

import net.minecraft.world.entity.player.Player;

/**
 * Implemented by every AbstractContainerMenu through a mixin: where its backpack slots start (-1 = none; the player's
 * own InventoryMenu uses {@link Backpack#FIRST_MENU_SLOT} instead).
 */
public interface BackpackMenu {
	int backpack$getFirstSlot();

	/**
	 * Append the 27 backpack slots at the end of this menu if the player's client has the mod (decided the same way on
	 * both sides). Call it once the menu has added all its own slots; later calls do nothing.
	 */
	void backpack$appendSlots(Player player);
}
