package net.season6.capes.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.season6.capes.CapeSlot;

/**
 * Creative "Survival Inventory" tab: the cape slot sits right of the player, across from the offhand slot. Its
 * wrapper is put there every frame: vanilla places wrappers past slot 45 in the item grid's rows, and the backpack mod
 * moves them off screen.
 */
@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeModeInventoryScreenMixin {
	private static final int CREATIVE_X = 127, CREATIVE_Y = 20;

	@Shadow
	private static CreativeModeTab selectedTab;

	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void capes$capeSlot(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
		if (selectedTab.getType() != CreativeModeTab.Type.INVENTORY) return;
		boolean found = false;
		for (Slot slot : ((AbstractContainerScreen<?>) (Object) this).getMenu().slots) {
			if (slot.container instanceof CapeSlot.CapeContainer) {
				((SlotAccessor) slot).capes$setX(CREATIVE_X);
				((SlotAccessor) slot).capes$setY(CREATIVE_Y);
				found = true;
			}
		}
		if (!found) return;
		AbstractContainerScreenAccessor screen = (AbstractContainerScreenAccessor) this;
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, CapeSlot.FRAME, screen.capes$leftPos() + CREATIVE_X - 1, screen.capes$topPos() + CREATIVE_Y - 1, 18, 18);
	}
}
