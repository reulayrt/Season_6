package net.season6.dragons.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.season6.dragons.arena.ArenaFire;

/**
 * Fire Resistance halves fire damage in the fire dragon's fight instead of cancelling it ({@link ArenaFire}):
 * vanilla's {@code hasEffect(FIRE_RESISTANCE)} check at the top of {@code hurtServer} says no, and the amount is halved.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
	@WrapMethod(method = "hurtServer")
	private boolean dragons$resistedFire(ServerLevel level, DamageSource src, float amount, Operation<Boolean> op) {
		return op.call(level, src, ArenaFire.halves((LivingEntity) (Object) this, src) ? amount * ArenaFire.SHARE : amount);
	}

	@WrapOperation(method = "hurtServer", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private boolean dragons$fireResistanceHalves(LivingEntity self, Holder<MobEffect> effect, Operation<Boolean> op, ServerLevel level, DamageSource src, float amount) {
		if (effect == MobEffects.FIRE_RESISTANCE && ArenaFire.halves(self, src)) return false;
		return op.call(self, effect);
	}
}
