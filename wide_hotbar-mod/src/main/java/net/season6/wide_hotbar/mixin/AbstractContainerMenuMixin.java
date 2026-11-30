package net.season6.wide_hotbar.mixin;

import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.season6.wide_hotbar.WideHotbar;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
abstract class AbstractContainerMenuMixin {
	@Shadow
	@Final
	public NonNullList<Slot> slots;

	/**
	 * Hotbar keys for slots 10-15 and the tool slots over a slot in any container: vanilla only accepts buttons 0..8 and
	 * 40 (offhand) for a swap, so do the same swap with the added slot's inventory index (copy of vanilla's SWAP
	 * branch). A tool slot never receives a non-tool.
	 */
	@Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$swapWithExtraSlot(
		final int slotIndex, final int buttonNum, final ContainerInput containerInput, final Player player, final CallbackInfo ci
	) {
		if (containerInput != ContainerInput.SWAP || !WideHotbar.isAdded(buttonNum) || !WideHotbar.enabled(player)) {
			return;
		}
		ci.cancel();
		if (slotIndex < 0 || slotIndex >= this.slots.size()) {
			return;
		}
		Inventory inventory = player.getInventory();
		ItemStack source = inventory.getItem(buttonNum);
		Slot target = this.slots.get(slotIndex);
		ItemStack targetItemStack = target.getItem();
		if (source.isEmpty() && targetItemStack.isEmpty()) {
			return;
		}
		if (WideHotbar.isTool(buttonNum) && !targetItemStack.isEmpty() && !WideHotbar.isToolItem(targetItemStack)) {
			return;
		}
		if (source.isEmpty()) {
			if (target.mayPickup(player)) {
				inventory.setItem(buttonNum, targetItemStack);
				((SlotAccessor) target).wide_hotbar$onSwapCraft(targetItemStack.getCount());
				target.setByPlayer(ItemStack.EMPTY);
				target.onTake(player, targetItemStack);
			}
		} else if (targetItemStack.isEmpty()) {
			if (target.mayPlace(source)) {
				int maxStackSize = target.getMaxStackSize(source);
				if (source.getCount() > maxStackSize) {
					target.setByPlayer(source.split(maxStackSize));
				} else {
					inventory.setItem(buttonNum, ItemStack.EMPTY);
					target.setByPlayer(source);
				}
			}
		} else if (target.mayPickup(player) && target.mayPlace(source)) {
			int maxStackSize = target.getMaxStackSize(source);
			if (source.getCount() > maxStackSize) {
				target.setByPlayer(source.split(maxStackSize));
				target.onTake(player, targetItemStack);
				if (!inventory.add(targetItemStack)) {
					player.drop(targetItemStack, true);
				}
			} else {
				inventory.setItem(buttonNum, targetItemStack);
				target.setByPlayer(source);
				target.onTake(player, targetItemStack);
			}
		}
	}
}
