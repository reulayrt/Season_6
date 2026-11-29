package net.season6.explosives;

/** Tiny seeded value noise (trilinear, smoothstep), deterministic on server and client. */
public final class Noise {
	/** Smooth noise in 0..1. */
	public static double value(long seed, double x, double y, double z) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
		double fx = smooth(x - x0), fy = smooth(y - y0), fz = smooth(z - z0);
		double c000 = hash01(seed, x0, y0, z0), c100 = hash01(seed, x0 + 1, y0, z0);
		double c010 = hash01(seed, x0, y0 + 1, z0), c110 = hash01(seed, x0 + 1, y0 + 1, z0);
		double c001 = hash01(seed, x0, y0, z0 + 1), c101 = hash01(seed, x0 + 1, y0, z0 + 1);
		double c011 = hash01(seed, x0, y0 + 1, z0 + 1), c111 = hash01(seed, x0 + 1, y0 + 1, z0 + 1);
		double x00 = lerp(fx, c000, c100), x10 = lerp(fx, c010, c110);
		double x01 = lerp(fx, c001, c101), x11 = lerp(fx, c011, c111);
		return lerp(fz, lerp(fy, x00, x10), lerp(fy, x01, x11));
	}

	/** Hash of a lattice point in 0..1. */
	public static double hash01(long seed, int x, int y, int z) {
		long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
		h ^= h >>> 33;
		h *= 0xFF51AFD7ED558CCDL;
		h ^= h >>> 33;
		h *= 0xC4CEB9FE1A85EC53L;
		h ^= h >>> 33;
		return (h >>> 11) * 0x1.0p-53;
	}

	private static double smooth(double t) {
		return t * t * (3 - 2 * t);
	}

	private static double lerp(double t, double a, double b) {
		return a + t * (b - a);
	}

	private Noise() {}
}
