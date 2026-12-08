package net.season6.hellhound.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.season6.hellhound.HellhoundEntity;

/** A wolf's breed goal looks for any {@link Wolf} nearby, hellhounds included: wolves and hellhounds never mate. */
@Mixin(Wolf.class)
abstract class WolfMixin {
	@Inject(method = "canMate", at = @At("HEAD"), cancellable = true)
	private void hellhound$sameKindOnly(Animal other, CallbackInfoReturnable<Boolean> cir) {
		if (((Object) this instanceof HellhoundEntity) != (other instanceof HellhoundEntity)) cir.setReturnValue(false);
	}
}
