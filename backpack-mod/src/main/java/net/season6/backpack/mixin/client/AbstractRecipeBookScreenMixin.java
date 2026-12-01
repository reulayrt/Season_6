package net.season6.backpack.mixin.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.season6.backpack.Backpack;
import net.season6.backpack.client.BackpackPanel;
import net.season6.backpack.client.StoragePanel;

/** Survival inventory, crafting table and furnaces: the backpack panel sits above the window (window moved down). */
@Mixin(AbstractRecipeBookScreen.class)
abstract class AbstractRecipeBookScreenMixin {
	/** The recipe book centres itself on the screen height; pretend the screen is taller so it lines up with the moved window. */
	@ModifyArg(
		method = "init",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/recipebook/RecipeBookComponent;init(IILnet/minecraft/client/Minecraft;Z)V"),
		index = 1
	)
	private int backpack$alignRecipeBook(final int height) {
		return this.backpack$panelAbove() ? height + 2 * BackpackPanel.SCREEN_SHIFT : height;
	}

	/** Clicking the backpack panel's background isn't "outside the window" (which would drop the held item). */
	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void backpack$panelIsInside(final double mx, final double my, final int xo, final int yo, final CallbackInfoReturnable<Boolean> cir) {
		boolean inventoryPanel = BackpackPanel.isShownOn((Screen) (Object) this)
			&& mx >= xo && mx < xo + BackpackPanel.WIDTH
			&& my >= yo - Backpack.PANEL_OFFSET && my < yo;
		if (inventoryPanel || ((StoragePanel.Host) this).backpack$panelContains(mx, my, xo, yo)) {
			cir.setReturnValue(false);
		}
	}

	@Unique
	private boolean backpack$panelAbove() {
		return BackpackPanel.isShownOn((Screen) (Object) this) || ((StoragePanel.Host) this).backpack$layout() == StoragePanel.ABOVE;
	}
}
