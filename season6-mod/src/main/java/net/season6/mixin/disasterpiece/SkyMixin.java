package net.season6.mixin.disasterpiece;

import com.disastermc.fx.Sky;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.season6.Season6;
import net.season6.disasterpiece.AshClouds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Heavier, longer volcanic ash for Disasterpiece.
 * - shade: swap its volcanic_ash_N sky biomes for ours (data/season6/worldgen/biome/volcanic_ash_N.json):
 *   snow-like white ash, ash fog, daylight fading to zero.
 * - darken: wider cloud; post-eruption ashfall lasts until the next morning; register the cloud
 *   server-side (AshClouds) so mobs treat it as night.
 */
@Mixin(value = Sky.class, remap = false)
public abstract class SkyMixin {
	/** Ash cloud radius multiplier (Disasterpiece uses 1.3x the eruption reach). */
	@Unique private static final double RADIUS_MULT = 2.0;
	@Unique private static boolean reentry;

	@Inject(method = "shade", at = @At("HEAD"), cancellable = true)
	private static void season6$heavyAsh(ServerLevel level, String prefix, int shade, CallbackInfoReturnable<Holder<Biome>> cir) {
		if (!"volcanic_ash_".equals(prefix)) return;
		level.registryAccess().lookupOrThrow(Registries.BIOME)
				.get(ResourceKey.create(Registries.BIOME, Season6.id("volcanic_ash_" + shade)))
				.ifPresent(cir::setReturnValue);
	}

	@Inject(method = "darken", at = @At("HEAD"), cancellable = true)
	private static void season6$ashCloud(ServerLevel level, Vec3 pos, double radius, int ticks, CallbackInfo ci) {
		if (reentry) return;
		double r = radius * RADIUS_MULT;
		// Disasterpiece refreshes the cover with 120 ticks during the eruption and 1500 for the aftermath.
		int t = ticks >= 1000 ? Math.max(ticks, AshClouds.ticksUntilMorning(level)) : ticks;
		AshClouds.add(level, pos, r, t);
		reentry = true;
		try {
			Sky.darken(level, pos, r, t);
		} finally {
			reentry = false;
		}
		ci.cancel();
	}
}
