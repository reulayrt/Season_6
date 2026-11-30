package net.season6.backpack.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.Identifier;
import net.season6.backpack.Backpack;

/** Shared numbers for drawing the backpack panel above the survival inventory screen. */
public final class BackpackPanel {
	public static final Identifier CHEST_TEXTURE = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	public static final int WIDTH = 176;
	/** Chest header + 3 rows of slots, taken from the top of the chest texture. */
	public static final int TOP_HEIGHT = 17 + 3 * 18;
	/** Bottom border strip, taken from the bottom of the chest texture. */
	public static final int BORDER_V = 215;
	public static final int BORDER_HEIGHT = 7;
	/** The whole screen moves down by half the panel so panel + inventory stay centred. */
	public static final int SCREEN_SHIFT = Backpack.PANEL_OFFSET / 2;

	private BackpackPanel() {
	}

	public static boolean isShownOn(final Screen screen) {
		return screen instanceof InventoryScreen inventoryScreen && Backpack.menuHasBackpack(inventoryScreen.getMenu());
	}
}
