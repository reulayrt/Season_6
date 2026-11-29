package net.season6.mixin.disasterpiece;

import com.disastermc.fx.ShaderClouds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Disasterpiece tells players near an eruption that its clouds look blocky and to install a shader
 * pack. Our ash cloud (net.season6.client.ash) replaces those clouds, so never send that message.
 */
@Mixin(value = ShaderClouds.class, remap = false)
public abstract class ShaderCloudsMixin {
	@Inject(method = "prompt", at = @At("HEAD"), cancellable = true)
	private static void season6$noShaderPrompt(ServerLevel level, Vec3 pos, CallbackInfo ci) {
		ci.cancel();
	}
}
