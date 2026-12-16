package net.season6.dragons.mixin.client;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.season6.dragons.client.BossParticleGroup;

/**
 * Renders the bosses' particle group ({@link BossParticleGroup}). ModifyExpressionValue, not Redirect, so it chains
 * with the other mods reading the same list (season6's ash, Iris, Particle Rain, Subtle Effects, BadOptimizations).
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
	@ModifyExpressionValue(method = "extract", at = @At(value = "FIELD",
			target = "Lnet/minecraft/client/particle/ParticleEngine;RENDER_ORDER:Ljava/util/List;"))
	private List<ParticleRenderType> dragons$withBossGroup(List<ParticleRenderType> order) {
		return BossParticleGroup.renderOrder(order);
	}
}
