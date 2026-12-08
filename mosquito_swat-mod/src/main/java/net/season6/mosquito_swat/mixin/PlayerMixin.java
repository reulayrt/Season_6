package net.season6.mosquito_swat.mixin;

import com.github.alexthe666.alexsmobs.entity.EntityCrimsonMosquito;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.season6.mosquito_swat.Swat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A hit on a mosquito riding you (aimed, or the swat from {@link Swat#swing}): knock it off first so it takes
 * full damage instead of 1/3, then cut the hit's base knockback so it stays within reach.
 */
@Mixin(Player.class)
public abstract class PlayerMixin {
	@Unique private EntityCrimsonMosquito mosquito_swat$swatted;

	@Inject(method = "attack", at = @At("HEAD"))
	private void mosquito_swat$knockOffFirst(Entity target, CallbackInfo ci) {
		mosquito_swat$swatted = null;
		if ((Object) this instanceof ServerPlayer player && target instanceof EntityCrimsonMosquito mosquito && mosquito.getVehicle() == player) {
			Swat.knockOff(player, mosquito);
			mosquito_swat$swatted = mosquito;
		}
	}

	@Inject(method = "attack", at = @At("RETURN"))
	private void mosquito_swat$stayClose(Entity target, CallbackInfo ci) {
		if (mosquito_swat$swatted != null) Swat.dampenKnockback(mosquito_swat$swatted);
		mosquito_swat$swatted = null;
	}
}
