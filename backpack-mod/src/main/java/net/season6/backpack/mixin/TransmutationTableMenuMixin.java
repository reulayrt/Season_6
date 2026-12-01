package net.season6.backpack.mixin;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.season6.backpack.BackpackMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Alex's Mobs' transmutation table adds the player inventory last, with its own loop: append the backpack when a
 * constructor ends (the client one delegates to the server one; the second call does nothing). Skipped without Alex's
 * Mobs.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.inventory.MenuTransmutationTable")
abstract class TransmutationTableMenuMixin {
	@Inject(method = "<init>", at = @At("RETURN"), require = 0)
	private void backpack$addBackpackSlots(final CallbackInfo ci) {
		for (Slot slot : ((AbstractContainerMenu) (Object) this).slots) {
			if (slot.container instanceof Inventory inventory) {
				((BackpackMenu) this).backpack$appendSlots(inventory.player);
				return;
			}
		}
	}
}
