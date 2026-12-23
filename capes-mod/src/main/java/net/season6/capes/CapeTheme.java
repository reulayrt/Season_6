package net.season6.capes;

/**
 * The look of a cape beyond its texture. Loot capes are plain cloth ({@link #NONE}); the dragon capes are animated,
 * glow, shed particles and leave a trail while their wearer runs (client {@code CapeRenderer} / {@code CapeFx}).
 */
public enum CapeTheme {
	NONE,
	/** Glacius: pale ice blue with icicles, a cold glow, icy mist rolling off it and pouring from the icicles, a misty trail. */
	FROST,
	/** Vorgrath: a hem of flame tongues, the whole cape ablaze over its glowing cracks, fire coming off it, a trail of fire. */
	FIRE,
	/** Mythrax: a jagged hem, flickering yellow lightning veins, sparks, a crackling bolt of lightning as its trail. */
	STORM,
	/** The Ender Dragon: tendrils of void, a drifting nebula with stars, a ribbon of open space as its trail. */
	VOID;

	public boolean animated() {
		return this != NONE;
	}
}
