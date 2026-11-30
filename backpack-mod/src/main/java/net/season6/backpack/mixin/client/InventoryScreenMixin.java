package net.season6.backpack.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.season6.backpack.Backpack;
import net.season6.backpack.client.BackpackPanel;

@Mixin(InventoryScreen.class)
abstract class InventoryScreenMixin extends AbstractRecipeBookScreen<InventoryMenu> {
	private InventoryScreenMixin(final InventoryMenu menu, final RecipeBookComponent<?> recipeBook, final Inventory inventory, final Component title) {
		super(menu, recipeBook, inventory, title);
	}

	/** Draw the backpack panel: a chest-style box with 3 rows of slots, sitting on top of the inventory window. */
	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void backpack$drawBackpackPanel(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		if (!BackpackPanel.isShownOn(this)) {
			return;
		}
		int x = this.leftPos;
		int y = this.topPos - Backpack.PANEL_OFFSET;
		graphics.blit(RenderPipelines.GUI_TEXTURED, BackpackPanel.CHEST_TEXTURE, x, y, 0.0F, 0.0F, BackpackPanel.WIDTH, BackpackPanel.TOP_HEIGHT, 256, 256);
		graphics.blit(
			RenderPipelines.GUI_TEXTURED,
			BackpackPanel.CHEST_TEXTURE,
			x,
			y + BackpackPanel.TOP_HEIGHT,
			0.0F,
			BackpackPanel.BORDER_V,
			BackpackPanel.WIDTH,
			BackpackPanel.BORDER_HEIGHT,
			256,
			256
		);
	}

	@Inject(method = "extractLabels", at = @At("TAIL"))
	private void backpack$drawBackpackLabel(final GuiGraphicsExtractor graphics, final int xm, final int ym, final CallbackInfo ci) {
		if (BackpackPanel.isShownOn(this)) {
			graphics.text(this.font, Backpack.TITLE, 8, -Backpack.PANEL_OFFSET + 6, -12566464, false);
		}
	}

	/** Vanilla places the recipe book button relative to the screen centre; keep it on the (moved) window. */
	@Inject(method = "getRecipeBookButtonPosition", at = @At("RETURN"), cancellable = true)
	private void backpack$moveRecipeButton(final CallbackInfoReturnable<ScreenPosition> cir) {
		if (BackpackPanel.isShownOn(this)) {
			cir.setReturnValue(new ScreenPosition(this.leftPos + 104, this.topPos + 61));
		}
	}
}
