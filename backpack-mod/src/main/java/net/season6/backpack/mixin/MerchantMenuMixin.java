package net.season6.backpack.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.inventory.MerchantMenu;
import net.season6.backpack.Backpack;
import net.season6.backpack.BackpackMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Picking a trade fills the payment slots from the player inventory (menu slots 3..38); let it also take what's still
 * missing from the backpack (vanilla slots first).
 */
@Mixin(MerchantMenu.class)
abstract class MerchantMenuMixin {
	@ModifyExpressionValue(method = "moveFromInventoryToPaymentSlot", at = @At(value = "CONSTANT", args = "intValue=39"))
	private int backpack$alsoFromBackpack(final int original) {
		int first = ((BackpackMenu) this).backpack$getFirstSlot();
		return first >= 0 ? Math.max(original, first + Backpack.SIZE) : original;
	}
}
