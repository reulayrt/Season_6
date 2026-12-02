package net.season6.stacking.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.item.ItemInstance;
import net.season6.stacking.InstantPotions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * {@code getMaxStackSize} is a default method of {@link ItemInstance} (ItemStack and ItemStackTemplate don't override
 * it); every stack-size check (slots, containers, pickups, merging, creative, network validation) goes through it.
 */
@Mixin(ItemInstance.class)
interface ItemInstanceMixin {
	@ModifyReturnValue(method = "getMaxStackSize", at = @At("RETURN"))
	private int stacking$onePerSlotForInstantPotions(int original) {
		return original > 1 && InstantPotions.onePerSlot((ItemInstance) this) ? 1 : original;
	}
}
