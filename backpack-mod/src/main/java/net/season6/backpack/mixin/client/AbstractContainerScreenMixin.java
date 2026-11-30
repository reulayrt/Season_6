package net.season6.backpack.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.season6.backpack.Backpack;
import net.season6.backpack.client.BackpackPanel;
import net.season6.backpack.client.StoragePanel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin implements StoragePanel.Shifted {
	@Shadow
	protected int topPos;

	@Shadow
	protected int leftPos;

	@Shadow
	protected int imageWidth;

	@Shadow
	@Final
	protected AbstractContainerMenu menu;

	@Override
	public int backpack$windowShift() {
		if (Backpack.firstStorageMenuSlot(this.menu) < 0) {
			return 0;
		}
		return this.leftPos - (((Screen) (Object) this).width - this.imageWidth) / 2;
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void backpack$makeRoomForBackpack(final CallbackInfo ci) {
		// Survival inventory: move the window down so the backpack panel above it fits and the pair stays centred.
		if (BackpackPanel.isShownOn((Screen) (Object) this)) {
			this.topPos += BackpackPanel.SCREEN_SHIFT;
		}
		// Storage screens: move the window left to make room for the panel on its right.
		if (Backpack.firstStorageMenuSlot(this.menu) >= 0) {
			this.leftPos = StoragePanel.leftPos(((Screen) (Object) this).width, this.imageWidth);
		}
	}

	/** Storage screens: draw the backpack panel and put its slots in it (before slots are drawn and hovered). */
	@Inject(method = "extractContents", at = @At("HEAD"))
	private void backpack$drawStoragePanel(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		int first = Backpack.firstStorageMenuSlot(this.menu);
		int hotbarY = StoragePanel.hotbarY(this.menu);
		if (first < 0 || hotbarY < 0) {
			return;
		}
		int[] panel = StoragePanel.position(this.imageWidth, hotbarY);
		StoragePanel.placeSlots(this.menu, first, panel);
		StoragePanel.draw(graphics, this.leftPos + panel[0], this.topPos + panel[1]);
	}

	/** Clicking the storage backpack panel isn't "outside the window" (which would drop the held item). */
	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void backpack$storagePanelIsInside(final double mx, final double my, final int xo, final int yo, final CallbackInfoReturnable<Boolean> cir) {
		int first = Backpack.firstStorageMenuSlot(this.menu);
		int hotbarY = StoragePanel.hotbarY(this.menu);
		if (first < 0 || hotbarY < 0) {
			return;
		}
		int[] panel = StoragePanel.position(this.imageWidth, hotbarY);
		if (StoragePanel.contains(mx, my, xo + panel[0], yo + panel[1])) {
			cir.setReturnValue(false);
		}
	}
}
