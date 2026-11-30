package net.season6.backpack.mixin.client;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import net.season6.backpack.Backpack;

@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeModeInventoryScreenMixin {
	/**
	 * The creative "Survival Inventory" tab copies every inventory-menu slot and would draw the backpack slots on
	 * top of the hotbar. Hide them there; creative players can use /backpack instead.
	 */
	@ModifyArgs(
		method = "selectTab",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/inventory/CreativeModeInventoryScreen$SlotWrapper;<init>(Lnet/minecraft/world/inventory/Slot;III)V"
		)
	)
	private void backpack$hideBackpackSlots(final Args args) {
		int index = args.get(1);
		if (index >= Backpack.FIRST_MENU_SLOT) {
			args.set(2, -2000);
			args.set(3, -2000);
		}
	}
}
