package net.season6.explosives.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.season6.explosives.ExplosiveBlock;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every way of lighting TNT (flint and steel, fire charge, redstone, fire spread, flaming arrows,
 * breaking unstable TNT) ends in TntBlock's static prime(), which always spawns plain TNT. For our
 * explosives, prime with our block state and fuse instead. The block is still in place when prime()
 * runs.
 */
@Mixin(TntBlock.class)
public abstract class TntBlockMixin {
	@Inject(method = "prime(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/LivingEntity;)Z",
			at = @At("HEAD"), cancellable = true)
	private static void explosives$primeTier(Level level, BlockPos pos, @Nullable LivingEntity source, CallbackInfoReturnable<Boolean> cir) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ExplosiveBlock explosive) {
			cir.setReturnValue(explosive.prime(level, pos, state, source));
		}
	}
}
