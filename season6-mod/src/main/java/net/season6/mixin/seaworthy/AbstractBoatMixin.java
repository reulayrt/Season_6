package net.season6.mixin.seaworthy;

import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.season6.seaworthy.BoatSpeedContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Seaworthy scales the boat's acceleration on every surface, which makes ice boats absurdly fast
 * at high tiers. Record whether the boat is in water while controlBoat runs, so BoatTierMixin
 * can return 1.0 (vanilla) off water.
 */
@Mixin(AbstractBoat.class)
public abstract class AbstractBoatMixin {
	@Shadow private AbstractBoat.Status status;

	@Inject(method = "controlBoat", at = @At("HEAD"))
	private void season6$markSurface(CallbackInfo ci) {
		BoatSpeedContext.inWater = this.status == AbstractBoat.Status.IN_WATER;
	}

	@Inject(method = "controlBoat", at = @At("RETURN"))
	private void season6$resetSurface(CallbackInfo ci) {
		BoatSpeedContext.inWater = true;
	}
}
