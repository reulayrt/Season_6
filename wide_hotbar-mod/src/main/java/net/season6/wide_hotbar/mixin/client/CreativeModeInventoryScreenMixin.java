package net.season6.wide_hotbar.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.client.HotbarWing;
import net.season6.wide_hotbar.client.WideHotbarClient;
import net.season6.wide_hotbar.client.WingHolder;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Creative inventory: hotbar slots 10-15 in a panel right of the window, on the hotbar row, in every tab. Item tabs
 * use the extra slots added to the ItemPickerMenu; the "Survival Inventory" tab wraps the player's InventoryMenu
 * slots, whose extra slots vanilla (and the backpack mod) would put elsewhere, so they are moved every frame.
 */
@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeModeInventoryScreenMixin extends AbstractContainerScreen<CreativeModeInventoryScreen.ItemPickerMenu> implements WingHolder {
	/** y of the creative window's hotbar row. */
	@Unique
	private static final int HOTBAR_Y = 112;

	@Shadow
	private static CreativeModeTab selectedTab;

	@Shadow
	private boolean hasClickedOutside;

	@Unique
	private HotbarWing.@Nullable Layout wide_hotbar$wing;

	private CreativeModeInventoryScreenMixin(final CreativeModeInventoryScreen.ItemPickerMenu menu, final Inventory inventory, final Component title) {
		super(menu, inventory, title);
	}

	@Override
	public HotbarWing.@Nullable Layout wide_hotbar$getWing() {
		return this.wide_hotbar$wing;
	}

	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void wide_hotbar$drawWing(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		if (!WideHotbarClient.enabled() || this.minecraft.player == null) {
			this.wide_hotbar$wing = null;
			return;
		}
		HotbarWing.Layout wing = HotbarWing.layout(this.width, this.leftPos, this.imageWidth, HOTBAR_Y);
		boolean placed = false;
		if (selectedTab.getType() == CreativeModeTab.Type.INVENTORY) {
			// Wrappers of the InventoryMenu slots: their container slot is the InventoryMenu index.
			int first = WideHotbar.firstMenuSlot(this.minecraft.player.inventoryMenu);
			if (first >= 0) {
				for (Slot slot : this.menu.slots) {
					int i = slot.getContainerSlot() - first;
					if (slot.container instanceof Inventory && i >= 0 && i < WideHotbar.EXTRA_SIZE) {
						HotbarWing.place(slot, wing, i);
						placed = true;
					}
				}
			}
		} else {
			for (Slot slot : this.menu.slots) {
				if (slot.container instanceof Inventory && WideHotbar.isExtra(slot.getContainerSlot())) {
					HotbarWing.place(slot, wing, slot.getContainerSlot() - WideHotbar.FIRST_EXTRA_INDEX);
					placed = true;
				}
			}
		}
		this.wide_hotbar$wing = placed ? wing : null;
		if (placed) {
			HotbarWing.draw(graphics, wing, this.leftPos, this.topPos);
		}
	}

	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void wide_hotbar$wingIsInside(final double mx, final double my, final int xo, final int yo, final CallbackInfoReturnable<Boolean> cir) {
		if (this.wide_hotbar$wing != null && this.wide_hotbar$wing.contains(mx, my, xo, yo)) {
			this.hasClickedOutside = false;
			cir.setReturnValue(false);
		}
	}

	/**
	 * In item tabs the client changes the hotbar itself and then sends each changed InventoryMenu slot to the server.
	 * Vanilla only sends hotbar slots 1-9 after a drag; send every changed slot (10-15 included).
	 */
	@Inject(method = "slotClicked", at = @At("TAIL"))
	private void wide_hotbar$syncExtraSlots(final @Nullable Slot slot, final int slotId, final int buttonNum, final ContainerInput containerInput, final CallbackInfo ci) {
		if (WideHotbarClient.enabled() && this.minecraft.player != null && selectedTab.getType() != CreativeModeTab.Type.INVENTORY) {
			this.minecraft.player.inventoryMenu.broadcastChanges();
		}
	}
}
