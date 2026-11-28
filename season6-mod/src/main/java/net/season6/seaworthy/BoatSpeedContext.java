package net.season6.seaworthy;

/**
 * Boat speed for Seaworthy tiers, plus the in-water flag set by AbstractBoatMixin during controlBoat.
 */
public final class BoatSpeedContext {
	/**
	 * Forward speed multiplier per tier (index = Seaworthy tier: 0 none, 1 copper, 2 gold, 3 iron,
	 * 4 diamond, 5 netherite). A vanilla boat does ~8 blocks/s on water; creative flight is ~11,
	 * sprint-flying ~22. Gold is faster than iron but less durable (armour stays in Seaworthy's config).
	 */
	private static final double[] SPEED = {
			1.0,  // vanilla        ~8  b/s
			1.3,  // copper         ~10 b/s
			2.2,  // gold           ~18 b/s (faster than iron, less durable)
			1.7,  // iron           ~14 b/s
			3.2,  // diamond        ~26 b/s, faster than creative sprint-flying
			5.0,  // netherite      ~40 b/s
	};

	/** Set by AbstractBoatMixin for the duration of AbstractBoat.controlBoat. Defaults to true for HUD callers. */
	public static volatile boolean inWater = true;

	public static double speedFor(int tier) {
		return SPEED[Math.max(0, Math.min(tier, SPEED.length - 1))];
	}

	private BoatSpeedContext() {}
}
