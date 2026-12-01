package net.season6.backpack.mixin.client;

import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.DispenserScreen;
import net.minecraft.client.gui.screens.inventory.HopperScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.season6.backpack.client.StoragePanel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * These screens draw their window texture at the screen centre instead of at leftPos; follow leftPos when the window
 * was moved left to make room for the backpack panel. (Their panel is always on the right, so the window never moves
 * down.)
 */
@Mixin({ContainerScreen.class, ShulkerBoxScreen.class, HopperScreen.class, DispenserScreen.class})
abstract class StorageScreenBackgroundMixin {
	@ModifyArg(
		method = "extractBackground",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"
		),
		index = 2
	)
	private int backpack$followLeftPos(final int x) {
		return x + ((StoragePanel.Host) this).backpack$windowShiftX();
	}
}
