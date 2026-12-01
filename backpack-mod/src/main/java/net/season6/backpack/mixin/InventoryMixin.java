package net.season6.backpack.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.season6.backpack.Backpack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Inventory.class)
abstract class InventoryMixin {
	/**
	 * Items handed back to the player when a screen closes (crafting grid, anvil, villager payment slots...) that don't
	 * fit in the inventory go into the backpack before anything is dropped, like picked-up items. Matters most for
	 * villager trading, whose payment can now come from the backpack.
	 */
	@WrapOperation(
		method = "placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;Z)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;drop(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/entity/item/ItemEntity;")
	)
	private ItemEntity backpack$overflowIntoBackpack(final Player player, final ItemStack stack, final boolean randomly, final Operation<ItemEntity> original) {
		if (player instanceof ServerPlayer serverPlayer && !stack.isEmpty()) {
			ItemStack remainder = Backpack.get(serverPlayer).addItem(stack.copy());
			stack.setCount(remainder.getCount());
			if (stack.isEmpty()) {
				return null;
			}
		}
		return original.call(player, stack, randomly);
	}
}
