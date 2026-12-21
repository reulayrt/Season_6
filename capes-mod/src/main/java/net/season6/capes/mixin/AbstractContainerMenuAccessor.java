package net.season6.capes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

@Mixin(AbstractContainerMenu.class)
public interface AbstractContainerMenuAccessor {
	@Invoker("addSlot")
	Slot capes$addSlot(Slot slot);

	@Invoker("moveItemStackTo")
	boolean capes$moveItemStackTo(ItemStack stack, int startSlot, int endSlot, boolean backwards);
}
