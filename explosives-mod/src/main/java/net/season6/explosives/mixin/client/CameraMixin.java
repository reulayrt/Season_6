package net.season6.explosives.mixin.client;

import net.minecraft.client.Camera;
import net.season6.explosives.client.ExplosionEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Explosion camera shake: jitter the view after it is aligned with the player, before culling. */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Unique private static final float MAX_DEGREES = 3.5F;

	@Shadow public abstract float xRot();
	@Shadow public abstract float yRot();
	@Shadow protected abstract void setRotation(float yRot, float xRot);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void explosives$shake(float partialTicks, CallbackInfo ci) {
		float shake = ExplosionEffects.shakeAmount(partialTicks);
		if (shake <= 0) return;
		double t = System.nanoTime() / 1.0E9;
		float amp = MAX_DEGREES * shake * shake;
		float dy = (float) (Math.sin(t * 47.0) + Math.sin(t * 83.0 + 1.3) * 0.5) * amp;
		float dx = (float) (Math.sin(t * 59.0 + 0.7) + Math.sin(t * 97.0 + 2.1) * 0.5) * amp;
		this.setRotation(this.yRot() + dy, this.xRot() + dx);
	}
}
