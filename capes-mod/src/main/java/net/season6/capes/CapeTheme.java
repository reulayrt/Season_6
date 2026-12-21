package net.season6.capes;

/**
 * The look of a cape beyond its texture. Loot capes are plain cloth ({@link #NONE}); the dragon capes are animated,
 * glow, shed particles and leave a trail while their wearer runs (client {@code CapeRenderer} / {@code CapeFx}).
 */
public enum CapeTheme {
	NONE,
	/** Glacius: icy mist rising off the cape, a misty trail with glints. */
	FROST,
	/** Vorgrath: smouldering cracks, flames licking up from the hem, a trail of fire and embers. */
	FIRE,
	/** Mythrax: flickering yellow lightning veins, sparks, an electric streak. */
	STORM,
	/** The Ender Dragon: dark matter, a drifting nebula with stars, a purple trail. */
	VOID;

	public boolean animated() {
		return this != NONE;
	}
}
