package net.season6.backpack.mixin.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.season6.backpack.client.BackpackPanel;

@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin {
	@Shadow
	protected int topPos;

	/** Move the inventory window down so the backpack panel above it fits and the pair stays centred. */
	@Inject(method = "init", at = @At("TAIL"))
	private void backpack$makeRoomForBackpack(final CallbackInfo ci) {
		if (BackpackPanel.isShownOn((Screen) (Object) this)) {
			this.topPos += BackpackPanel.SCREEN_SHIFT;
		}
	}
}
