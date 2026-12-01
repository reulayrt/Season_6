package net.season6.stacking.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SolidBucketItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SolidBucketItem.class)
abstract class SolidBucketItemMixin {
	/**
	 * Placing powder snow from a bucket: the block placement has already taken one off the stack, then vanilla puts an
	 * empty bucket in the hand. With more left, keep them in hand and put the empty bucket into the inventory (dropped
	 * if it's full).
	 */
	@WrapOperation(
		method = "useOn",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/item/BucketItem;getEmptySuccessItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"
		)
	)
	private ItemStack stacking$keepRestOfStack(final ItemStack stack, final Player player, final Operation<ItemStack> original) {
		if (stack.isEmpty() || player.hasInfiniteMaterials()) {
			return original.call(stack, player);
		}
		ItemStack bucket = new ItemStack(Items.BUCKET);
		if (!player.getInventory().add(bucket)) {
			player.drop(bucket, false);
		}
		return stack;
	}
}
