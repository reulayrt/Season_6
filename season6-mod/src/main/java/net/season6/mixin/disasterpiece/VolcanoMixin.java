package net.season6.mixin.disasterpiece;

import com.disastermc.core.Disaster;
import com.disastermc.core.DisasterManager;
import com.disastermc.disaster.Volcano;
import com.disastermc.fx.MushroomCloud;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.season6.ash.VolcanoClouds;
import net.season6.volcano.VolcanoSites;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The opening blast starts Disasterpiece's block-display MushroomCloud. Don't start it; start our
 * particle ash cloud over the vent instead. Other disasters started there (shockwave etc.) run as normal.
 * Plinian eruptions also spawn lightning bolts in the plume: no bolts, but keep their thunder.
 * Plinian ash fall also covers the ground with grey concrete powder: skipped (lag), the ash cloud stays.
 */
@Mixin(value = Volcano.class, remap = false)
public abstract class VolcanoMixin {
	@Shadow @Final private Volcano.Style style;

	/**
	 * Disasterpiece looks for a mountain peak to erupt from and gives up ("No mountain nearby") if the
	 * relief is too small, which happens for low ocean-island cones. At a season6:volcano the peak is
	 * always our vent (DisasterControlMixin already moved the eruption there).
	 */
	@Inject(method = "findPeak", at = @At("HEAD"), cancellable = true)
	private static void season6$peakIsOurVent(ServerLevel level, Vec3 pos, CallbackInfoReturnable<Vec3> cir) {
		BlockPos vent = VolcanoSites.ventNear(level, BlockPos.containing(pos));
		if (vent != null) cir.setReturnValue(Vec3.atBottomCenterOf(vent));
	}

	/** ashLayer() turns grass/dirt/sand/snow under the fallout into grey concrete powder. Not for plinian. */
	@Inject(method = "ashLayer", at = @At("HEAD"), cancellable = true)
	private void season6$noPlinianAshBlocks(double fallout, CallbackInfo ci) {
		if (style == Volcano.Style.PLINIAN) ci.cancel();
	}

	@Redirect(method = "openingBlast", at = @At(value = "INVOKE",
			target = "Lcom/disastermc/core/DisasterManager;start(Lcom/disastermc/core/Disaster;)Lcom/disastermc/core/Disaster;"))
	private Disaster season6$ashCloudInsteadOfBlocks(Disaster disaster) {
		if (disaster instanceof MushroomCloud cloud) {
			VolcanoClouds.start(cloud.level(), cloud.pos());
			return cloud; // never started: no block puffs
		}
		return DisasterManager.start(disaster);
	}

	/** Same spot Disasterpiece would put the bolt (vent ± 15, 30-80% up the plume); sounds only. */
	@Inject(method = "volcanicLightning", at = @At("HEAD"), cancellable = true)
	private void season6$thunderWithoutBolt(Vec3 pos, double height, CallbackInfo ci) {
		ci.cancel();
		ServerLevel level = ((Disaster) (Object) this).level();
		RandomSource random = level.getRandom();
		double x = pos.x + random.nextGaussian() * 15.0;
		double y = pos.y + height * (0.3 + random.nextDouble() * 0.5);
		double z = pos.z + random.nextGaussian() * 15.0;
		// what a vanilla bolt plays on the client
		level.playSound(null, x, y, z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 10000.0F, 0.8F + random.nextFloat() * 0.2F);
		level.playSound(null, x, y, z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER, 2.0F, 0.5F + random.nextFloat() * 0.2F);
	}
}
