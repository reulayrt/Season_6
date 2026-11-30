package net.season6.wide_hotbar.mixin.client;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.season6.wide_hotbar.ToolSlot;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.mixin.AbstractContainerMenuAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The creative item tabs' menu: add hotbar slots 10-15 and the tool slots after vanilla's 9 hotbar slots. */
@Mixin(CreativeModeInventoryScreen.ItemPickerMenu.class)
abstract class ItemPickerMenuMixin {
	@Inject(method = "<init>", at = @At("TAIL"))
	private void wide_hotbar$addSlots(final Player player, final CallbackInfo ci) {
		if (!WideHotbar.enabled(player)) {
			return;
		}
		AbstractContainerMenuAccessor menu = (AbstractContainerMenuAccessor) (Object) this;
		Inventory inventory = player.getInventory();
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			menu.wide_hotbar$addSlot(new Slot(inventory, WideHotbar.FIRST_EXTRA_INDEX + i, 195 + 2 + 8 + i * 18, 112));
		}
		for (int i = 0; i < WideHotbar.TOOL_SIZE; i++) {
			menu.wide_hotbar$addSlot(new ToolSlot(inventory, WideHotbar.FIRST_TOOL_INDEX + i, -26, 22 + i * 18));
		}
	}

	/**
	 * Shift-click on a hotbar or tool slot in a creative item tab clears it. Vanilla finds the hotbar as "the last 9
	 * slots", which isn't true any more; use the slot's container instead.
	 */
	@Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$clearHotbarSlot(final Player player, final int slotIndex, final CallbackInfoReturnable<ItemStack> cir) {
		if (!WideHotbar.enabled(player)) {
			return;
		}
		NonNullList<Slot> slots = ((CreativeModeInventoryScreen.ItemPickerMenu) (Object) this).slots;
		if (slotIndex >= 0 && slotIndex < slots.size()) {
			Slot slot = slots.get(slotIndex);
			if (slot.container instanceof Inventory && slot.hasItem()) {
				slot.setByPlayer(ItemStack.EMPTY);
			}
		}
		cir.setReturnValue(ItemStack.EMPTY);
	}
}
