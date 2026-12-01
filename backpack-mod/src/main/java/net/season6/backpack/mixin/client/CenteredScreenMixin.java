package net.season6.backpack.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.screens.inventory.AbstractMountInventoryScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.BeaconScreen;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.client.gui.screens.inventory.CrafterScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.client.gui.screens.inventory.GrindstoneScreen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.season6.backpack.client.StoragePanel;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * These screens place their window picture, some widgets (trade buttons, the anvil's name box) and some click areas
 * (enchantment and trade rows) at the screen centre, {@code (width - imageWidth) / 2}, instead of at leftPos/topPos.
 * When the backpack panel moved the window, they read the screen as if it were bigger by twice the move, so the
 * centre lands on the moved window. Only the methods that use width/height for that are patched (checked with javap
 * for 26.2: every read in them is a centring).
 */
@Mixin({
	AbstractMountInventoryScreen.class,
	AnvilScreen.class,
	BeaconScreen.class,
	BrewingStandScreen.class,
	CrafterScreen.class,
	EnchantmentScreen.class,
	GrindstoneScreen.class,
	MerchantScreen.class
})
abstract class CenteredScreenMixin {
	@ModifyExpressionValue(
		method = {"extractBackground", "extractContents", "extractRedstone", "init", "mouseClicked", "subInit"},
		at = @At(value = "FIELD", target = "width:I", opcode = Opcodes.GETFIELD)
	)
	private int backpack$followWindowX(final int width) {
		return width + 2 * ((StoragePanel.Host) this).backpack$windowShiftX();
	}

	@ModifyExpressionValue(
		method = {"extractBackground", "extractContents", "extractRedstone", "init", "mouseClicked", "subInit"},
		at = @At(value = "FIELD", target = "height:I", opcode = Opcodes.GETFIELD)
	)
	private int backpack$followWindowY(final int height) {
		return height + 2 * ((StoragePanel.Host) this).backpack$windowShiftY();
	}
}
