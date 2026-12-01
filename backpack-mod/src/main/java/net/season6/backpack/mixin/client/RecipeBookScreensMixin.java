package net.season6.backpack.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.screens.inventory.AbstractFurnaceScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.season6.backpack.client.StoragePanel;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Crafting table and furnaces put the recipe book button (and the crafting table its window picture) at the screen's
 * vertical centre instead of topPos: follow the window when the backpack panel above it moved it down. Their x already
 * follows leftPos (the recipe book moves the window sideways).
 */
@Mixin({CraftingScreen.class, AbstractFurnaceScreen.class})
abstract class RecipeBookScreensMixin {
	@ModifyExpressionValue(
		method = {"extractBackground", "getRecipeBookButtonPosition"},
		at = @At(value = "FIELD", target = "height:I", opcode = Opcodes.GETFIELD)
	)
	private int backpack$followWindowY(final int height) {
		return height + 2 * ((StoragePanel.Host) this).backpack$windowShiftY();
	}
}
