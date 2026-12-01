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
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin implements StoragePanel.Host {
	@Shadow
	protected int topPos;

	@Shadow
	protected int leftPos;

	@Shadow
	protected int imageWidth;

	@Shadow
	protected int imageHeight;

	@Shadow
	@Final
	protected AbstractContainerMenu menu;

	@Unique
	private int backpack$layout = StoragePanel.NONE;

	@Override
	public int backpack$layout() {
		return this.backpack$layout;
	}

	@Override
	public int backpack$windowShiftX() {
		if (this.backpack$layout == StoragePanel.NONE) {
			return 0;
		}
		return this.leftPos - (((Screen) (Object) this).width - this.imageWidth) / 2;
	}

	@Override
	public int backpack$windowShiftY() {
		if (this.backpack$layout == StoragePanel.NONE) {
			return 0;
		}
		return this.topPos - (((Screen) (Object) this).height - this.imageHeight) / 2;
	}

	@Override
	public boolean backpack$panelContains(final double mouseX, final double mouseY, final int xo, final int yo) {
		int[] panel = this.backpack$panel();
		return panel != null && StoragePanel.contains(mouseX, mouseY, xo + panel[0], yo + panel[1]);
	}

	/** Runs inside every screen's init (before the screen adds its own widgets at leftPos/topPos). */
	@Inject(method = "init", at = @At("TAIL"))
	private void backpack$makeRoomForBackpack(final CallbackInfo ci) {
		Screen screen = (Screen) (Object) this;
		this.backpack$layout = StoragePanel.NONE;
		// Survival inventory: move the window down so the backpack panel above it fits and the pair stays centred.
		if (BackpackPanel.isShownOn(screen)) {
			this.topPos += BackpackPanel.SCREEN_SHIFT;
			return;
		}
		if (Backpack.firstStorageMenuSlot(this.menu) < 0) {
			return;
		}
		this.backpack$layout = StoragePanel.choose(screen, this.menu, screen.width, screen.height, this.imageWidth, this.imageHeight);
		if (this.backpack$layout == StoragePanel.RIGHT) {
			this.leftPos = StoragePanel.leftPos(screen.width, this.imageWidth);
		} else {
			this.topPos += BackpackPanel.SCREEN_SHIFT;
		}
	}

	/** Draw the backpack panel and put its slots in it (before slots are drawn and hovered). */
	@Inject(method = "extractContents", at = @At("HEAD"))
	private void backpack$drawStoragePanel(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		int[] panel = this.backpack$panel();
		if (panel == null) {
			return;
		}
		StoragePanel.placeSlots(this.menu, Backpack.firstStorageMenuSlot(this.menu), panel);
		StoragePanel.draw(graphics, this.leftPos + panel[0], this.topPos + panel[1]);
	}

	/** Clicking the backpack panel isn't "outside the window" (which would drop the held item). */
	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void backpack$storagePanelIsInside(final double mx, final double my, final int xo, final int yo, final CallbackInfoReturnable<Boolean> cir) {
		if (this.backpack$panelContains(mx, my, xo, yo)) {
			cir.setReturnValue(false);
		}
	}

	/** Panel position relative to leftPos/topPos, or null when this screen shows no backpack panel. */
	@Unique
	private int[] backpack$panel() {
		if (this.backpack$layout == StoragePanel.NONE || Backpack.firstStorageMenuSlot(this.menu) < 0) {
			return null;
		}
		return StoragePanel.position(this.backpack$layout, this.menu, this.imageWidth, ((Screen) (Object) this).width - this.leftPos);
	}
}
