package net.season6.backpack.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.season6.backpack.Backpack;
import net.season6.backpack.mixin.SlotAccessor;

/**
 * The backpack in storage screens (chests, shulker boxes, hoppers, dispensers): a chest-style panel with the title,
 * right of the window, ending just above the window's hotbar row (wide_hotbar puts its hotbar slots 10-15 there).
 * The window moves left so window + panel (+ wide_hotbar's tool column on the left) stay on screen.
 */
public final class StoragePanel {
	/** Panel height: chest header + 3 rows + bottom border. */
	public static final int HEIGHT = BackpackPanel.TOP_HEIGHT + BackpackPanel.BORDER_HEIGHT;
	private static final int GAP = 2;
	/** Space left free above the hotbar row for wide_hotbar's hotbar panel (its top border starts 8 above the row). */
	private static final int ABOVE_HOTBAR = 8 + GAP;
	/** wide_hotbar's tool column left of the window: 32 px + 2 px gap, plus 2 px margin. */
	private static final int LEFT_RESERVE = FabricLoader.getInstance().isModLoaded("wide_hotbar") ? 36 : 0;

	/** Implemented by every AbstractContainerScreen: how far the window was moved left of the centre (0 = not moved). */
	public interface Shifted {
		int backpack$windowShift();
	}

	private StoragePanel() {
	}

	/** leftPos for a storage screen of this width with the backpack panel on its right. */
	public static int leftPos(final int screenWidth, final int imageWidth) {
		int total = LEFT_RESERVE + imageWidth + GAP + BackpackPanel.WIDTH;
		return Math.max(LEFT_RESERVE, LEFT_RESERVE + (screenWidth - total) / 2);
	}

	/** y (relative to topPos) of the player's hotbar row in this menu, or -1. */
	public static int hotbarY(final AbstractContainerMenu menu) {
		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory && slot.getContainerSlot() == 0) {
				return slot.y;
			}
		}
		return -1;
	}

	/** Panel position relative to leftPos/topPos: {x, y}. */
	public static int[] position(final int imageWidth, final int hotbarY) {
		return new int[] {imageWidth + GAP, Math.max(0, hotbarY - ABOVE_HOTBAR - HEIGHT)};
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
}
