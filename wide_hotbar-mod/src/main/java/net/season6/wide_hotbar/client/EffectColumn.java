package net.season6.wide_hotbar.client;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Where the status effect list goes in the inventory and creative screens. Vanilla puts it right of the window from
 * {@code topPos} down, 33 px per effect, and squeezes everything above 5 effects into 132 px (unreadable). Our hotbar
 * panel (slots 10-15) sits right of the window on the hotbar row, so the 5th effect already landed on it.
 * <p>
 * Here the list uses the whole free column right of the window: from the screen top down to the hotbar panel (or the
 * screen bottom without it). It starts at {@code topPos} like vanilla when everything fits below that, moves up as far
 * as needed otherwise, and only squeezes the spacing when even the whole column is too short.
 */
public final class EffectColumn {
	/** Height of one effect box (vanilla sprite). */
	private static final int BOX = 32;
	/** Vanilla's distance between boxes. */
	private static final int STEP = 33;
	private static final int MARGIN = 2;

	/** Top of the first box (screen y) and the distance between boxes. */
	public record Placement(int top, int step) {
	}

	private EffectColumn() {
	}

	/**
	 * @param panels the screen's wide_hotbar panels this frame (relative to leftPos/topPos), may be empty
	 * @param imageWidth panels at or right of it are right of the window, where the effect list is
	 */
	public static Placement place(final int screenHeight, final int topPos, final int imageWidth, final List<SlotPanels.Layout> panels, final int count) {
		SlotPanels.Layout wing = rightPanel(panels, imageWidth);
		int bottom = wing != null ? topPos + wing.y() - MARGIN : screenHeight - MARGIN;
		int top = MARGIN;
		int needed = (Math.max(count, 1) - 1) * STEP + BOX;
		if (topPos + needed <= bottom) {
			return new Placement(topPos, STEP);
		}
		if (top + needed <= bottom) {
			return new Placement(bottom - needed, STEP);
		}
		int step = count > 1 ? Math.max(1, (bottom - top - BOX) / (count - 1)) : STEP;
		return new Placement(top, step);
	}

	private static SlotPanels.@Nullable Layout rightPanel(final List<SlotPanels.Layout> panels, final int imageWidth) {
		for (SlotPanels.Layout panel : panels) {
			if (panel.x() >= imageWidth) {
				return panel;
			}
		}
		return null;
	}
}
