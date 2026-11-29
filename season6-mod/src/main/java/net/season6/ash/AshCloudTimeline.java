package net.season6.ash;

/**
 * Shape and timing of a volcanic ash cloud, shared by the server (where it is dark enough for
 * monsters) and the client (what it looks like, how dark the sky gets), so both agree.
 * Modelled on the explosives mod's CloudTimeline (Ayrton's Bomb mushroom cloud), but long-lived:
 *
 *   eruption       column rises ~260 blocks above the vent over 45 s and keeps feeding an ash
 *                  canopy that spreads out to ~380 blocks; darkness builds under it
 *   eruptionEnd    column fades out over a minute; the canopy stays
 *   end (morning)  canopy, darkness and ashfall thin out over a minute and the cloud is gone
 *
 * All ages are ticks since the cloud started. eruptionEnd / end are -1 until known.
 */
public final class AshCloudTimeline {
	public static final int RISE_TICKS = 900;
	/** Column fade after the eruption ends, and canopy fade at the end. */
	public static final int FADE_TICKS = 1200;
	/** Darkness at or above this counts as night for mob spawning. */
	public static final float NIGHT_THRESHOLD = 0.5F;

	/** 0 → 1 as the column climbs (ease-out). */
	public static double rise(double age) {
		double t = clamp01(age / RISE_TICKS);
		return 1.0 - Math.pow(1.0 - t, 3.0);
	}

	/** Height of the eruption column's top above the vent. */
	public static double columnTop(double age) {
		return 40.0 + 220.0 * rise(age);
	}

	/** Height of the ash canopy's middle above the vent. */
	public static double canopyHeight(double age) {
		return columnTop(age) - 15.0;
	}

	public static double canopyThickness(double age) {
		return 10.0 + 25.0 * rise(age);
	}

	/** Canopy radius: spreads fast at first, then keeps creeping outward. */
	public static double canopyRadius(double age) {
		return 50.0 + 330.0 * (1.0 - Math.exp(-age / 2400.0));
	}

	/** Radius of the dark area on the ground (fully dark inside 75%, fading out to 110%). */
	public static double shadowRadius(double age) {
		return canopyRadius(age) * 1.1;
	}

	/** 1 while erupting, fading to 0 over FADE_TICKS after the eruption ends. */
	public static double columnStrength(double age, int eruptionEnd) {
		if (eruptionEnd < 0 || age <= eruptionEnd) return 1.0;
		return 1.0 - smooth((age - eruptionEnd) / FADE_TICKS);
	}

	/** 1 until the end (morning), fading to 0 over FADE_TICKS after it. */
	public static double canopyStrength(double age, int end) {
		if (end < 0 || age <= end) return 1.0;
		return 1.0 - smooth((age - end) / FADE_TICKS);
	}

	public static boolean alive(double age, int end) {
		return end < 0 || age < end + FADE_TICKS;
	}

	/** How dark it is under the canopy (0..1) at this age, before the distance falloff. */
	public static float darkness(double age, int end) {
		if (age < 60 || !alive(age, end)) return 0.0F;
		return (float) (smooth((age - 60) / 600.0) * canopyStrength(age, end));
	}

	/** Darkness at a horizontal distance from the vent. */
	public static float darknessAt(double age, int end, double horizontalDistance) {
		float d = darkness(age, end);
		if (d <= 0) return 0.0F;
		double f = horizontalDistance / shadowRadius(age);
		if (f <= 0.75) return d;
		if (f >= 1.1) return 0.0F;
		return d * (float) smooth(1.0 - (f - 0.75) / 0.35);
	}

	public static double smooth(double t) {
		t = clamp01(t);
		return t * t * (3 - 2 * t);
	}

	private static double clamp01(double t) {
		return Math.max(0.0, Math.min(1.0, t));
	}

	private AshCloudTimeline() {}
}
