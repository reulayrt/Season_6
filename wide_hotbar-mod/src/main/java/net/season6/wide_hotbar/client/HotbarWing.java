package net.season6.wide_hotbar.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.mixin.SlotAccessor;

/**
 * The panel holding hotbar slots 10-15 in the inventory screens, attached to the right of the window at the height
 * of the hotbar row. If a 6-wide row doesn't fit on screen (e.g. recipe book open at a large GUI scale) it becomes
 * 3x2, then 2x3, then a single column, filled left to right and top to bottom with the last row on the hotbar row.
 * Drawn from pieces of the chest texture, like the backpack.
 */
public final class HotbarWing {
	private static final Identifier CHEST_TEXTURE = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final int BORDER = 7;
	private static final int GAP = 2;

	/** Panel position relative to the screen's leftPos/topPos, and how many columns it has (6 or 3). */
	public record Layout(int x, int y, int columns) {
		public int rows() {
			return WideHotbar.EXTRA_SIZE / this.columns;
		}

		public int width() {
			return BORDER + this.columns * 18 + BORDER;
		}

		public int height() {
			return BORDER + this.rows() * 18 + BORDER;
		}

		public int slotX(final int extra) {
			return this.x + BORDER + 1 + (extra % this.columns) * 18;
		}

		public int slotY(final int extra) {
			return this.y + BORDER + 1 + (extra / this.columns) * 18;
		}

		public boolean contains(final double mouseX, final double mouseY, final int leftPos, final int topPos) {
			double x = mouseX - leftPos;
			double y = mouseY - topPos;
			return x >= this.x && x < this.x + this.width() && y >= this.y && y < this.y + this.height();
		}
	}

	private HotbarWing() {
	}

	/** Widest shape first; the bottom row always sits on the window's hotbar row. */
	private static final int[] COLUMN_CHOICES = {6, 3, 2, 1};

	/** @param hotbarY the y of the window's hotbar slots (relative to topPos) */
	public static Layout layout(final int screenWidth, final int leftPos, final int imageWidth, final int hotbarY) {
		int x = imageWidth + GAP;
		int columns = 1;
		for (int choice : COLUMN_CHOICES) {
			if (leftPos + x + BORDER + choice * 18 + BORDER <= screenWidth) {
				columns = choice;
				break;
			}
		}
		int rows = WideHotbar.EXTRA_SIZE / columns;
		return new Layout(x, hotbarY - BORDER - 1 - (rows - 1) * 18, columns);
	}

	public static void place(final Slot slot, final Layout layout, final int extra) {
		SlotAccessor accessor = (SlotAccessor) slot;
		accessor.wide_hotbar$setX(layout.slotX(extra));
		accessor.wide_hotbar$setY(layout.slotY(extra));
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

	private static void blit(final GuiGraphicsExtractor graphics, final int x, final int y, final int u, final int v, final int width, final int height) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, CHEST_TEXTURE, x, y, (float) u, (float) v, width, height, 256, 256);
	}
}
