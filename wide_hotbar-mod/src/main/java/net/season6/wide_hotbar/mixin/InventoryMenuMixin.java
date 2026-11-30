package net.season6.wide_hotbar.mixin;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.season6.wide_hotbar.ExtraMenuHolder;
import net.season6.wide_hotbar.ToolSlot;
import net.season6.wide_hotbar.WideHotbar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Appends the added slots to the player's InventoryMenu (so the server syncs them and the inventory screen can show
 * them): hotbar slots 10-15, then tool slots 1-6. Client and server must add slots in the same order: priority 1100
 * makes this run after other mods' default-priority (1000) constructor-TAIL injections, e.g. the backpack's 27 slots (menu slots 46..72), so hotbar
 * slots 10-15 are 73..78 and tool slots 79..84 with the backpack (46..57 without it).
 */
@Mixin(value = InventoryMenu.class, priority = 1100)
abstract class InventoryMenuMixin implements ExtraMenuHolder {
	/** Slot position in the survival inventory screen; the screen moves them to wherever the panel fits. */
	@Unique
	private static final int SLOT_X = 176 + 2 + 8;
	@Unique
	private static final int SLOT_Y = 142;
	@Unique
	private static final int TOOL_X = -26;
	@Unique
	private static final int TOOL_Y = 30;

	@Unique
	private int wide_hotbar$firstExtraSlot = -1;

	@Override
	public int wide_hotbar$getFirstExtraSlot() {
		return this.wide_hotbar$firstExtraSlot;
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void wide_hotbar$addExtraSlots(final Inventory inventory, final boolean active, final Player owner, final CallbackInfo ci) {
		if (!WideHotbar.enabled(owner)) {
			return;
		}
		InventoryMenu self = (InventoryMenu) (Object) this;
		this.wide_hotbar$firstExtraSlot = self.slots.size();
		AbstractContainerMenuAccessor menu = (AbstractContainerMenuAccessor) this;
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			menu.wide_hotbar$addSlot(new Slot(inventory, WideHotbar.FIRST_EXTRA_INDEX + i, SLOT_X + i * 18, SLOT_Y));
		}
		for (int i = 0; i < WideHotbar.TOOL_SIZE; i++) {
			menu.wide_hotbar$addSlot(new ToolSlot(inventory, WideHotbar.FIRST_TOOL_INDEX + i, TOOL_X, TOOL_Y + i * 18));
		}
	}
}
