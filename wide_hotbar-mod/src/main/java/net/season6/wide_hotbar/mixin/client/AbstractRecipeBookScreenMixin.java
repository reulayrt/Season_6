package net.season6.wide_hotbar.mixin.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.season6.wide_hotbar.client.SlotPanels;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractRecipeBookScreen.class)
abstract class AbstractRecipeBookScreenMixin implements SlotPanels.RecipeBookSide {
	/** RecipeBookComponent: the book is 147 wide, 86 left of centre when beside the window, tabs 30 further left. */
	@Unique
	private static final int BOOK_WIDTH = 147;
	@Unique
	private static final int BOOK_OFFSET = 86;
	@Unique
	private static final int TABS = 30;

	@Shadow
	@Final
	private RecipeBookComponent<?> recipeBookComponent;

	@Shadow
	private boolean widthTooNarrow;

	@Override
	public int wide_hotbar$bookLeft() {
		if (!this.recipeBookComponent.isVisible() || this.widthTooNarrow) {
			return Integer.MAX_VALUE;
		}
		return (((Screen) (Object) this).width - BOOK_WIDTH) / 2 - BOOK_OFFSET - TABS;
	}

	@Override
	public boolean wide_hotbar$bookCoversWindow() {
		return this.recipeBookComponent.isVisible() && this.widthTooNarrow;
	}

	/** Clicking one of our panels isn't "outside the window" (which would drop the held item). */
	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$panelsAreInside(final double mx, final double my, final int xo, final int yo, final CallbackInfoReturnable<Boolean> cir) {
		if (this instanceof SlotPanels.Holder holder && SlotPanels.anyContains(holder.wide_hotbar$getPanels(), mx, my, xo, yo)) {
			cir.setReturnValue(false);
		}
	}
}
