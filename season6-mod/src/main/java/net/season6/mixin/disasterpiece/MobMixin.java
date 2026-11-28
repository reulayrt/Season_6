package net.season6.mixin.disasterpiece;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.season6.disasterpiece.AshClouds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Undead don't burn in "daylight" under a volcanic ash cloud. */
@Mixin(Mob.class)
public abstract class MobMixin {
	@Inject(method = "isSunBurnTick", at = @At("HEAD"), cancellable = true)
	private void season6$ashShade(CallbackInfoReturnable<Boolean> cir) {
		Mob self = (Mob) (Object) this;
		if (self.level() instanceof ServerLevel level && AshClouds.covers(level, self.blockPosition())) {
			cir.setReturnValue(false);
		}
	}
}
