package net.season6.wide_hotbar.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.inventory.AbstractMountInventoryMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.season6.wide_hotbar.ExtraMenuHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shift-click out of a chest / shulker box / hopper / horse or llama chest moves into "the rest of the menu"
 * ({@code slots.size()}): keep that the vanilla player inventory (+ backpack), not our slots appended after it.
 * (Shift-click from our slots still moves into the chest.) The other menus use fixed slot numbers.
 */
@Mixin({ChestMenu.class, ShulkerBoxMenu.class, HopperMenu.class, AbstractMountInventoryMenu.class})
abstract class StorageQuickMoveMixin {
	@ModifyExpressionValue(method = "quickMoveStack", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/NonNullList;size()I"))
	private int wide_hotbar$withoutAddedSlots(final int original) {
		int first = ((ExtraMenuHolder) this).wide_hotbar$getFirstExtraSlot();
		return first >= 0 ? Math.min(original, first) : original;
	}
}
