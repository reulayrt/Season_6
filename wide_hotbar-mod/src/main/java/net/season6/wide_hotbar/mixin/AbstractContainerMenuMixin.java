package net.season6.wide_hotbar.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.season6.wide_hotbar.ExtraMenuHolder;
import net.season6.wide_hotbar.QuickMoveProxy;
import net.season6.wide_hotbar.ToolSlot;
import net.season6.wide_hotbar.WideHotbar;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Priority 1100: our storage-menu slots go after the backpack's (default priority) on client and server alike. */
@Mixin(value = AbstractContainerMenu.class, priority = 1100)
abstract class AbstractContainerMenuMixin implements ExtraMenuHolder {
	@Unique
	private int wide_hotbar$firstExtraSlot = -1;

	@Unique
	private boolean wide_hotbar$otherMenu = false;

	@Shadow
	protected abstract Slot addSlot(Slot slot);

	@Override
	public int wide_hotbar$getFirstExtraSlot() {
		return this.wide_hotbar$firstExtraSlot;
	}

	@Override
	public void wide_hotbar$setFirstExtraSlot(final int slot) {
		this.wide_hotbar$firstExtraSlot = slot;
	}

	@Override
	public boolean wide_hotbar$isOtherMenu() {
		return this.wide_hotbar$otherMenu;
	}

	/**
	 * Every menu that shows the player inventory (see {@link WideHotbar#addsInventoryLast}) gets hotbar slots 10-15 and
	 * the tool slots after the player inventory (and the backpack).
	 */
	@Inject(method = "addStandardInventorySlots", at = @At("RETURN"))
	private void wide_hotbar$addMenuSlots(final Container container, final int left, final int top, final CallbackInfo ci) {
		if (WideHotbar.addsInventoryLast((AbstractContainerMenu) (Object) this) && container instanceof Inventory inventory) {
			this.wide_hotbar$appendSlots(inventory.player);
		}
	}

	@Override
	public void wide_hotbar$appendSlots(final Player player) {
		if (this.wide_hotbar$firstExtraSlot >= 0 || !WideHotbar.enabled(player)) {
			return;
		}
		Inventory inventory = player.getInventory();
		this.wide_hotbar$firstExtraSlot = this.slots.size();
		this.wide_hotbar$otherMenu = true;
		// Real positions are set by the screen.
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			this.addSlot(new Slot(inventory, WideHotbar.FIRST_EXTRA_INDEX + i, -2000, -2000));
		}
		for (int i = 0; i < WideHotbar.TOOL_SIZE; i++) {
			this.addSlot(new ToolSlot(inventory, WideHotbar.FIRST_TOOL_INDEX + i, -2000, -2000));
		}
	}

	/**
	 * Shift-click from one of our slots in a chest, furnace, villager... screen: moved by the menu's own rules, as if it
	 * were in the hotbar ({@link QuickMoveProxy}). The player's own inventory has its own shift-click code.
	 */
	@WrapOperation(
		method = "doClick",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;quickMoveStack(Lnet/minecraft/world/entity/player/Player;I)Lnet/minecraft/world/item/ItemStack;"
		)
	)
	private ItemStack wide_hotbar$quickMoveFromAddedSlot(
		final AbstractContainerMenu menu, final Player player, final int slotIndex, final Operation<ItemStack> original
	) {
		if (WideHotbar.isOtherMenu(menu) && WideHotbar.isAddedMenuSlot(menu, slotIndex)) {
			return QuickMoveProxy.quickMove(menu, player, slotIndex, original);
		}
		return original.call(menu, player, slotIndex);
	}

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
