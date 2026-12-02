package net.season6.potion_time.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.season6.potion_time.PotionTime;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ThrownSplashPotion.class)
abstract class ThrownSplashPotionMixin {
	/**
	 * {@code onHitAsPotion} gives the potion's effects (already scaled by distance) to every entity in range via
	 * {@code addEffect}. Counted when a player threw it or a dispenser fired it (no owner); a witch's (or any other
	 * mob's) splash potion keeps vanilla's rules. Lingering potions are a different class (area effect cloud).
	 */
	@WrapMethod(method = "onHitAsPotion")
	private void potion_time$markSplash(ServerLevel level, ItemStack stack, HitResult hit, Operation<Void> original) {
		Entity owner = ((Projectile) (Object) this).getOwner();
		boolean previous = PotionTime.startSplash(owner == null || owner instanceof Player);
		try {
			original.call(level, stack, hit);
		} finally {
			PotionTime.stopSplash(previous);
		}
	}
}
