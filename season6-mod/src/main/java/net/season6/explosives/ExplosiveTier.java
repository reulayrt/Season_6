package net.season6.explosives;

/**
 * The explosive ladder. TNT is vanilla (power 4, damage x1); every tier is TNT scaled by numbers,
 * not "several TNT side by side":
 *
 *   tier        power ("radius")  damage    fuse
 *   Super TNT    8                 2x TNT    4 s
 *   C4          16                 4x TNT    4 s
 *   Grenade     32                 8x TNT    5 s after the throw
 *   Bomb       128                32x TNT   10 s
 *
 * Power works like vanilla's explosion power: it is the ray strength that digs through blocks (so
 * crater size in any material scales with it) and damage reaches 2 x power blocks, as with TNT.
 * Entity damage is vanilla's TNT formula evaluated at the same relative distance, times the
 * multiplier, so it is exactly N x what a single TNT does at the matching spot.
 */
public enum ExplosiveTier {
	SUPER_TNT(8.0F, 2.0F, 80, true, 0, 160),
	C4(16.0F, 4.0F, 80, true, 0, 256),
	GRENADE(32.0F, 8.0F, 100, false, 6, 512),
	BOMB(128.0F, 32.0F, 200, false, 3, -1);

	/** Vanilla TNT: power 4, so damage reach (diameter) 8. */
	private static final double TNT_DIAMETER = 8.0;

	private final float radius;
	private final float damageMultiplier;
	private final int fuse;
	private final boolean vanillaDrops;
	private final int waveSpeed;
	private final int fxRange;

	ExplosiveTier(float radius, float damageMultiplier, int fuse, boolean vanillaDrops, int waveSpeed, int fxRange) {
		this.radius = radius;
		this.damageMultiplier = damageMultiplier;
		this.fuse = fuse;
		this.vanillaDrops = vanillaDrops;
		this.waveSpeed = waveSpeed;
		this.fxRange = fxRange;
	}

	/** Explosion power, the "blast radius" (TNT = 4). */
	public float radius() {
		return radius;
	}

	public float damageMultiplier() {
		return damageMultiplier;
	}

	/** Fuse in ticks once lit (grenade: from the throw). */
	public int fuse() {
		return fuse;
	}

	/**
	 * true: blocks break exactly like a vanilla TNT explosion (drops follow the tntExplosionDropDecay
	 * gamerule). false: blocks are vaporized (no drops; containers still spill), which keeps a
	 * 100k-block crater from flooding the server with item entities.
	 */
	public boolean vanillaDrops() {
		return vanillaDrops;
	}

	/** Shockwave speed in blocks per tick for spreading block destruction; 0 = all at once like TNT. */
	public int waveSpeed() {
		return waveSpeed;
	}

	/** Players within this many blocks get the explosion effects; -1 = everyone in the dimension. */
	public int fxRange() {
		return fxRange;
	}

	/**
	 * Vanilla ExplosionDamageCalculator.getEntityDamageAmount for TNT, at the same relative distance
	 * (distance / reach) and exposure, times the tier multiplier.
	 *
	 * @param relativeDistance distance to the center divided by the damage reach (2 x radius), 0..1
	 * @param exposure fraction of the entity the blast can see (vanilla getSeenPercent), 0..1
	 */
	public float entityDamage(double relativeDistance, float exposure) {
		double impact = (1.0 - relativeDistance) * exposure;
		return (float) (damageMultiplier * ((impact * impact + impact) / 2.0 * 7.0 * TNT_DIAMETER + 1.0));
	}

	public static ExplosiveTier byId(int id) {
		ExplosiveTier[] values = values();
		return values[Math.floorMod(id, values.length)];
	}
}
