package net.season6.dragons.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Camera;
import net.season6.dragons.client.CameraShake;

/** Boss camera shake ({@link CameraShake}): jitters the view after it is aligned with the player, before culling. */
@Mixin(Camera.class)
abstract class CameraMixin {
	@Shadow public abstract float xRot();
	@Shadow public abstract float yRot();
	@Shadow protected abstract void setRotation(float yRot, float xRot);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void dragons$shake(float partialTicks, CallbackInfo ci) {
		float shake = CameraShake.amount(partialTicks);
		if (shake <= 0.0F) return;
		double t = System.nanoTime() / 1.0E9;
		float amp = CameraShake.MAX_DEGREES * shake * shake;
		float dy = (float) (Math.sin(t * 43.0 + 0.4) + Math.sin(t * 79.0 + 1.9) * 0.5) * amp;
		float dx = (float) (Math.sin(t * 61.0 + 2.3) + Math.sin(t * 101.0 + 0.6) * 0.5) * amp;
		this.setRotation(this.yRot() + dy, this.xRot() + dx);
	}
}
