package net.season6.backpack.mixin;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CrafterMenu;
import net.season6.backpack.BackpackMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The crafter adds its result slot after the player inventory: append the backpack after that one. */
@Mixin(CrafterMenu.class)
abstract class CrafterMenuMixin {
	@Inject(method = "addSlots", at = @At("RETURN"))
	private void backpack$addBackpackSlots(final Inventory inventory, final CallbackInfo ci) {
		((BackpackMenu) this).backpack$appendSlots(inventory.player);
	}
}
