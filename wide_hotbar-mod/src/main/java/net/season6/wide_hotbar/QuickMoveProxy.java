package net.season6.wide_hotbar;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Shift-click from a slot this mod appended to a menu. A menu's {@code quickMoveStack} only knows its own slot numbers,
 * so the stack is moved as if it sat in the player's hotbar slot 1: it's lent to that slot, the menu's own code moves
 * it (into the furnace / brewing stand / anvil / chest... if it goes there, else into the main inventory, like any
 * hotbar item), then whatever is left goes back to the appended slot and hotbar slot 1 gets its own item back.
 * (Same as the backpack mod's.)
 */
public final class QuickMoveProxy {
	private QuickMoveProxy() {
	}

	public static ItemStack quickMove(final AbstractContainerMenu menu, final Player player, final int slotIndex, final Operation<ItemStack> original) {
		Slot from = menu.slots.get(slotIndex);
		Inventory inventory = player.getInventory();
		int proxy = -1;
		for (int i = 0; i < menu.slots.size(); i++) {
			Slot slot = menu.slots.get(i);
			if (slot.container == inventory && slot.getContainerSlot() == 0) {
				proxy = i;
				break;
			}
		}
		if (proxy < 0 || proxy == slotIndex || !from.hasItem()) {
			return ItemStack.EMPTY;
		}
		ItemStack lent = inventory.getItem(0);
		inventory.setItem(0, from.getItem());
		try {
			return original.call(menu, player, proxy);
		} finally {
			ItemStack left = inventory.getItem(0);
			inventory.setItem(0, lent);
			from.set(left);
		}
	}
}
