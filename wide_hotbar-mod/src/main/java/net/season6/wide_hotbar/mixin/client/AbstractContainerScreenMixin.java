package net.season6.wide_hotbar.mixin.client;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.client.WideHotbarClient;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin {
	@Shadow
	@Final
	protected AbstractContainerMenu menu;

	@Shadow
	protected @Nullable Slot hoveredSlot;

	@Shadow
	protected abstract void slotClicked(@Nullable Slot slot, int slotId, int buttonNum, ContainerInput containerInput);

	/** Hotbar keys 10-15 over a slot swap it with that hotbar slot, like 1-9 do (in every container screen). */
	@Inject(method = "checkHotbarKeyPressed", at = @At("RETURN"), cancellable = true)
	private void wide_hotbar$extraHotbarKeys(final KeyEvent event, final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() || !WideHotbarClient.enabled() || !this.menu.getCarried().isEmpty() || this.hoveredSlot == null) {
			return;
		}
		for (int i = 0; i < WideHotbarClient.EXTRA_KEYS.length; i++) {
			if (WideHotbarClient.EXTRA_KEYS[i].matches(event)) {
				this.slotClicked(this.hoveredSlot, this.hoveredSlot.index, WideHotbar.FIRST_EXTRA_INDEX + i, ContainerInput.SWAP);
				cir.setReturnValue(true);
				return;
			}
		}
	}
}
