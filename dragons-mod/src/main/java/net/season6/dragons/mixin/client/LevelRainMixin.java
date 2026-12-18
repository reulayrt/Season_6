package net.season6.dragons.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.season6.dragons.client.StormFx;

/**
 * The storm in Mythrax's arena, on the client only: the level's rain and thunder are the storm's strength
 * ({@link StormFx#rain}), so vanilla draws rain with its sound and darkens the sky, and shader packs (Iris reads the
 * rain level) see a storm. The server never rains there.
 */
@Mixin(Level.class)
abstract class LevelRainMixin {
	@Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
	private void dragons$stormRain(float partial, CallbackInfoReturnable<Float> cir) {
		if ((Object) this instanceof ClientLevel level && StormFx.inArena(level)) cir.setReturnValue(StormFx.rain(partial));
	}

	@Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
	private void dragons$stormThunder(float partial, CallbackInfoReturnable<Float> cir) {
		if ((Object) this instanceof ClientLevel level && StormFx.inArena(level)) cir.setReturnValue(StormFx.rain(partial));
	}
}
