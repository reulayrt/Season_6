package net.season6.backpack.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import net.season6.backpack.Backpack;

@Mixin(ItemEntity.class)
abstract class ItemEntityMixin {
	/** Picked-up items that don't fit in the inventory go into the backpack. */
	@WrapOperation(
		method = "playerTouch",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;add(Lnet/minecraft/world/item/ItemStack;)Z")
	)
	private boolean backpack$overflowIntoBackpack(final Inventory inventory, final ItemStack stack, final Operation<Boolean> original) {
		boolean added = original.call(inventory, stack);
		if (stack.isEmpty() || !(inventory.player instanceof ServerPlayer player)) {
			return added;
		}
		ItemStack remainder = Backpack.get(player).addItem(stack.copy());
		if (remainder.getCount() == stack.getCount()) {
			return added;
		}
		stack.setCount(remainder.getCount());
		return true;
	}
}
