package net.season6.explosives.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.season6.explosives.Fallout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Undead don't burn in "daylight" under a Bomb's mushroom cloud. */
@Mixin(Mob.class)
public abstract class FalloutMobMixin {
	@Inject(method = "isSunBurnTick", at = @At("HEAD"), cancellable = true)
	private void explosives$falloutShade(CallbackInfoReturnable<Boolean> cir) {
		Mob self = (Mob) (Object) this;
		if (self.level() instanceof ServerLevel level && Fallout.covers(level, self.blockPosition())) {
			cir.setReturnValue(false);
		}
	}
}
