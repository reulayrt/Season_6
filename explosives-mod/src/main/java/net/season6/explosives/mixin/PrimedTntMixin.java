package net.season6.explosives.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import net.season6.explosives.BigExplosion;
import net.season6.explosives.ExplosiveBlock;
import net.season6.explosives.ExplosiveTier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Our explosives are vanilla primed TNT carrying our block state (saved with the entity, so a lit
 * Bomb survives a restart). Swap the vanilla power-4 explosion for the tier's, and make lit C4 and
 * Bombs beep.
 */
@Mixin(PrimedTnt.class)
public abstract class PrimedTntMixin {
	@Inject(method = "explode", at = @At("HEAD"), cancellable = true)
	private void explosives$tierExplosion(CallbackInfo ci) {
		PrimedTnt self = (PrimedTnt) (Object) this;
		if (self.getBlockState().getBlock() instanceof ExplosiveBlock explosive) {
			ci.cancel();
			if (self.level() instanceof ServerLevel level && level.getGameRules().get(GameRules.TNT_EXPLODES)) {
				BigExplosion.detonate(level, self, new Vec3(self.getX(), self.getY(0.0625), self.getZ()), explosive.tier());
			}
		}
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void explosives$beep(CallbackInfo ci) {
		PrimedTnt self = (PrimedTnt) (Object) this;
		if (self.level().isClientSide() || !(self.getBlockState().getBlock() instanceof ExplosiveBlock explosive)) return;
		int fuse = self.getFuse();
		if (explosive.tier() == ExplosiveTier.C4) {
			if (fuse % 10 == 0) {
				self.level().playSound(null, self.getX(), self.getY(), self.getZ(), SoundEvents.NOTE_BLOCK_BIT, SoundSource.BLOCKS, 1.0F, 1.9F);
			}
		} else if (explosive.tier() == ExplosiveTier.BOMB) {
			int interval = fuse > 100 ? 20 : fuse > 40 ? 10 : 4;
			if (fuse % interval == 0) {
				float pitch = 0.6F + 1.4F * (1.0F - fuse / (float) ExplosiveTier.BOMB.fuse());
				self.level().playSound(null, self.getX(), self.getY(), self.getZ(), SoundEvents.NOTE_BLOCK_PLING, SoundSource.BLOCKS, 3.0F, pitch);
			}
		}
	}
}
