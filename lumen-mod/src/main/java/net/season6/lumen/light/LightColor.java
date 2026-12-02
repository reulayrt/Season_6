package net.season6.lumen.light;

import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;

/** 0xRRGGBB helpers. */
public final class LightColor {
	public static int scale(int rgb, double f) {
		f = Mth.clamp(f, 0.0, 1.0);
		int r = (int) Math.round(((rgb >> 16) & 255) * f), g = (int) Math.round(((rgb >> 8) & 255) * f), b = (int) Math.round((rgb & 255) * f);
		return (r << 16) | (g << 8) | b;
	}

	public static int lerp(int a, int b, double t) {
		t = Mth.clamp(t, 0.0, 1.0);
		int r = (int) Math.round(Mth.lerp(t, (a >> 16) & 255, (b >> 16) & 255));
		int g = (int) Math.round(Mth.lerp(t, (a >> 8) & 255, (b >> 8) & 255));
		int bl = (int) Math.round(Mth.lerp(t, a & 255, b & 255));
		return (r << 16) | (g << 8) | bl;
	}

	public static int hsv(double h, double s, double v) {
		return Mth.hsvToRgb((float) Mth.frac(h), (float) s, (float) v) & 0xFFFFFF;
	}

	/** Bright, saturated version of a dye colour (dye colours are muted). */
	public static int ofDye(DyeColor dye) {
		return switch (dye) {
			case WHITE -> 0xFFFFFF;
			case ORANGE -> 0xFF7A00;
			case MAGENTA -> 0xFF00FF;
			case LIGHT_BLUE -> 0x40C8FF;
			case YELLOW -> 0xFFE000;
			case LIME -> 0x70FF20;
			case PINK -> 0xFF70B0;
			case GRAY -> 0x606060;
			case LIGHT_GRAY -> 0xB0B0B0;
			case CYAN -> 0x00FFE0;
			case PURPLE -> 0x9020FF;
			case BLUE -> 0x2040FF;
			case BROWN -> 0xA05020;
			case GREEN -> 0x10C010;
			case RED -> 0xFF1010;
			case BLACK -> 0x000000;
		};
	}

	/** {hue, saturation, value}, each 0-1. */
	public static float[] toHsv(int rgb) {
		float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
		float h = 0;
		if (d > 0) {
			if (max == r) h = ((g - b) / d) % 6f;
			else if (max == g) h = (b - r) / d + 2f;
			else h = (r - g) / d + 4f;
			h /= 6f;
			if (h < 0) h += 1f;
		}
		return new float[] { h, max == 0 ? 0 : d / max, max };
	}

	public static String hex(int rgb) {
		return String.format("#%06X", rgb & 0xFFFFFF);
	}

	private LightColor() {}
}
