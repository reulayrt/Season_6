package net.season6.backpack.mixin;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractContainerMenu.class)
public interface AbstractContainerMenuAccessor {
	@Invoker("addSlot")
	Slot backpack$addSlot(Slot slot);

	@Invoker("moveItemStackTo")
	boolean backpack$moveItemStackTo(ItemStack stack, int startSlot, int endSlot, boolean backwards);
}
