package net.season6.wide_hotbar.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.NonNullList;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.season6.wide_hotbar.ExtraSlotsHolder;
import net.season6.wide_hotbar.WideHotbar;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The 6 extra hotbar slots live in the player's Inventory as indices 43..48 (see {@link WideHotbar}).
 *
 * <p>Storage (get/set/remove, size, clear, death drop, ticking) is always on, so items are never lost. What
 * changes behaviour (selecting an extra slot, pick block, pickups landing there) only happens for players whose
 * client has the mod.
 */
@Mixin(Inventory.class)
abstract class InventoryMixin implements ExtraSlotsHolder {
	@Shadow
	@Final
	private NonNullList<ItemStack> items;

	@Shadow
	private int selected;

	@Shadow
	@Final
	public Player player;

	@Unique
	private final NonNullList<ItemStack> wide_hotbar$extras = NonNullList.withSize(WideHotbar.EXTRA_SIZE, ItemStack.EMPTY);

	@Shadow
	public abstract ItemStack getItem(int slot);

	@Shadow
	private boolean hasRemainingSpaceForItem(final ItemStack slotItemStack, final ItemStack newItemStack) {
		throw new AssertionError();
	}

	@Override
	public NonNullList<ItemStack> wide_hotbar$getExtras() {
		return this.wide_hotbar$extras;
	}

	// ---- The extra slots are hotbar slots and part of the container ----

	@ModifyReturnValue(method = "isHotbarSlot", at = @At("RETURN"))
	private static boolean wide_hotbar$extraIsHotbarSlot(final boolean original, final int slot) {
		return original || WideHotbar.isExtra(slot);
	}

	@ModifyReturnValue(method = "getContainerSize", at = @At("RETURN"))
	private int wide_hotbar$countExtras(final int original) {
		return original + WideHotbar.EXTRA_SIZE;
	}

