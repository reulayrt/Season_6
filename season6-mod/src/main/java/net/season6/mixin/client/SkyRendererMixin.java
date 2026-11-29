package net.season6.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.season6.client.ash.VolcanoCloud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Under a volcanic ash canopy the sun, moon and stars are hidden (same knob rain uses). */
@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void season6$hideSun(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state, CallbackInfo ci) {
		float dark = VolcanoCloud.darknessAt(camera.position());
		if (dark > 0) {
			state.rainBrightness *= 1.0F - dark;
			state.starBrightness *= 1.0F - dark;
		}
	}
}
