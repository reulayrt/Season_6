package net.season6.capes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.season6.capes.Buffs.Perk;
import net.season6.capes.CapeBuffs;

/** Frostbound: walks on powder snow like with leather boots (both sides: the client predicts the collision). */
@Mixin(PowderSnowBlock.class)
abstract class PowderSnowBlockMixin {
	@ModifyReturnValue(method = "canEntityWalkOnPowderSnow", at = @At("RETURN"))
	private static boolean capes$frostbound(boolean can, Entity entity) {
		return can || entity instanceof Player p && CapeBuffs.has(p, Perk.FROSTBOUND);
	}
}
