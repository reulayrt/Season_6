package net.season6.wide_hotbar.mixin.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.season6.wide_hotbar.ToolSlot;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.client.SlotPanels;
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
abstract class AbstractContainerScreenMixin implements SlotPanels.Holder {
	@Unique
	private static final Component EMPTY_TOOL_SLOT = Component.translatable("wide_hotbar.tool_slot.empty");

	@Shadow
	@Final
	protected AbstractContainerMenu menu;

	@Shadow
	protected @Nullable Slot hoveredSlot;

	@Shadow
	protected int leftPos;

	@Shadow
	protected int topPos;

	@Shadow
	protected int imageWidth;

	@Unique
	private List<SlotPanels.Layout> wide_hotbar$panels = List.of();

	@Shadow
	protected abstract void slotClicked(@Nullable Slot slot, int slotId, int buttonNum, ContainerInput containerInput);

	@Override
	public List<SlotPanels.Layout> wide_hotbar$getPanels() {
		return this.wide_hotbar$panels;
	}

	@Override
	public void wide_hotbar$setPanels(final List<SlotPanels.Layout> panels) {
		this.wide_hotbar$panels = panels;
	}

	/**
	 * Every other screen that shows the player inventory (chests, furnaces, anvil, enchanting table, villager trading
	 * ...): hotbar slots 10-15 right of the window on the hotbar row (below the backpack panel when that is on the
	 * right), tool slots in a column left of the window ending on the hotbar row (left of the recipe book when that is
	 * open). The survival inventory and creative screens do their own layout.
	 */
	@Inject(method = "extractContents", at = @At("HEAD"))
	private void wide_hotbar$menuPanels(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		if (!WideHotbar.isOtherMenu(this.menu)) {
			return;
		}
		int first = WideHotbar.firstMenuSlot(this.menu);
		int hotbarY = wide_hotbar$hotbarY(this.menu);
		SlotPanels.RecipeBookSide book = (Object) this instanceof SlotPanels.RecipeBookSide side ? side : null;
		if (first < 0 || hotbarY < 0 || book != null && book.wide_hotbar$bookCoversWindow()) {
			this.wide_hotbar$panels = List.of();
			return;
		}
		int leftmost = book != null ? book.wide_hotbar$bookLeft() : Integer.MAX_VALUE;
		SlotPanels.Layout wing = SlotPanels.hotbarWing(((Screen) (Object) this).width, this.leftPos, this.imageWidth, hotbarY);
		SlotPanels.Layout tools = SlotPanels.toolColumn(this.leftPos, leftmost, hotbarY);
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			SlotPanels.place(this.menu.slots.get(first + i), wing, i);
		}
		for (int i = 0; i < WideHotbar.TOOL_SIZE; i++) {
			SlotPanels.place(this.menu.slots.get(first + WideHotbar.EXTRA_SIZE + i), tools, i);
		}
		this.wide_hotbar$panels = List.of(wing, tools);
		SlotPanels.draw(graphics, wing, this.leftPos, this.topPos);
		SlotPanels.draw(graphics, tools, this.leftPos, this.topPos);
	}

	/** Clicking one of our panels isn't "outside the window" (which would drop the held item). */
	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$panelsAreInside(final double mx, final double my, final int xo, final int yo, final CallbackInfoReturnable<Boolean> cir) {
		if (SlotPanels.anyContains(this.wide_hotbar$getPanels(), mx, my, xo, yo)) {
			cir.setReturnValue(false);
		}
	}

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

	/** y (relative to topPos) of the player's hotbar row in this menu, or -1. */
	@Unique
	private static int wide_hotbar$hotbarY(final AbstractContainerMenu menu) {
		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory && slot.getContainerSlot() == 0) {
				return slot.y;
			}
		}
		return -1;
	}
}
