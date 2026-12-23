package net.season6.capes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.season6.capes.CapeItem;
import net.season6.capes.CapeSlot;

/**
 * Shift-click with the cape slot: a cape from anywhere in the inventory (backpack and extra hotbar slots too) goes into
 * an empty cape slot first, like armor; out of the cape slot it goes to the inventory. Priority 900 so it comes before
 * the backpack's own shift-click (default priority), which would otherwise put the cape into the backpack.
 */
@Mixin(value = InventoryMenu.class, priority = 900)
abstract class InventoryMenuQuickMoveMixin {
	@Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
	private void capes$quickMove(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
		InventoryMenu self = (InventoryMenu) (Object) this;
		int cape = CapeSlot.slotIndex(self);
		if (cape < 0 || index < 0 || index >= self.slots.size()) return;
		Slot slot = self.slots.get(index);
		if (!slot.hasItem()) return;
		ItemStack stack = slot.getItem();
		if (index == cape) {
			ItemStack clicked = stack.copy();
			if (!((AbstractContainerMenuAccessor) this).capes$moveItemStackTo(stack, InventoryMenu.INV_SLOT_START, InventoryMenu.USE_ROW_SLOT_END, false)) {
				cir.setReturnValue(ItemStack.EMPTY);
				return;
			}
			slot.setByPlayer(ItemStack.EMPTY, clicked);
			cir.setReturnValue(ItemStack.EMPTY);
		} else if (stack.getItem() instanceof CapeItem && index >= InventoryMenu.INV_SLOT_START && !self.slots.get(cape).hasItem()) {
			ItemStack clicked = stack.copy();
			self.slots.get(cape).setByPlayer(stack.split(1));
			if (stack.isEmpty()) {
				slot.setByPlayer(ItemStack.EMPTY, clicked);
			} else {
				slot.setChanged();
			}
			cir.setReturnValue(ItemStack.EMPTY);
		}
	}
}
