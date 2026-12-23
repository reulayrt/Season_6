package net.season6.capes.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.season6.capes.CapeSlot;

/** The survival inventory: a slot frame for the cape, right of the player, above the offhand slot. */
@Mixin(InventoryScreen.class)
abstract class InventoryScreenMixin {
	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void capes$capeSlotFrame(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
		AbstractContainerScreenAccessor screen = (AbstractContainerScreenAccessor) this;
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, CapeSlot.FRAME, screen.capes$leftPos() + CapeSlot.X - 1, screen.capes$topPos() + CapeSlot.Y - 1, 18, 18);
	}
}
