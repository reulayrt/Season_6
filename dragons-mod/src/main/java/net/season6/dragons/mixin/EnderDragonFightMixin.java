package net.season6.dragons.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.season6.dragons.world.EnderGate;

/**
 * 1.17.0: the vanilla Ender Dragon's death raises the gate to its super form, the Ender Dragon Ascendant, on the main
 * island ({@link EnderGate}). The vanilla fight and its rewards are untouched. (1.13.0-1.16.0 gave the Dark Matter Cape
 * here; it is the Ascendant's reward now.)
 */
@Mixin(EnderDragonFight.class)
abstract class EnderDragonFightMixin {
	@Inject(method = "setDragonKilled", at = @At("HEAD"))
	private void dragons$ascendantGate(EnderDragon dragon, CallbackInfo ci) {
		if (dragon.level() instanceof ServerLevel level) EnderGate.dragonKilled(level);
	}
}
