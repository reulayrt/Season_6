package net.season6.backpack.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.season6.backpack.Backpack;
import net.season6.backpack.mixin.SlotAccessor;

/**
 * The backpack in every screen that shows the player inventory except the survival inventory itself (chests, furnaces,
 * anvil, enchanting table, brewing stand, villager trading...): a chest-style panel with the title, in one of two
 * places.
 * <ul>
 * <li>{@link #RIGHT}: right of the window, ending just above the window's hotbar row (wide_hotbar puts its hotbar slots
 * 10-15 there). The window moves left so window + panel (+ wide_hotbar's tool column on the left) stay on screen. Used
 * by storage screens always, and by the others when it fits.</li>
 * <li>{@link #ABOVE}: on top of the window, lined up with the inventory rows, like the survival inventory screen; the
 * window moves down by half the panel. Used by the recipe book screens (crafting table, furnaces: the open book takes
 * the room on the left) and by screens too wide for {@link #RIGHT} (villager trading on a narrow screen).</li>
 * </ul>
 */
public final class StoragePanel {
	public static final int NONE = 0;
	public static final int RIGHT = 1;
	public static final int ABOVE = 2;

	/** Panel height: chest header + 3 rows + bottom border. */
	public static final int HEIGHT = BackpackPanel.TOP_HEIGHT + BackpackPanel.BORDER_HEIGHT;
	private static final int GAP = 2;
	/** Space left free above the hotbar row for wide_hotbar's hotbar panel (its top border starts 8 above the row). */
	private static final int ABOVE_HOTBAR = 8 + GAP;
	/** wide_hotbar's tool column left of the window: 32 px + 2 px gap, plus 2 px margin. */
	private static final int LEFT_RESERVE = FabricLoader.getInstance().isModLoaded("wide_hotbar") ? 36 : 0;

	/** Implemented by every AbstractContainerScreen. */
	public interface Host {
		/** {@link #NONE}, {@link #RIGHT} or {@link #ABOVE}. */
		int backpack$layout();

		/** How far the window was moved right of where vanilla centres it (negative = left; 0 = not moved). */
		int backpack$windowShiftX();

		/** How far the window was moved down from where vanilla centres it. */
		int backpack$windowShiftY();

		/** Whether a point (screen coordinates; window at xo/yo) is on the backpack panel. */
		boolean backpack$panelContains(double mouseX, double mouseY, int xo, int yo);
	}

	private StoragePanel() {
	}

	/** Where the backpack goes in a screen whose menu has backpack slots. */
	public static int choose(final Object screen, final AbstractContainerMenu menu, final int width, final int height, final int imageWidth, final int imageHeight) {
		if (Backpack.isStorageMenu(menu)) {
			return RIGHT;
		}
		if (screen instanceof AbstractRecipeBookScreen<?>) {
			return ABOVE;
		}
		if (LEFT_RESERVE + imageWidth + GAP + BackpackPanel.WIDTH <= width || imageHeight + Backpack.PANEL_OFFSET > height) {
			return RIGHT;
		}
		return ABOVE;
	}

	/** leftPos for a window of this width with the backpack panel on its right. */
	public static int leftPos(final int screenWidth, final int imageWidth) {
		int total = LEFT_RESERVE + imageWidth + GAP + BackpackPanel.WIDTH;
		return Math.max(LEFT_RESERVE, LEFT_RESERVE + (screenWidth - total) / 2);
	}

	/** y (relative to topPos) of the player's hotbar row in this menu, or -1. */
	public static int hotbarY(final AbstractContainerMenu menu) {
		Slot slot = inventorySlot(menu, 0);
		return slot == null ? -1 : slot.y;
	}

	/**
	 * Panel position relative to leftPos/topPos, {x, y}, or null if the menu has no player inventory. {@code spaceRight}
	 * is the screen width right of leftPos: a {@link #RIGHT} panel that doesn't fit beside the window (a beacon on a
	 * small screen, where it doesn't fit above either) slides left over the window's edge to stay on screen.
	 */
	public static int[] position(final int layout, final AbstractContainerMenu menu, final int imageWidth, final int spaceRight) {
		if (layout == ABOVE) {
			// Lined up with the main inventory's columns (x 8 in most screens, 108 in villager trading).
			Slot firstMain = inventorySlot(menu, Inventory.SELECTION_SIZE);
			return new int[] {firstMain == null ? 0 : firstMain.x - Backpack.SLOT_X, -Backpack.PANEL_OFFSET};
		}
		int hotbarY = hotbarY(menu);
		if (layout != RIGHT || hotbarY < 0) {
			return null;
		}
		return new int[] {Math.min(imageWidth + GAP, spaceRight - BackpackPanel.WIDTH), Math.max(0, hotbarY - ABOVE_HOTBAR - HEIGHT)};
	}

	public static void placeSlots(final AbstractContainerMenu menu, final int first, final int[] panel) {
		for (int i = 0; i < Backpack.SIZE; i++) {
			SlotAccessor slot = (SlotAccessor) menu.slots.get(first + i);
			slot.backpack$setX(panel[0] + Backpack.SLOT_X + (i % 9) * 18);
			slot.backpack$setY(panel[1] + 18 + (i / 9) * 18);
		}
	}

	public static void draw(final GuiGraphicsExtractor graphics, final int x, final int y) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, BackpackPanel.CHEST_TEXTURE, x, y, 0.0F, 0.0F, BackpackPanel.WIDTH, BackpackPanel.TOP_HEIGHT, 256, 256);
		graphics.blit(
			RenderPipelines.GUI_TEXTURED,
			BackpackPanel.CHEST_TEXTURE,
			x,
			y + BackpackPanel.TOP_HEIGHT,
			0.0F,
			BackpackPanel.BORDER_V,
			BackpackPanel.WIDTH,
			BackpackPanel.BORDER_HEIGHT,
			256,
			256
		);
		graphics.text(Minecraft.getInstance().font, Backpack.TITLE, x + 8, y + 6, -12566464, false);
	}

	public static boolean contains(final double mouseX, final double mouseY, final int x, final int y) {
		return mouseX >= x && mouseX < x + BackpackPanel.WIDTH && mouseY >= y && mouseY < y + HEIGHT;
	}

	/** The menu slot showing this player inventory slot, or null. */
	private static Slot inventorySlot(final AbstractContainerMenu menu, final int inventorySlot) {
		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory && slot.getContainerSlot() == inventorySlot) {
				return slot;
			}
		}
		return null;
	}
}
