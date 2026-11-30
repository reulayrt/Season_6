package net.season6.wide_hotbar;

import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** A tool slot: only items in {@code #wide_hotbar:tool_slot}; shows a crossed pickaxe and sword while empty. */
public class ToolSlot extends Slot {
	/** assets/wide_hotbar/textures/gui/sprites/container/slot/tool.png */
	public static final Identifier EMPTY_ICON = Identifier.fromNamespaceAndPath(WideHotbar.MOD_ID, "container/slot/tool");

	public ToolSlot(final Container container, final int slot, final int x, final int y) {
		super(container, slot, x, y);
	}

	/** Also true for the creative screen's wrappers, which pass the icon through. */
	public static boolean isToolSlot(final Slot slot) {
		return slot instanceof ToolSlot || EMPTY_ICON.equals(slot.getNoItemIcon());
	}

	@Override
	public boolean mayPlace(final ItemStack stack) {
		return WideHotbar.isToolItem(stack);
	}

	@Override
	public Identifier getNoItemIcon() {
		return EMPTY_ICON;
	}
}
