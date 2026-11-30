package net.season6.backpack.mixin;

import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Storage screens move the backpack slots to wherever the panel is drawn (slot positions only matter on the client). */
@Mixin(Slot.class)
public interface SlotAccessor {
	@Mutable
	@Accessor("x")
	void backpack$setX(int x);

	@Mutable
	@Accessor("y")
	void backpack$setY(int y);
}
