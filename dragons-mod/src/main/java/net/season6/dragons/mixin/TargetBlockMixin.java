package net.season6.dragons.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TargetBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.season6.dragons.boss.EnderTrials;

/** A shot on a target block: the Ascendant's Archer trial counts the lit ones and darkens them; vanilla's handling (which would set the target back, powered) is skipped for those (1.19.0). */
@Mixin(TargetBlock.class)
public abstract class TargetBlockMixin {
	@Inject(method = "onProjectileHit", at = @At("HEAD"), cancellable = true)
	private void dragons$trialTarget(Level level, BlockState state, BlockHitResult hit, Projectile shot, CallbackInfo ci) {
		if (level instanceof ServerLevel sl && EnderTrials.onTargetHit(sl, hit.getBlockPos(), shot)) ci.cancel();
	}
}
