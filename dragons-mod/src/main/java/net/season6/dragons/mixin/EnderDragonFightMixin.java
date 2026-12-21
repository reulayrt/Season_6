package net.season6.dragons.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.season6.dragons.CapeRewards;

/** The Ender Dragon's reward until its rework: the Dark Matter Cape (capes mod) for every player near it. */
@Mixin(EnderDragonFight.class)
abstract class EnderDragonFightMixin {
	@Inject(method = "setDragonKilled", at = @At("HEAD"))
	private void dragons$darkMatterCape(EnderDragon dragon, CallbackInfo ci) {
		if (dragon.level() instanceof ServerLevel level) CapeRewards.enderDragon(level, dragon);
	}
}
