package net.season6.dragons.world;

import net.minecraft.util.RandomSource;
import net.season6.dragons.DragonKind;

/**
 * Where each dragon's lairs may stand (1.18.0; Logan: they were close to each other and to spawn, they should be in
 * different directions of the world and roughly 10,000-15,000 blocks away or more, so you really have to travel).
 * Every world gets, from its seed, a direction for each elemental dragon: a wedge {@link #HALF_WIDTH} either side of
 * it, the three 120° apart (so 30° of no lairs between two wedges), and a distance from the world centre its lairs
 * start at, {@link #MIN_DIST} plus up to {@link #EXTRA_DIST}. Outward from there the wedge has no end, so a map always
 * finds one. Vorgrath's lairs are in the Nether: the same direction, distances divided by 8 (a portal's scale), so
 * walking there through the Nether is the same trip as 10,000-13,000 blocks in the Overworld. The structure sets'
 * random spread still picks the spots inside the wedge; anything outside it is turned down before the lair's own
 * terrain checks, so {@code /locate}, maps and worldgen all agree.
 */
public final class LairZones {
	/** Nearest a wedge starts, in Overworld blocks from x 0, z 0. */
	public static final int MIN_DIST = 10000;
	/** Up to this much further, per world and dragon. */
	public static final int EXTRA_DIST = 3000;
	/** Half the wedge's width (45° = a quarter of the compass per dragon). */
	public static final double HALF_WIDTH = Math.toRadians(45.0);

	private LairZones() {}

	private static int index(DragonKind kind) {
		return switch (kind) {
			case GLACIUS -> 0;
			case MYTHRAX -> 1;
			case VORGRATH -> 2;
			case ENDER -> -1;
		};
	}

	/** The wedge's middle, radians, 0 = east (+x), π/2 = south (+z). */
	public static double angle(DragonKind kind, long seed) {
		RandomSource r = RandomSource.create(seed ^ 0x2D7A9E5B3C1F4A68L);
		double base = r.nextDouble() * Math.PI * 2.0;
		return base + index(kind) * Math.PI * 2.0 / 3.0;
	}

	/** Where its lairs start, in Overworld blocks (Vorgrath's divided by 8 in the Nether: {@link #minDist}). */
	public static int startDist(DragonKind kind, long seed) {
		RandomSource r = RandomSource.create(seed ^ (0x51A7E0B9D3C24F17L + index(kind) * 0x9E3779B97F4A7C15L));
		return MIN_DIST + r.nextInt(EXTRA_DIST + 1);
	}

	/** Its start distance in its own dimension's blocks. */
	public static int minDist(DragonKind kind, long seed) {
		int d = startDist(kind, seed);
		return kind == DragonKind.VORGRATH ? d / 8 : d;
	}

	public static boolean allowed(DragonKind kind, long seed, int x, int z) {
		if (index(kind) < 0) return false;
		double min = minDist(kind, seed);
		if ((double) x * x + (double) z * z < min * min) return false;
		double diff = Math.atan2(z, x) - angle(kind, seed);
		diff = Math.IEEEremainder(diff, Math.PI * 2.0);
		return Math.abs(diff) <= HALF_WIDTH;
	}

	/** "north-east" etc. for a direction (Minecraft: north = -z). */
	public static String compass(double angle) {
		String[] names = { "east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east" };
		double a = Math.IEEEremainder(angle, Math.PI * 2.0);
		if (a < 0) a += Math.PI * 2.0;
		return names[(int) Math.round(a / (Math.PI / 4.0)) % 8];
	}
}
