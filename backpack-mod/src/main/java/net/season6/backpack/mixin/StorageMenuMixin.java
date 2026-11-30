package net.season6.backpack.mixin;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.season6.backpack.Backpack;
import net.season6.backpack.BackpackMenu;
import net.season6.backpack.BackpackNetworking;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Storage menus (see {@link Backpack#isStorageMenu}) get the 27 backpack slots right after the player inventory, so
 * the backpack can be used while a chest is open. Every one of these menus adds the player inventory last, so the
 * slots go at the end; wide_hotbar (priority 1100) adds its slots after these on both sides.
 */
@Mixin(AbstractContainerMenu.class)
abstract class StorageMenuMixin implements BackpackMenu {
	@Unique
	private int backpack$firstSlot = -1;

	@Shadow
	protected abstract Slot addSlot(Slot slot);

	@Override
	public int backpack$getFirstSlot() {
		return this.backpack$firstSlot;
	}

	@Inject(method = "addStandardInventorySlots", at = @At("RETURN"))
	private void backpack$addBackpackSlots(final Container container, final int left, final int top, final CallbackInfo ci) {
		AbstractContainerMenu self = (AbstractContainerMenu) (Object) this;
		if (!Backpack.isStorageMenu(self) || !(container instanceof Inventory inventory)) {
			return;
		}
		Player player = inventory.player;
		if (!BackpackNetworking.shouldAddSlots(player)) {
			return;
		}
		// The /backpack window is a chest showing the backpack itself: no second copy beside it.
		boolean ownBackpack = player.level().isClientSide()
			? Backpack.openingOwnBackpackScreen
			: self instanceof ChestMenu chest && chest.getContainer() == Backpack.get(player);
		if (ownBackpack) {
			return;
		}
		this.backpack$firstSlot = self.slots.size();
		var backpack = Backpack.get(player);
		for (int i = 0; i < Backpack.SIZE; i++) {
			// Real positions are set by the screen (the panel sits right of the window).
			this.addSlot(new Slot(backpack, i, -2000, -2000));
		}
	}
}
