package net.season6.wide_hotbar.mixin.client;

import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.season6.wide_hotbar.client.HotbarWing;
import net.season6.wide_hotbar.client.WingHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractRecipeBookScreen.class)
abstract class AbstractRecipeBookScreenMixin {
	/** Clicking the slots 10-15 panel isn't "outside the window" (which would drop the held item). */
	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$wingIsInside(final double mx, final double my, final int xo, final int yo, final CallbackInfoReturnable<Boolean> cir) {
		if (this instanceof WingHolder holder) {
			HotbarWing.Layout wing = holder.wide_hotbar$getWing();
			if (wing != null && wing.contains(mx, my, xo, yo)) {
				cir.setReturnValue(false);
			}
		}
	}
}
