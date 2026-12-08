package net.season6.mosquito_swat.mixin.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCrimsonMosquito;
import net.season6.mosquito_swat.Swat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The goal that flies a mosquito to its target and latches on: off for a few seconds after a swat. */
@Mixin(EntityCrimsonMosquito.FlyTowardsTarget.class)
public abstract class FlyTowardsTargetMixin {
	@Shadow @Final private EntityCrimsonMosquito parentEntity;

	@Inject(method = {"canUse", "canContinueToUse"}, at = @At("HEAD"), cancellable = true)
	private void mosquito_swat$stunned(CallbackInfoReturnable<Boolean> cir) {
		if (Swat.stunned(parentEntity)) cir.setReturnValue(false);
	}
}
