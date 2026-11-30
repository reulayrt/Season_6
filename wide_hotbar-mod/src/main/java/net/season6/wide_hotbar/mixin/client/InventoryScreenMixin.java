package net.season6.wide_hotbar.mixin.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.client.SlotPanels;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Survival inventory screen: hotbar slots 10-15 on the right of the hotbar row; tool slots in a column on the left,
 * 1-3 beside the backpack's rows and 4-6 beside the main inventory's rows (without the backpack: all 6 ending at the
 * main inventory's bottom row).
 */
@Mixin(InventoryScreen.class)
abstract class InventoryScreenMixin extends AbstractRecipeBookScreen<InventoryMenu> implements SlotPanels.Holder {
	/** Vanilla InventoryMenu: main inventory rows start at slot 9, hotbar row at y 142. */
	@Unique
	private static final int HOTBAR_Y = 142;
	/** The backpack mod's slots: menu 46..72, rows starting at 46, 55, 64. */
	@Unique
	private static final int BACKPACK_FIRST = 46;
	@Unique
	private static final int BACKPACK_END = BACKPACK_FIRST + 27;

	@Unique
	private List<SlotPanels.Layout> wide_hotbar$panels = List.of();

	private InventoryScreenMixin(final InventoryMenu menu, final RecipeBookComponent<?> recipeBook, final Inventory inventory, final Component title) {
		super(menu, recipeBook, inventory, title);
	}

	@Override
	public List<SlotPanels.Layout> wide_hotbar$getPanels() {
		return this.wide_hotbar$panels;
	}

	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void wide_hotbar$drawPanels(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		int first = WideHotbar.firstMenuSlot(this.menu);
		SlotPanels.RecipeBookSide book = (SlotPanels.RecipeBookSide) this;
		if (first < 0 || book.wide_hotbar$bookCoversWindow()) {
			this.wide_hotbar$panels = List.of();
			return;
		}
		List<SlotPanels.Layout> panels = new ArrayList<>();

		SlotPanels.Layout wing = SlotPanels.hotbarWing(this.width, this.leftPos, this.imageWidth, HOTBAR_Y);
		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			SlotPanels.place(this.menu.slots.get(first + i), wing, i);
		}
		panels.add(wing);

		int toolFirst = first + WideHotbar.EXTRA_SIZE;
		int x = SlotPanels.toolColumnX(this.leftPos, book.wide_hotbar$bookLeft());
		int mainTop = this.menu.slots.get(InventoryMenu.INV_SLOT_START).y;
		if (this.wide_hotbar$hasBackpack()) {
			SlotPanels.Layout upper = SlotPanels.Layout.column(x, this.menu.slots.get(BACKPACK_FIRST).y, 3);
			SlotPanels.Layout lower = SlotPanels.Layout.column(x, mainTop, 3);
			for (int i = 0; i < 3; i++) {
				SlotPanels.place(this.menu.slots.get(toolFirst + i), upper, i);
				SlotPanels.place(this.menu.slots.get(toolFirst + 3 + i), lower, i);
			}
			panels.add(upper);
			panels.add(lower);
		} else {
			SlotPanels.Layout column = SlotPanels.Layout.column(x, mainTop + 2 * 18 - (WideHotbar.TOOL_SIZE - 1) * 18, WideHotbar.TOOL_SIZE);
			for (int i = 0; i < WideHotbar.TOOL_SIZE; i++) {
				SlotPanels.place(this.menu.slots.get(toolFirst + i), column, i);
			}
			panels.add(column);
		}

		this.wide_hotbar$panels = panels;
		for (SlotPanels.Layout panel : panels) {
			SlotPanels.draw(graphics, panel, this.leftPos, this.topPos);
		}
	}

	@Unique
	private boolean wide_hotbar$hasBackpack() {
		if (this.menu.slots.size() < BACKPACK_END) {
			return false;
		}
		Slot slot = this.menu.slots.get(BACKPACK_FIRST);
		return !(slot.container instanceof Inventory);
	}
}
