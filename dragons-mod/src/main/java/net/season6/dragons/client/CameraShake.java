package net.season6.dragons.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/**
 * Camera shake for the bosses' big moments (Vorgrath's phase change: a growing tremor while she channels, a jolt when
 * she bursts and when she crashes down). {@link #shake} raises it, it dies away by itself; {@code mixin.client.CameraMixin}
 * jitters the view by it (the explosives mod does the same for its blasts; both add up). Also a quick screen flash
 * ({@link #flash}, drawn over the HUD).
 */
public final class CameraShake {
	/** Strongest jitter (degrees) at strength 1. */
	public static final float MAX_DEGREES = 3.0F;
	private static float shake, shakePrev, flash, flashPrev;
	private static int flashColour = 0xFFFFFF;

	private CameraShake() {}

	/** At least this strength (0 - 1.5) now. */
	public static void shake(float strength) {
		shake = Math.min(1.5F, Math.max(shake, strength));
	}

	/** A flash of this colour, at least this strong (0 - 1), fading over about half a second. */
	public static void flash(float strength, int rgb) {
		if (strength <= flash) return;
		flash = flashPrev = Math.min(1.0F, strength);
		flashColour = rgb;
	}

	public static void tick(Minecraft mc) {
		shakePrev = shake;
		flashPrev = flash;
		if (mc.isPaused()) return;
		shake *= 0.92F;
		if (shake < 0.01F) shake = 0.0F;
		flash *= 0.8F;
		if (flash < 0.01F) flash = 0.0F;
	}

	/** The flash over the whole screen (HUD element). */
	public static void renderFlash(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float f = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), flashPrev, flash);
		if (f <= 0.003F) return;
		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), ARGB.color((int) (Mth.clamp(f, 0.0F, 1.0F) * 255), flashColour));
	}

	public static float amount(float partialTick) {
		return Mth.lerp(partialTick, shakePrev, shake);
	}
}
