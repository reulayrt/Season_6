package net.season6.wide_hotbar;

/**
 * Implemented by every AbstractContainerMenu through a mixin: where its added slots (hotbar 10-15, then tool slots
 * 1-6) start; -1 = none (only the player's InventoryMenu and storage menus get them).
 */
public interface ExtraMenuHolder {
	int wide_hotbar$getFirstExtraSlot();

	void wide_hotbar$setFirstExtraSlot(int slot);
}
