package net.season6.stacking.mixin.alexsmobs;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Alex's Mobs' cosmic cod bucket has its own {@code use} that returns {@code getEmptySuccessItem} as the new held item,
 * replacing the whole stack with one empty bucket (vanilla's {@code BucketItem.use} wraps it in
 * {@code ItemUtils.createFilledResult}, which keeps the rest). Do the same here. Skipped without Alex's Mobs.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.item.ItemCosmicCodBucket")
abstract class CosmicCodBucketMixin {
	@WrapOperation(
		method = "use",
		at = @At(
			value = "INVOKE",
			target = "Lcom/github/alexthe666/alexsmobs/item/ItemCosmicCodBucket;getEmptySuccessItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"
		)
	)
	private ItemStack stacking$keepRestOfStack(final ItemStack stack, final Player player, final Operation<ItemStack> original) {
		ItemStack result = original.call(stack, player);
		if (stack.getCount() > 1 && !player.hasInfiniteMaterials()) {
			return ItemUtils.createFilledResult(stack, player, result, false);
		}
		return result;
	}
}
