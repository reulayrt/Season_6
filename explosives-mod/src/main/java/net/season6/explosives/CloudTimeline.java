package net.season6.explosives;

/**
 * Shape and timing of a Bomb's mushroom cloud, shared by the server (where it is dark enough for
 * monsters) and the client (what it looks like, how dark the sky gets), so both agree.
 *
 *   0-1.5 s    white flash, fireball
 *   0-30 s     cloud rises; the cap's top reaches 512 blocks above the bomb (4x the blast power)
 *   30-90 s    hangs, slowly spreading; underneath it is as dark as night
 *   90-120 s   thins out and fades away
 */
public final class CloudTimeline {
	public static final int LIFETIME = 2400;
	public static final int RISE_TICKS = 600;
	public static final int FADE_START = 1800;
	/** Height of the cap's top above the bomb once fully risen. */
	public static final double TOP_HEIGHT = 512.0;
	/** Darkness at or above this counts as night for mob spawning. */
	public static final float NIGHT_THRESHOLD = 0.5F;

	/** 0 → 1 as the cloud climbs (ease-out). */
	public static double rise(double age) {
		double t = Math.min(1.0, Math.max(0.0, age / RISE_TICKS));
		return 1.0 - Math.pow(1.0 - t, 3.0);
	}

	/** Height of the cap's center above the bomb. */
	public static double capHeight(double age) {
		return 40.0 + 395.0 * rise(age);
	}

	/** Half-thickness of the cap; capHeight + this = TOP_HEIGHT when risen. */
	public static double capThickness(double age) {
		return 22.0 + 55.0 * rise(age);
	}

	/** Cap radius: grows while rising, keeps spreading slowly afterwards. */
	public static double capRadius(double age) {
		double linger = Math.max(0.0, Math.min(age, LIFETIME) - RISE_TICKS) / (LIFETIME - RISE_TICKS);
		return 45.0 + 125.0 * rise(age) + 35.0 * linger;
	}

	/** Radius of the shadow on the ground (fully dark inside 75%, fading out to 110%). */
	public static double shadowRadius(double age) {
		return capRadius(age) * 1.15;
	}

	/** How dark it is under the cloud (0..1) at this age, before the distance falloff. */
	public static float darkness(double age) {
		if (age < 40 || age >= LIFETIME) return 0.0F;
		double in = Math.min(1.0, (age - 40) / 420.0);
		double out = age < FADE_START ? 1.0 : 1.0 - (age - FADE_START) / (LIFETIME - FADE_START);
		return (float) (smooth(in) * smooth(Math.max(0.0, out)));
	}

	/** Darkness at a horizontal distance from the bomb. */
	public static float darknessAt(double age, double horizontalDistance) {
		float d = darkness(age);
		if (d <= 0) return 0.0F;
		double r = shadowRadius(age);
		double f = horizontalDistance / r;
		if (f <= 0.75) return d;
		if (f >= 1.1) return 0.0F;
		return d * (float) smooth(1.0 - (f - 0.75) / 0.35);
	}

	/** The initial flash (0..1) at this age. */
	public static float flash(double age) {
		if (age >= 60) return 0.0F;
		if (age < 4) return 1.0F;
		return (float) Math.pow(1.0 - (age - 4) / 56.0, 2.0);
	}

	public static double smooth(double t) {
		t = Math.max(0.0, Math.min(1.0, t));
		return t * t * (3 - 2 * t);
	}

	private CloudTimeline() {}
}
