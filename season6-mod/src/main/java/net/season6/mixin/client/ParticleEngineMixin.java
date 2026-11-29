package net.season6.mixin.client;

import java.util.List;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.season6.client.ash.AshGroups;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * ParticleEngine only renders the groups in RENDER_ORDER; add our ash groups (AshGroups).
 * ModifyExpressionValue (not Redirect) so it chains with other mods patching ParticleEngine
 * (Iris, Particle Rain, Subtle Effects, BadOptimizations).
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
	@ModifyExpressionValue(method = "extract", at = @At(value = "FIELD",
			target = "Lnet/minecraft/client/particle/ParticleEngine;RENDER_ORDER:Ljava/util/List;"))
	private List<ParticleRenderType> season6$withAshGroups(List<ParticleRenderType> order) {
		return AshGroups.renderOrder(order);
	}
}
