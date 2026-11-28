package net.season6.seaworthy;

/**
 * Set by AbstractBoatMixin for the duration of AbstractBoat.controlBoat.
 * Defaults to true so anything else asking for the speed multiplier (e.g. HUD) sees the tier value.
 */
public final class BoatSpeedContext {
	public static volatile boolean inWater = true;

	private BoatSpeedContext() {}
}
