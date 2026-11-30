package net.season6.backpack.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.season6.backpack.Backpack;
import net.season6.backpack.BackpackNetworking;

@Mixin(InventoryMenu.class)
abstract class InventoryMenuMixin {
	/** Append the 27 backpack slots after vanilla's 46, laid out in the panel above the inventory window. */
	@Inject(method = "<init>", at = @At("TAIL"))
	private void backpack$addBackpackSlots(final Inventory inventory, final boolean active, final Player owner, final CallbackInfo ci) {
		if (!BackpackNetworking.shouldAddSlots(owner)) {
			return;
		}
		AbstractContainerMenuAccessor menu = (AbstractContainerMenuAccessor) this;
		var container = Backpack.get(owner);
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				menu.backpack$addSlot(new Slot(container, col + row * 9, Backpack.SLOT_X + col * 18, Backpack.SLOT_Y + row * 18));
			}
		}
	}

	/**
	 * Shift-click with the backpack panel:
	 * backpack -> inventory/hotbar, inventory/hotbar -> backpack (armor and shields still equip first,
	 * and if the backpack is full the vanilla inventory<->hotbar move happens instead).
	 */
	@Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
	private void backpack$quickMoveWithBackpack(final Player player, final int slotIndex, final CallbackInfoReturnable<ItemStack> cir) {
		InventoryMenu self = (InventoryMenu) (Object) this;
		// The creative inventory screen syncs slots one by one and can't reach the backpack slots: keep vanilla there.
		if (!Backpack.menuHasBackpack(self) || player.hasInfiniteMaterials()) {
			return;
		}
		Slot slot = self.slots.get(slotIndex);
		if (!slot.hasItem()) {
			return;
		}
		AbstractContainerMenuAccessor menu = (AbstractContainerMenuAccessor) this;
		ItemStack stack = slot.getItem();
		ItemStack clicked = stack.copy();

		if (slotIndex >= Backpack.FIRST_MENU_SLOT && slotIndex < Backpack.END_MENU_SLOT) {
			if (!menu.backpack$moveItemStackTo(stack, InventoryMenu.INV_SLOT_START, InventoryMenu.USE_ROW_SLOT_END, true)) {
				cir.setReturnValue(ItemStack.EMPTY);
				return;
			}
		} else if (slotIndex >= InventoryMenu.INV_SLOT_START && slotIndex < InventoryMenu.USE_ROW_SLOT_END) {
			EquipmentSlot equipmentSlot = player.getEquipmentSlotForItem(clicked);
			if (equipmentSlot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && !self.slots.get(8 - equipmentSlot.getIndex()).hasItem()) {
				return;
			}
			if (equipmentSlot == EquipmentSlot.OFFHAND && !self.slots.get(InventoryMenu.SHIELD_SLOT).hasItem()) {
				return;
			}
			if (!menu.backpack$moveItemStackTo(stack, Backpack.FIRST_MENU_SLOT, Backpack.END_MENU_SLOT, false)) {
				return; // backpack full: vanilla behaviour
			}
		} else {
			return;
		}

		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY, clicked);
		} else {
			slot.setChanged();
		}
		if (stack.getCount() == clicked.getCount()) {
			cir.setReturnValue(ItemStack.EMPTY);
			return;
		}
		slot.onTake(player, stack);
		cir.setReturnValue(clicked);
	}
}
