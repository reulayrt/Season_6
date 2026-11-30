package net.season6.wide_hotbar.mixin.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.client.SlotPanels;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Survival inventory screen: hotbar slots 10-15 on the right of the hotbar row; tool slots in one column of 6 on the
 * left, its last slot on the hotbar row (same as creative), left of the recipe book when that is open.
 */
@Mixin(InventoryScreen.class)
abstract class InventoryScreenMixin extends AbstractRecipeBookScreen<InventoryMenu> {
	/** y of the inventory window's hotbar row. */
	@Unique
	private static final int HOTBAR_Y = 142;

	private InventoryScreenMixin(final InventoryMenu menu, final RecipeBookComponent<?> recipeBook, final Inventory inventory, final Component title) {
		super(menu, recipeBook, inventory, title);
	}

	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void wide_hotbar$drawPanels(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		SlotPanels.Holder holder = (SlotPanels.Holder) this;
		int first = WideHotbar.firstMenuSlot(this.menu);
		SlotPanels.RecipeBookSide book = (SlotPanels.RecipeBookSide) this;
		if (first < 0 || book.wide_hotbar$bookCoversWindow()) {
			holder.wide_hotbar$setPanels(List.of());
			return;
		}
		SlotPanels.Layout wing = SlotPanels.hotbarWing(this.width, this.leftPos, this.imageWidth, HOTBAR_Y);
		SlotPanels.Layout tools = SlotPanels.toolColumn(this.leftPos, book.wide_hotbar$bookLeft(), HOTBAR_Y);
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			SlotPanels.place(this.menu.slots.get(first + i), wing, i);
		}
		for (int i = 0; i < WideHotbar.TOOL_SIZE; i++) {
			SlotPanels.place(this.menu.slots.get(first + WideHotbar.EXTRA_SIZE + i), tools, i);
		}
		holder.wide_hotbar$setPanels(List.of(wing, tools));
		SlotPanels.draw(graphics, wing, this.leftPos, this.topPos);
		SlotPanels.draw(graphics, tools, this.leftPos, this.topPos);
	}
}
