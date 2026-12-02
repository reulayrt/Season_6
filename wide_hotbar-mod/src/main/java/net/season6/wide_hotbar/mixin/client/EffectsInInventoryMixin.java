package net.season6.wide_hotbar.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Collection;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import net.minecraft.world.effect.MobEffectInstance;
import net.season6.wide_hotbar.client.EffectColumn;
import net.season6.wide_hotbar.client.SlotPanels;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The status effect list of the inventory and creative screens (the only users of EffectsInInventory): placed by
 * {@link EffectColumn} so it never runs into the hotbar panel and shows at least 6 effects readable. PuzzlesLib also
 * wraps the {@code extractEffects} call; both wrappers chain.
 */
@Mixin(EffectsInInventory.class)
abstract class EffectsInInventoryMixin {
	@Shadow
	@Final
	private AbstractContainerScreen<?> screen;

	/** Top of the first effect box while {@code extractEffects} runs, else MIN_VALUE (= vanilla's topPos). */
	@Unique
	private int wide_hotbar$top = Integer.MIN_VALUE;

	@WrapOperation(
		method = "extractRenderState",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/inventory/EffectsInInventory;extractEffects(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ljava/util/Collection;IIIII)V"
		)
	)
	private void wide_hotbar$placeEffects(
		final EffectsInInventory self, final GuiGraphicsExtractor graphics, final Collection<MobEffectInstance> effects,
		final int x, final int spacing, final int mouseX, final int mouseY, final int maxWidth, final Operation<Void> original
	) {
		AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) this.screen;
		EffectColumn.Placement placement = EffectColumn.place(this.screen.height, accessor.wide_hotbar$topPos(),
			accessor.wide_hotbar$imageWidth(), ((SlotPanels.Holder) this.screen).wide_hotbar$getPanels(), effects.size());
		this.wide_hotbar$top = placement.top();
		try {
			original.call(self, graphics, effects, x, placement.step(), mouseX, mouseY, maxWidth);
		} finally {
			this.wide_hotbar$top = Integer.MIN_VALUE;
		}
	}

	@ModifyExpressionValue(
		method = "extractEffects",
		at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;topPos:I")
	)
	private int wide_hotbar$firstBoxY(final int topPos) {
		return this.wide_hotbar$top == Integer.MIN_VALUE ? topPos : this.wide_hotbar$top;
	}
}
