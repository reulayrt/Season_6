package net.season6.capes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.season6.capes.Buffs.Perk;
import net.season6.capes.CapeBuffs;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
	/** A cape's resistance: after armor, enchantments and the Resistance effect, like one more Resistance; not damage that bypasses it. */
	@ModifyReturnValue(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"))
	private float capes$capeResistance(float amount, DamageSource source) {
		if (amount <= 0.0F || !((Object) this instanceof Player p) || source.is(DamageTypeTags.BYPASSES_RESISTANCE)) return amount;
		float r = CapeBuffs.resistance(p);
		return r > 0.0F ? amount * (1.0F - r) : amount;
	}

	/** Frostbound: never freezes in powder snow. */
	@ModifyReturnValue(method = "canFreeze", at = @At("RETURN"))
	private boolean capes$frostbound(boolean can) {
		return can && !((Object) this instanceof Player p && CapeBuffs.has(p, Perk.FROSTBOUND));
	}
}
