package net.season6.dragons.client;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.season6.dragons.Banner;

/** Title sizes (1.22.0, {@code mixin.client.HudTitleMixin}). */
public final class Titles {
	/** The dragon fights' title and subtitle scale (vanilla: 4 and 2). */
	public static final float TITLE = 2.5F, SUBTITLE = 1.25F;
	/** Share of the screen's width a title may take. */
	private static final float FIT = 0.86F;

	private Titles() {}

	public static boolean isOurs(Component c) {
		return Banner.isMarked(c);
	}

	/** {@code want}, or less so {@code text} fits the screen (never more than vanilla's {@code vanilla}). */
	public static float scale(Font font, Component text, float vanilla, float want, int guiWidth) {
		float s = Math.min(vanilla, want);
		if (text == null) return s;
		int w = font.width(text);
		if (w <= 0) return s;
		return Math.max(0.5F, Math.min(s, guiWidth * FIT / w));
	}
}
