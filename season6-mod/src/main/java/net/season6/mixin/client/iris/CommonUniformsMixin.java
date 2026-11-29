package net.season6.mixin.client.iris;

import net.minecraft.client.Minecraft;
import net.season6.client.ash.VolcanoCloud;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Shader packs (e.g. Photon) draw their own sky and lighting and ignore the vanilla sky colour, fog
 * and sky-light factor that AshSky darkens. What they do follow is the weather: Iris's rainStrength
 * (and wetness, smoothed from it). Under an ash cloud, report the ash darkness as rain strength to
 * the shader only, so the pack goes overcast and dark. Vanilla's own rain level is untouched (no rain
 * drops, no rain sound). Only applied when Iris is installed (Season6MixinPlugin).
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
public abstract class CommonUniformsMixin {
	@Inject(method = "getRainStrength", at = @At("RETURN"), cancellable = true, require = 0)
	private static void season6$ashIsWeather(CallbackInfoReturnable<Float> cir) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) return;
		float dark = VolcanoCloud.darknessAt(minecraft.gameRenderer.mainCamera().position());
		if (dark > cir.getReturnValueF()) cir.setReturnValue(dark);
	}
}
