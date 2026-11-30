package net.season6.wide_hotbar.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import net.season6.wide_hotbar.client.WideHotbarClient;
import net.season6.wide_hotbar.client.WideHotbarHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The contextual bar (XP / jump / locator) is narrower with the tool row; Fabric's HUD API only wraps its foreground. */
@Mixin(Hud.class)
abstract class HudMixin {
	@WrapOperation(
		method = "extractHotbarAndDecorations",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"
		)
	)
	private void wide_hotbar$barBackground(final ContextualBar bar, final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker, final Operation<Void> original) {
		if (!WideHotbarClient.enabled() || !WideHotbarHud.extractBarBackground(bar, graphics)) {
			original.call(bar, graphics, deltaTracker);
		}
	}

	@WrapOperation(
		method = "extractHotbarAndDecorations",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"
		)
	)
	private void wide_hotbar$barForeground(final ContextualBar bar, final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker, final Operation<Void> original) {
		if (!WideHotbarClient.enabled() || !WideHotbarHud.extractBarForeground(bar, graphics, deltaTracker)) {
			original.call(bar, graphics, deltaTracker);
		}
	}
}
