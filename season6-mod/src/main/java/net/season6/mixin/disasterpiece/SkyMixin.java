package net.season6.mixin.disasterpiece;

import com.disastermc.fx.Sky;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.season6.ash.VolcanoClouds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Disasterpiece darkens the sky by painting ash biomes onto each client. We replace that with our
 * own ash cloud (net.season6.ash): darken() calls keep our cloud erupting / start its aftermath,
 * and Disasterpiece's own sky painting never runs. clear() (from /disaster stop) fades our clouds.
 */
@Mixin(value = Sky.class, remap = false)
public abstract class SkyMixin {
	@Inject(method = "darken", at = @At("HEAD"), cancellable = true)
	private static void season6$ashCloud(ServerLevel level, Vec3 pos, double radius, int ticks, CallbackInfo ci) {
		VolcanoClouds.feed(level, pos, ticks);
		ci.cancel();
	}

	@Inject(method = "clear", at = @At("HEAD"))
	private static void season6$clearAsh(CallbackInfo ci) {
		VolcanoClouds.stopAllOnServer();
	}
}
