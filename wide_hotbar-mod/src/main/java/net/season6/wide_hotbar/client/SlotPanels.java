package net.season6.wide_hotbar.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.mixin.SlotAccessor;

/**
 * Panels for the added slots in the inventory screens, drawn from pieces of the chest texture like the backpack:
 * <ul>
 * <li>hotbar slots 10-15: attached to the right of the window on the hotbar row. If a 6-wide row doesn't fit on
 * screen (e.g. recipe book open at a high GUI scale) it becomes 3x2, then 2x3, then one column, filled left to right,
 * top to bottom, last row on the hotbar row;</li>
 * <li>tool slots 1-6: one column left of the window, its last slot on the hotbar row (and left of the recipe book's
 * tabs when the book is open).</li>
 * </ul>
 * Slot positions are set every frame ({@code Slot.x/y} made mutable by {@link SlotAccessor}).
 */
public final class SlotPanels {
	private static final Identifier CHEST_TEXTURE = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final int BORDER = 7;
	private static final int GAP = 2;
	/** Width of a one-column panel. */
	public static final int COLUMN_WIDTH = BORDER + 18 + BORDER;
	private static final int[] COLUMN_CHOICES = {6, 3, 2, 1};

	/** A panel relative to the screen's leftPos/topPos; slots fill it left to right, top to bottom. */
	public record Layout(int x, int y, int columns, int rows) {
		public int width() {
			return BORDER + this.columns * 18 + BORDER;
		}

		public int height() {
			return BORDER + this.rows * 18 + BORDER;
		}

		public int slotX(final int n) {
			return this.x + BORDER + 1 + (n % this.columns) * 18;
		}

		public int slotY(final int n) {
			return this.y + BORDER + 1 + (n / this.columns) * 18;
		}

		public boolean contains(final double mouseX, final double mouseY, final int leftPos, final int topPos) {
			double x = mouseX - leftPos;
			double y = mouseY - topPos;
			return x >= this.x && x < this.x + this.width() && y >= this.y && y < this.y + this.height();
		}

		/** A one-column panel whose first slot is at slot-y {@code firstSlotY}. */
		public static Layout column(final int x, final int firstSlotY, final int rows) {
			return new Layout(x, firstSlotY - BORDER - 1, 1, rows);
		}
	}

	/** Implemented by every AbstractContainerScreen through a mixin: the panels currently shown (empty = none). */
	public interface Holder {
		List<Layout> wide_hotbar$getPanels();

		void wide_hotbar$setPanels(List<Layout> panels);
	}

	/** Implemented by AbstractRecipeBookScreen. */
	public interface RecipeBookSide {
		/** Left edge (screen x) of the recipe book and its tabs when it sits beside the window, else MAX_VALUE. */
		int wide_hotbar$bookLeft();

		/** The book is open on a screen too narrow for both: it covers the window, so no panels. */
		boolean wide_hotbar$bookCoversWindow();
	}

	private SlotPanels() {
	}

	/** Hotbar slots 10-15. @param hotbarY the y of the window's hotbar slots (relative to topPos) */
	public static Layout hotbarWing(final int screenWidth, final int leftPos, final int imageWidth, final int hotbarY) {
		int x = imageWidth + GAP;
		int columns = 1;
		for (int choice : COLUMN_CHOICES) {
			if (leftPos + x + BORDER + choice * 18 + BORDER <= screenWidth) {
				columns = choice;
				break;
			}
		}
		int rows = WideHotbar.EXTRA_SIZE / columns;
		return new Layout(x, hotbarY - BORDER - 1 - (rows - 1) * 18, columns, rows);
	}

	/** x (relative to leftPos) of a tool column left of the window and of anything else there ({@code leftmost}, screen x). */
	public static int toolColumnX(final int leftPos, final int leftmost) {
		int screenX = Math.min(leftPos, leftmost) - GAP - COLUMN_WIDTH;
		return Math.max(screenX, 0) - leftPos;
	}

	/** The tool column: 6 slots, the last one on the hotbar row. */
	public static Layout toolColumn(final int leftPos, final int leftmost, final int hotbarY) {
		return Layout.column(toolColumnX(leftPos, leftmost), hotbarY - (WideHotbar.TOOL_SIZE - 1) * 18, WideHotbar.TOOL_SIZE);
	}

	public static void place(final Slot slot, final Layout layout, final int n) {
		SlotAccessor accessor = (SlotAccessor) slot;
		accessor.wide_hotbar$setX(layout.slotX(n));
		accessor.wide_hotbar$setY(layout.slotY(n));
	}

	public static void draw(final GuiGraphicsExtractor graphics, final Layout layout, final int leftPos, final int topPos) {
		int x = leftPos + layout.x();
		int y = topPos + layout.y();
		int inner = BORDER + layout.columns() * 18;
		int rightU = 176 - BORDER;
		// top border
		blit(graphics, x, y, 0, 0, inner, BORDER);
		blit(graphics, x + inner, y, rightU, 0, BORDER, BORDER);
		// slot rows (the chest's first row of slot frames)
		for (int row = 0; row < layout.rows(); row++) {
			int rowY = y + BORDER + row * 18;
			blit(graphics, x, rowY, 0, 17, inner, 18);
			blit(graphics, x + inner, rowY, rightU, 17, BORDER, 18);
		}
		// bottom border
		int bottomY = y + BORDER + layout.rows() * 18;
		blit(graphics, x, bottomY, 0, 222 - BORDER, inner, BORDER);
		blit(graphics, x + inner, bottomY, rightU, 222 - BORDER, BORDER, BORDER);
	}

	public static boolean anyContains(final List<Layout> panels, final double mouseX, final double mouseY, final int leftPos, final int topPos) {
		for (Layout panel : panels) {
			if (panel.contains(mouseX, mouseY, leftPos, topPos)) {
				return true;
			}
		}
		return false;
	}

	private static void blit(final GuiGraphicsExtractor graphics, final int x, final int y, final int u, final int v, final int width, final int height) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, CHEST_TEXTURE, x, y, (float) u, (float) v, width, height, 256, 256);
	}
}
