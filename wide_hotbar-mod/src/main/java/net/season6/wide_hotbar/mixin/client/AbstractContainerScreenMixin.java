package net.season6.wide_hotbar.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.season6.wide_hotbar.ToolSlot;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.client.WideHotbarClient;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin {
	@Unique
	private static final Component EMPTY_TOOL_SLOT = Component.translatable("wide_hotbar.tool_slot.empty");

	@Shadow
	@Final
	protected AbstractContainerMenu menu;

	@Shadow
	protected @Nullable Slot hoveredSlot;

	@Shadow
	protected abstract void slotClicked(@Nullable Slot slot, int slotId, int buttonNum, ContainerInput containerInput);

	/** Hotbar 10-15 and tool slot keys over a slot swap it with that slot, like 1-9 do (in every container screen). */
	@Inject(method = "checkHotbarKeyPressed", at = @At("RETURN"), cancellable = true)
	private void wide_hotbar$addedSlotKeys(final KeyEvent event, final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() || !WideHotbarClient.enabled() || !this.menu.getCarried().isEmpty() || this.hoveredSlot == null) {
			return;
		}
		for (int i = 0; i < WideHotbar.ADDED_SIZE; i++) {
			if (WideHotbarClient.key(i).matches(event)) {
				this.slotClicked(this.hoveredSlot, this.hoveredSlot.index, WideHotbarClient.indexForKey(i), ContainerInput.SWAP);
				cir.setReturnValue(true);
				return;
			}
		}
	}

	/** Hovering an empty tool slot says what it is. (HEAD: vanilla returns early for empty slots.) */
	@Inject(method = "extractTooltip", at = @At("HEAD"))
	private void wide_hotbar$emptyToolSlotTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final CallbackInfo ci) {
		if (this.hoveredSlot != null && !this.hoveredSlot.hasItem() && this.menu.getCarried().isEmpty() && ToolSlot.isToolSlot(this.hoveredSlot)) {
			graphics.setTooltipForNextFrame(Minecraft.getInstance().font, EMPTY_TOOL_SLOT, mouseX, mouseY);
		}
	}
}
