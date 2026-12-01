package net.season6.wide_hotbar.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.inventory.MerchantMenu;
import net.season6.wide_hotbar.WideHotbar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Picking a trade fills the payment slots from the player inventory (menu slots 3..38); let it also take what's still
 * missing from hotbar slots 10-15 and the tool slots (vanilla slots first, then the backpack's if installed).
 */
@Mixin(MerchantMenu.class)
abstract class MerchantMenuMixin {
	@ModifyExpressionValue(method = "moveFromInventoryToPaymentSlot", at = @At(value = "CONSTANT", args = "intValue=39"))
	private int wide_hotbar$alsoFromAddedSlots(final int original) {
		MerchantMenu self = (MerchantMenu) (Object) this;
		int first = WideHotbar.firstMenuSlot(self);
		return first >= 0 && WideHotbar.isOtherMenu(self) ? Math.max(original, first + WideHotbar.ADDED_SIZE) : original;
	}
}
