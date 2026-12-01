package net.season6.railworks.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.season6.railworks.CartPhysics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** A broken Momentum cart drops its item enchanted again. */
@Mixin(VehicleEntity.class)
public abstract class VehicleEntityMixin {
	@ModifyArg(method = "destroy(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/Item;)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/VehicleEntity;spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/item/ItemEntity;"),
			index = 1)
	private ItemStack railworks$keepMomentum(ItemStack stack) {
		if ((Object) this instanceof AbstractMinecart cart) return CartPhysics.toItem(((Entity) cart).level().registryAccess(), cart, stack);
		return stack;
	}
}
