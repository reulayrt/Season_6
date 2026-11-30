package net.season6.wide_hotbar.mixin;

import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Slot.class)
public interface SlotAccessor {
	@Invoker("onSwapCraft")
	void wide_hotbar$onSwapCraft(int count);

	/** Screens move the extra hotbar slots to where their panel fits (slot positions only matter on the client). */
	@Mutable
	@Accessor("x")
	void wide_hotbar$setX(int x);

	@Mutable
	@Accessor("y")
	void wide_hotbar$setY(int y);
}
