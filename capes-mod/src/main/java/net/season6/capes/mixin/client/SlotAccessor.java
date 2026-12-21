package net.season6.capes.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.inventory.Slot;

/** The creative screen's wrapper of the cape slot is moved where it belongs every frame (slot positions are client only). */
@Mixin(Slot.class)
public interface SlotAccessor {
	@Mutable
	@Accessor("x")
	void capes$setX(int x);

	@Mutable
	@Accessor("y")
	void capes$setY(int y);
}
