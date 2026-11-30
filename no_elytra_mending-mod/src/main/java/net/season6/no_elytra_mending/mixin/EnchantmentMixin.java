package net.season6.no_elytra_mending.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.season6.no_elytra_mending.NoElytraMending;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Enchantment.class)
abstract class EnchantmentMixin {
	@Inject(method = {"canEnchant", "isSupportedItem"}, at = @At("HEAD"), cancellable = true)
	private void no_elytra_mending$noMendingOnElytra(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
		if (NoElytraMending.isBlocked((Enchantment) (Object) this, stack)) cir.setReturnValue(false);
	}
}
