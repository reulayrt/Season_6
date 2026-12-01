package net.season6.stacking.mixin.fishofthieves;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fish of Thieves' fish plaque: putting a fish from a bucket on it sets the hand to an empty (water) bucket, replacing
 * the whole held stack. With a stack of fish buckets, use one and keep the rest (the bucket goes into the inventory).
 * Skipped without Fish of Thieves.
 */
@Pseudo
@Mixin(targets = "com.stevekung.fishofthieves.block.FishPlaqueBlock")
abstract class FishPlaqueBlockMixin {
	/** ordinal 1: the "fish bucket onto the plaque" branch (ordinal 0, taking a fish off with a water bucket, already handles stacks). */
	@WrapOperation(
		method = "useItemOn",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;setItemInHand(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;)V",
			ordinal = 1
		)
	)
	private void stacking$keepRestOfStack(final Player player, final InteractionHand hand, final ItemStack result, final Operation<Void> original) {
		ItemStack held = player.getItemInHand(hand);
		if (held.getCount() > 1) {
			original.call(player, hand, ItemUtils.createFilledResult(held, player, result, false));
			return;
		}
		original.call(player, hand, result);
	}
}
