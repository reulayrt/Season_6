package net.season6.wide_hotbar.mixin;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CrafterMenu;
import net.season6.wide_hotbar.ExtraMenuHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The crafter adds its result slot after the player inventory: append our slots after that one. Priority 1100: after
 * the backpack's slots (same injection point, default priority).
 */
@Mixin(value = CrafterMenu.class, priority = 1100)
abstract class CrafterMenuMixin {
	@Inject(method = "addSlots", at = @At("RETURN"))
	private void wide_hotbar$addMenuSlots(final Inventory inventory, final CallbackInfo ci) {
		((ExtraMenuHolder) this).wide_hotbar$appendSlots(inventory.player);
	}
}
