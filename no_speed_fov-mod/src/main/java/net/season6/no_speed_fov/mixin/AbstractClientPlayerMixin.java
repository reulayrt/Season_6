package net.season6.no_speed_fov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The FOV widens with the player's movement speed ({@code getFieldOfViewModifier}: (speed / walking speed + 1) / 2).
 * Speed counts here as if the Speed effect weren't there, so the effect no longer changes the FOV; sprinting, flying,
 * bows, spyglass and every other speed change (Slowness, soul speed, attributes from items) work as before.
 */
@Mixin(AbstractClientPlayer.class)
abstract class AbstractClientPlayerMixin {
	/** The movement speed modifier the Speed effect adds (vanilla registers it as {@code minecraft:effect.speed}). */
	@Unique
	private static final Identifier SPEED_EFFECT = Identifier.withDefaultNamespace("effect.speed");

	@WrapOperation(
		method = "getFieldOfViewModifier",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/player/AbstractClientPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"
		)
	)
	private double no_speed_fov$speedWithoutEffect(final AbstractClientPlayer player, final Holder<Attribute> attribute, final Operation<Double> original) {
		double value = original.call(player, attribute);
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null || instance.getModifier(SPEED_EFFECT) == null) {
			return value;
		}
		return no_speed_fov$valueWithout(instance, SPEED_EFFECT);
	}

	/** {@code AttributeInstance.calculateValue} (26.2) with one modifier left out. */
	@Unique
	private static double no_speed_fov$valueWithout(final AttributeInstance instance, final Identifier skip) {
		double base = instance.getBaseValue();
		for (AttributeModifier modifier : instance.getModifiers()) {
			if (!modifier.is(skip) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
				base += modifier.amount();
			}
		}
		double result = base;
		for (AttributeModifier modifier : instance.getModifiers()) {
			if (!modifier.is(skip) && modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) {
				result += base * modifier.amount();
			}
		}
		for (AttributeModifier modifier : instance.getModifiers()) {
			if (!modifier.is(skip) && modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) {
				result *= 1.0 + modifier.amount();
			}
		}
		return instance.getAttribute().value().sanitizeValue(result);
	}
}
