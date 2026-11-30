package net.season6.backpack;

/** Implemented by every AbstractContainerMenu through a mixin: where its backpack slots start in a storage menu (-1 = none). */
public interface BackpackMenu {
	int backpack$getFirstSlot();
}
