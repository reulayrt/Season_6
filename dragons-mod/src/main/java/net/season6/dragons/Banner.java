package net.season6.dragons;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * The dragon fights' titles (1.22.0) carry a marker in their style (an insertion: only used by shift-clicking chat, so
 * harmless) so clients with the mod draw them smaller than vanilla's 4x title / 2x subtitle ({@code client.Titles}).
 */
public final class Banner {
	public static final String MARK = "dragons:banner";

	private Banner() {}

	public static MutableComponent mark(Component c) {
		return c.copy().withStyle(s -> s.withInsertion(MARK));
	}

	public static boolean isMarked(Component c) {
		return c != null && MARK.equals(c.getStyle().getInsertion());
	}
}
