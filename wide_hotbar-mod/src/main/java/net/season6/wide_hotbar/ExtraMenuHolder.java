package net.season6.wide_hotbar;

/** Implemented by InventoryMenu through a mixin: where its extra hotbar slots start (-1 = none). */
public interface ExtraMenuHolder {
	int wide_hotbar$getFirstExtraSlot();
}
