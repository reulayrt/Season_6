package net.season6.wide_hotbar.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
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
 * The 12 added slots live in the player's Inventory as indices 43..54 (see {@link WideHotbar}): hotbar slots 10-15,
 * then tool slots 1-6.
 *
 * <p>Storage (get/set/remove, size, clear, death drop, ticking) is always on, so items are never lost. What changes
 * behaviour (selecting an added slot, pick block, pickups landing there) only happens for players whose client has
 * the mod. Tool slots only ever receive items in {@code #wide_hotbar:tool_slot}.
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
	private final NonNullList<ItemStack> wide_hotbar$added = NonNullList.withSize(WideHotbar.ADDED_SIZE, ItemStack.EMPTY);

	@Shadow
	public abstract ItemStack getItem(int slot);

	@Shadow
	private boolean hasRemainingSpaceForItem(final ItemStack slotItemStack, final ItemStack newItemStack) {
		throw new AssertionError();
	}

	@Override
	public NonNullList<ItemStack> wide_hotbar$getExtras() {
		return this.wide_hotbar$added;
	}

	@Unique
	private int wide_hotbar$firstEmptyToolSlot() {
		for (int i = WideHotbar.EXTRA_SIZE; i < WideHotbar.ADDED_SIZE; i++) {
			if (this.wide_hotbar$added.get(i).isEmpty()) {
				return WideHotbar.FIRST_EXTRA_INDEX + i;
			}
		}
		return -1;
	}

	// ---- The added slots are hotbar slots and part of the container ----

	@ModifyReturnValue(method = "isHotbarSlot", at = @At("RETURN"))
	private static boolean wide_hotbar$addedIsHotbarSlot(final boolean original, final int slot) {
		return original || WideHotbar.isAdded(slot);
	}

	@ModifyReturnValue(method = "getContainerSize", at = @At("RETURN"))
	private int wide_hotbar$countAdded(final int original) {
		return original + WideHotbar.ADDED_SIZE;
	}

	/** Container API (e.g. Fabric's transfer API): only tools go into tool slots. */
	public boolean canPlaceItem(final int slot, final ItemStack stack) {
		return !WideHotbar.isTool(slot) || stack.isEmpty() || WideHotbar.isToolItem(stack);
	}

	@Inject(method = "getItem", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$getAdded(final int slot, final CallbackInfoReturnable<ItemStack> cir) {
		if (WideHotbar.isAdded(slot)) {
			cir.setReturnValue(this.wide_hotbar$added.get(slot - WideHotbar.FIRST_EXTRA_INDEX));
		}
	}

	@Inject(method = "setItem", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$setAdded(final int slot, final ItemStack stack, final CallbackInfo ci) {
		if (WideHotbar.isAdded(slot)) {
			this.wide_hotbar$added.set(slot - WideHotbar.FIRST_EXTRA_INDEX, stack);
			ci.cancel();
		}
	}

	@Inject(method = "removeItem(II)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$removeFromAdded(final int slot, final int count, final CallbackInfoReturnable<ItemStack> cir) {
		if (WideHotbar.isAdded(slot)) {
			cir.setReturnValue(ContainerHelper.removeItem(this.wide_hotbar$added, slot - WideHotbar.FIRST_EXTRA_INDEX, count));
		}
	}

	@Inject(method = "removeItemNoUpdate", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$takeAdded(final int slot, final CallbackInfoReturnable<ItemStack> cir) {
		if (WideHotbar.isAdded(slot)) {
			int i = slot - WideHotbar.FIRST_EXTRA_INDEX;
			ItemStack stack = this.wide_hotbar$added.get(i);
			this.wide_hotbar$added.set(i, ItemStack.EMPTY);
			cir.setReturnValue(stack);
		}
	}

	/** Reached only when the stack wasn't in the vanilla slots. */
	@Inject(method = "removeItem(Lnet/minecraft/world/item/ItemStack;)V", at = @At("TAIL"))
	private void wide_hotbar$removeStackFromAdded(final ItemStack stack, final CallbackInfo ci) {
		for (int i = 0; i < this.wide_hotbar$added.size(); i++) {
			if (this.wide_hotbar$added.get(i) == stack) {
				this.wide_hotbar$added.set(i, ItemStack.EMPTY);
				return;
			}
		}
	}

	@ModifyReturnValue(method = "isEmpty", at = @At("RETURN"))
	private boolean wide_hotbar$addedEmpty(final boolean original) {
		if (!original) {
			return false;
		}
		for (ItemStack stack : this.wide_hotbar$added) {
			if (!stack.isEmpty()) {
				return false;
			}
		}
		return true;
	}

	@Inject(method = "clearContent", at = @At("TAIL"))
	private void wide_hotbar$clearAdded(final CallbackInfo ci) {
		this.wide_hotbar$added.clear();
	}

	/** Death: the added slots drop like the rest (curse-of-vanishing items were already removed by Player). */
	@Inject(method = "dropAll", at = @At("TAIL"))
	private void wide_hotbar$dropAdded(final CallbackInfo ci) {
		for (int i = 0; i < this.wide_hotbar$added.size(); i++) {
			ItemStack stack = this.wide_hotbar$added.get(i);
			if (!stack.isEmpty()) {
				this.player.drop(stack, true, false);
				this.wide_hotbar$added.set(i, ItemStack.EMPTY);
			}
		}
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void wide_hotbar$tickAdded(final CallbackInfo ci) {
		for (int i = 0; i < this.wide_hotbar$added.size(); i++) {
			ItemStack stack = this.wide_hotbar$added.get(i);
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
	private Object wide_hotbar$getFromAdded(final NonNullList<?> list, final int index, final Operation<Object> original) {
		if (list == this.items && WideHotbar.isAdded(index)) {
			return this.wide_hotbar$added.get(index - WideHotbar.FIRST_EXTRA_INDEX);
		}
		return original.call(list, index);
	}

	@WrapOperation(
		method = {"setSelectedItem", "addAndPickItem", "pickSlot", "add(ILnet/minecraft/world/item/ItemStack;)Z"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/core/NonNullList;set(ILjava/lang/Object;)Ljava/lang/Object;")
	)
	private Object wide_hotbar$setInAdded(final NonNullList<?> list, final int index, final Object value, final Operation<Object> original) {
		if (list == this.items && WideHotbar.isAdded(index)) {
			return this.wide_hotbar$added.set(index - WideHotbar.FIRST_EXTRA_INDEX, (ItemStack) value);
		}
		return original.call(list, index, value);
	}

	// ---- 15-slot behaviour + tool slots, only for players whose client has the mod ----

	/** Pick block: the next empty (else non-enchanted) hotbar slot of the 15, from the selected one. Never a tool slot. */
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
		cir.setReturnValue(WideHotbar.isTool(this.selected) ? 0 : this.selected);
	}

	/** Pickups fill the hotbar first, like vanilla: slots 1-9, then 10-15, then the main inventory. Never tool slots. */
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
			if (this.wide_hotbar$added.get(i).isEmpty()) {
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

	/** A tool that's picked up / given / put back goes into an empty tool slot first. */
	@WrapOperation(
		method = {
			"addResource(Lnet/minecraft/world/item/ItemStack;)I",
			"add(ILnet/minecraft/world/item/ItemStack;)Z",
			"placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;Z)V"
		},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;getFreeSlot()I")
	)
	private int wide_hotbar$toolsToToolSlots(final Inventory inventory, final Operation<Integer> original, @Local(argsOnly = true) final ItemStack stack) {
		if (WideHotbar.enabled(this.player) && WideHotbar.isToolItem(stack)) {
			int toolSlot = this.wide_hotbar$firstEmptyToolSlot();
			if (toolSlot != -1) {
				return toolSlot;
			}
		}
		return original.call(inventory);
	}

	/** Stack onto matching items in hotbar slots 10-15 too. */
	@ModifyReturnValue(method = "getSlotWithRemainingSpace", at = @At("RETURN"))
	private int wide_hotbar$stackOntoExtras(final int original, final ItemStack newItemStack) {
		if (original != -1 || !WideHotbar.enabled(this.player)) {
			return original;
		}
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			if (this.hasRemainingSpaceForItem(this.wide_hotbar$added.get(i), newItemStack)) {
				return WideHotbar.FIRST_EXTRA_INDEX + i;
			}
		}
		return -1;
	}

	/** Pick block finds items in hotbar order (1-15), then the tool slots, then the main inventory. */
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
		for (int index = WideHotbar.FIRST_TOOL_INDEX; index < WideHotbar.END_ADDED_INDEX; index++) {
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
