package net.season6.dragons.mixin.explosives;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.season6.dragons.DragonKind;
import net.season6.dragons.arena.ArenaRules;

/**
 * Ayrton's explosives (Super TNT, C4, grenades, the Bomb) break blocks themselves, not through vanilla's explosion:
 * in an arena they too only break the floor and what was built ({@link ArenaRules#mayBreak}). Only applied with the
 * explosives mod ({@code DragonsMixinPlugin}).
 */
@Pseudo
@Mixin(targets = "net.season6.explosives.BigExplosion")
abstract class BigExplosionMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@Inject(method = "destroy", at = @At("HEAD"), cancellable = true, require = 0)
	private void dragons$arenaBlocks(BlockPos.MutableBlockPos pos, CallbackInfo ci) {
		if (DragonKind.isArena(level) && !ArenaRules.mayBreak(level, pos)) ci.cancel();
	}
}