	@Inject(method = "getItem", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$getExtra(final int slot, final CallbackInfoReturnable<ItemStack> cir) {
		if (WideHotbar.isExtra(slot)) {
			cir.setReturnValue(this.wide_hotbar$extras.get(slot - WideHotbar.FIRST_EXTRA_INDEX));
		}
	}

	@Inject(method = "setItem", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$setExtra(final int slot, final ItemStack stack, final CallbackInfo ci) {
		if (WideHotbar.isExtra(slot)) {
			this.wide_hotbar$extras.set(slot - WideHotbar.FIRST_EXTRA_INDEX, stack);
			ci.cancel();
		}
	}

	@Inject(method = "removeItem(II)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$removeFromExtra(final int slot, final int count, final CallbackInfoReturnable<ItemStack> cir) {
		if (WideHotbar.isExtra(slot)) {
			cir.setReturnValue(ContainerHelper.removeItem(this.wide_hotbar$extras, slot - WideHotbar.FIRST_EXTRA_INDEX, count));
		}
	}

	@Inject(method = "removeItemNoUpdate", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$takeExtra(final int slot, final CallbackInfoReturnable<ItemStack> cir) {
		if (WideHotbar.isExtra(slot)) {
			int i = slot - WideHotbar.FIRST_EXTRA_INDEX;
			ItemStack stack = this.wide_hotbar$extras.get(i);
			this.wide_hotbar$extras.set(i, ItemStack.EMPTY);
			cir.setReturnValue(stack);
		}
	}

	/** Reached only when the stack wasn't in the vanilla slots. */
	@Inject(method = "removeItem(Lnet/minecraft/world/item/ItemStack;)V", at = @At("TAIL"))
	private void wide_hotbar$removeStackFromExtras(final ItemStack stack, final CallbackInfo ci) {
		for (int i = 0; i < this.wide_hotbar$extras.size(); i++) {
			if (this.wide_hotbar$extras.get(i) == stack) {
				this.wide_hotbar$extras.set(i, ItemStack.EMPTY);
				return;
			}
		}
	}

	@ModifyReturnValue(method = "isEmpty", at = @At("RETURN"))
	private boolean wide_hotbar$extrasEmpty(final boolean original) {
		if (!original) {
			return false;
		}
		for (ItemStack stack : this.wide_hotbar$extras) {
			if (!stack.isEmpty()) {
				return false;
			}
		}
		return true;
	}

	@Inject(method = "clearContent", at = @At("TAIL"))
	private void wide_hotbar$clearExtras(final CallbackInfo ci) {
		this.wide_hotbar$extras.clear();
	}

	/** Death: the extra slots drop like the rest (curse-of-vanishing items were already removed by Player). */
	@Inject(method = "dropAll", at = @At("TAIL"))
	private void wide_hotbar$dropExtras(final CallbackInfo ci) {
		for (int i = 0; i < this.wide_hotbar$extras.size(); i++) {
			ItemStack stack = this.wide_hotbar$extras.get(i);
			if (!stack.isEmpty()) {
				this.player.drop(stack, true, false);
				this.wide_hotbar$extras.set(i, ItemStack.EMPTY);
			}
		}
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void wide_hotbar$tickExtras(final CallbackInfo ci) {
		for (int i = 0; i < this.wide_hotbar$extras.size(); i++) {
			ItemStack stack = this.wide_hotbar$extras.get(i);
			if (!stack.isEmpty()) {
				boolean held = WideHotbar.FIRST_EXTRA_INDEX + i == this.selected;
				stack.inventoryTick(this.player.level(), this.player, held ? EquipmentSlot.MAINHAND : null);
			}
		}
	}

	// ---- Vanilla code that indexes `items` with the selected / picked slot directly ----

	@WrapOperation(
		method = {"getSelectedItem", "addAndPickItem", "pickSlot", "add(ILnet/minecraft/world/item/ItemStack;)Z"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/core/NonNullList;get(I)Ljava/lang/Object;")
	)
	private Object wide_hotbar$getFromExtras(final NonNullList<?> list, final int index, final Operation<Object> original) {
		if (list == this.items && WideHotbar.isExtra(index)) {
			return this.wide_hotbar$extras.get(index - WideHotbar.FIRST_EXTRA_INDEX);
		}
		return original.call(list, index);
	}

	@WrapOperation(
		method = {"setSelectedItem", "addAndPickItem", "pickSlot", "add(ILnet/minecraft/world/item/ItemStack;)Z"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/core/NonNullList;set(ILjava/lang/Object;)Ljava/lang/Object;")
	)
	private Object wide_hotbar$setInExtras(final NonNullList<?> list, final int index, final Object value, final Operation<Object> original) {
		if (list == this.items && WideHotbar.isExtra(index)) {
			return this.wide_hotbar$extras.set(index - WideHotbar.FIRST_EXTRA_INDEX, (ItemStack) value);
		}
		return original.call(list, index, value);
	}

	// ---- 15-slot behaviour, only for players whose client has the mod ----

	/** Pick block: the next empty (else non-enchanted) hotbar slot, searching all 15 from the selected one. */
	@Inject(method = "getSuitableHotbarSlot", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$suitableSlotOf15(final CallbackInfoReturnable<Integer> cir) {
		if (!WideHotbar.enabled(this.player)) {
			return;
		}
		int start = WideHotbar.toPosition(this.selected);
		for (int k = 0; k < WideHotbar.SIZE; k++) {
			int index = WideHotbar.toIndex((start + k) % WideHotbar.SIZE);
			if (this.getItem(index).isEmpty()) {
				cir.setReturnValue(index);
				return;
			}
		}
		for (int k = 0; k < WideHotbar.SIZE; k++) {
			int index = WideHotbar.toIndex((start + k) % WideHotbar.SIZE);
			if (!this.getItem(index).isEnchanted()) {
				cir.setReturnValue(index);
				return;
			}
		}
		cir.setReturnValue(this.selected);
	}

	/** Pickups fill the hotbar first, like vanilla: slots 1-9, then 10-15, then the main inventory. */
	@Inject(method = "getFreeSlot", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$freeSlotOf15(final CallbackInfoReturnable<Integer> cir) {
		if (!WideHotbar.enabled(this.player)) {
			return;
		}
		for (int i = 0; i < WideHotbar.VANILLA_SIZE; i++) {
			if (this.items.get(i).isEmpty()) {
				cir.setReturnValue(i);
				return;
			}
		}
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			if (this.wide_hotbar$extras.get(i).isEmpty()) {
				cir.setReturnValue(WideHotbar.FIRST_EXTRA_INDEX + i);
				return;
			}
		}
		for (int i = WideHotbar.VANILLA_SIZE; i < this.items.size(); i++) {
			if (this.items.get(i).isEmpty()) {
				cir.setReturnValue(i);
				return;
			}
		}
		cir.setReturnValue(-1);
	}

	/** Stack onto matching items in the extra slots too. */
	@ModifyReturnValue(method = "getSlotWithRemainingSpace", at = @At("RETURN"))
	private int wide_hotbar$stackOntoExtras(final int original, final ItemStack newItemStack) {
		if (original != -1 || !WideHotbar.enabled(this.player)) {
			return original;
		}
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			if (this.hasRemainingSpaceForItem(this.wide_hotbar$extras.get(i), newItemStack)) {
				return WideHotbar.FIRST_EXTRA_INDEX + i;
			}
		}
		return -1;
	}

	/** Pick block finds items in hotbar order: slots 1-9, 10-15, then the main inventory. */
	@Inject(method = "findSlotMatchingItem", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$findInHotbarFirst(final ItemStack itemStack, final CallbackInfoReturnable<Integer> cir) {
		if (!WideHotbar.enabled(this.player)) {
			return;
		}
		for (int position = 0; position < WideHotbar.SIZE; position++) {
			int index = WideHotbar.toIndex(position);
			ItemStack stack = this.getItem(index);
			if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(itemStack, stack)) {
				cir.setReturnValue(index);
				return;
			}
		}
		for (int i = WideHotbar.VANILLA_SIZE; i < this.items.size(); i++) {
			ItemStack stack = this.items.get(i);
			if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(itemStack, stack)) {
				cir.setReturnValue(i);
				return;
			}
		}
		cir.setReturnValue(-1);
	}
}
