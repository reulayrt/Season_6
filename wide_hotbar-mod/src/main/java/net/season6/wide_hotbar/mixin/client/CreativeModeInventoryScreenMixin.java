package net.season6.wide_hotbar.mixin.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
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

/**
 * Creative inventory, every tab: hotbar slots 10-15 in a panel right of the window on the hotbar row, tool slots in a
 * column left of the window ending on the hotbar row. Item tabs use the slots added to the ItemPickerMenu; the
 * "Survival Inventory" tab wraps the player's InventoryMenu slots, whose added slots vanilla (and the backpack mod)
 * would put elsewhere, so they are moved every frame.
 */
@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeModeInventoryScreenMixin extends AbstractContainerScreen<CreativeModeInventoryScreen.ItemPickerMenu> implements SlotPanels.Holder {
	/** y of the creative window's hotbar row. */
	@Unique
	private static final int HOTBAR_Y = 112;

	@Shadow
	private static CreativeModeTab selectedTab;

	@Shadow
	@Final
	private static SimpleContainer CONTAINER;

	@Shadow
	private boolean hasClickedOutside;

	@Unique
	private List<SlotPanels.Layout> wide_hotbar$panels = List.of();

	private CreativeModeInventoryScreenMixin(final CreativeModeInventoryScreen.ItemPickerMenu menu, final Inventory inventory, final Component title) {
		super(menu, inventory, title);
	}

	@Override
	public List<SlotPanels.Layout> wide_hotbar$getPanels() {
		return this.wide_hotbar$panels;
	}

	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void wide_hotbar$drawPanels(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		if (!WideHotbarClient.enabled() || this.minecraft.player == null) {
			this.wide_hotbar$panels = List.of();
			return;
		}
		SlotPanels.Layout wing = SlotPanels.hotbarWing(this.width, this.leftPos, this.imageWidth, HOTBAR_Y);
		SlotPanels.Layout tools = SlotPanels.Layout.column(
			SlotPanels.toolColumnX(this.leftPos, Integer.MAX_VALUE), HOTBAR_Y - (WideHotbar.TOOL_SIZE - 1) * 18, WideHotbar.TOOL_SIZE
		);
		boolean placed = false;
		boolean inventoryTab = selectedTab.getType() == CreativeModeTab.Type.INVENTORY;
		int first = WideHotbar.firstMenuSlot(this.minecraft.player.inventoryMenu);
		for (Slot slot : this.menu.slots) {
			if (!(slot.container instanceof Inventory)) {
				continue;
			}
			// Survival tab: wrappers, whose container slot is the InventoryMenu index. Item tabs: inventory indices.
			int n = inventoryTab ? (first < 0 ? -1 : slot.getContainerSlot() - first) : slot.getContainerSlot() - WideHotbar.FIRST_EXTRA_INDEX;
			if (n < 0 || n >= WideHotbar.ADDED_SIZE) {
				continue;
			}
			if (n < WideHotbar.EXTRA_SIZE) {
				SlotPanels.place(slot, wing, n);
			} else {
				SlotPanels.place(slot, tools, n - WideHotbar.EXTRA_SIZE);
			}
			placed = true;
		}
		this.wide_hotbar$panels = placed ? List.of(wing, tools) : List.of();
		for (SlotPanels.Layout panel : this.wide_hotbar$panels) {
			SlotPanels.draw(graphics, panel, this.leftPos, this.topPos);
		}
	}

	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$panelsAreInside(final double mx, final double my, final int xo, final int yo, final CallbackInfoReturnable<Boolean> cir) {
		if (SlotPanels.anyContains(this.wide_hotbar$panels, mx, my, xo, yo)) {
			this.hasClickedOutside = false;
			cir.setReturnValue(false);
		}
	}

	/** A tool-slot key over a creative item copies it straight into the inventory: only allow tools. */
	@Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$onlyToolsIntoToolSlots(
		final @Nullable Slot slot, final int slotId, final int buttonNum, final ContainerInput containerInput, final CallbackInfo ci
	) {
		if (containerInput == ContainerInput.SWAP && WideHotbar.isTool(buttonNum) && slot != null && slot.container == CONTAINER
			&& !slot.getItem().isEmpty() && !WideHotbar.isToolItem(slot.getItem())) {
			ci.cancel();
		}
	}

	/**
	 * In item tabs the client changes the hotbar itself and then sends each changed InventoryMenu slot to the server.
	 * Vanilla only sends hotbar slots 1-9 after a drag; send every changed slot (the added ones included).
	 */
	@Inject(method = "slotClicked", at = @At("TAIL"))
	private void wide_hotbar$syncAddedSlots(
		final @Nullable Slot slot, final int slotId, final int buttonNum, final ContainerInput containerInput, final CallbackInfo ci
	) {
		if (WideHotbarClient.enabled() && this.minecraft.player != null && selectedTab.getType() != CreativeModeTab.Type.INVENTORY) {
			this.minecraft.player.inventoryMenu.broadcastChanges();
		}
	}
}
