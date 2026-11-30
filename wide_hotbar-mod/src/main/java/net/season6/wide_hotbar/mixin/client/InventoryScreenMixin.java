package net.season6.wide_hotbar.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.client.HotbarWing;
import net.season6.wide_hotbar.client.WingHolder;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryScreen.class)
abstract class InventoryScreenMixin extends AbstractRecipeBookScreen<InventoryMenu> implements WingHolder {
	/** y of the inventory window's hotbar row. */
	@Unique
	private static final int HOTBAR_Y = 142;

	@Unique
	private HotbarWing.@Nullable Layout wide_hotbar$wing;

	private InventoryScreenMixin(final InventoryMenu menu, final RecipeBookComponent<?> recipeBook, final Inventory inventory, final Component title) {
		super(menu, recipeBook, inventory, title);
	}

	@Override
	public HotbarWing.@Nullable Layout wide_hotbar$getWing() {
		return this.wide_hotbar$wing;
	}

	/** Place slots 10-15 next to the hotbar row (follows the window when the recipe book opens) and draw their panel. */
	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void wide_hotbar$drawWing(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		int first = WideHotbar.firstMenuSlot(this.menu);
		if (first < 0) {
			this.wide_hotbar$wing = null;
			return;
		}
		HotbarWing.Layout wing = HotbarWing.layout(this.width, this.leftPos, this.imageWidth, HOTBAR_Y);
		this.wide_hotbar$wing = wing;
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			HotbarWing.place(this.menu.slots.get(first + i), wing, i);
		}
		HotbarWing.draw(graphics, wing, this.leftPos, this.topPos);
	}
}
