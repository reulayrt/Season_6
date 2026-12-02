package net.season6.lumen.block;

/**
 * Client-side cap on live haze particles (all fog machines together). Haze shares vanilla's quad
 * particle group (16,384 max, random refusals above 12,288), so a room full of fog machines must not
 * starve other particles. Counts what was spawned in the last {@link #WINDOW} ticks (longer than a
 * haze particle lives), so refused or unloaded particles never leak out of the count.
 */
final class HazeBudget {
	static final int MAX = 8000;
	static final int WINDOW = 730;
	private static final int[] PER_TICK = new int[1024];
	private static long last = Long.MIN_VALUE;
	private static int total;

	static boolean take(long gameTime) {
		if (last == Long.MIN_VALUE || gameTime < last || gameTime - last >= PER_TICK.length) {
			java.util.Arrays.fill(PER_TICK, 0);
			total = 0;
			last = gameTime;
		}
		while (last < gameTime) {
			last++;
			int expired = (int) ((last - WINDOW) & (PER_TICK.length - 1));
			total -= PER_TICK[expired];
			PER_TICK[expired] = 0;
		}
		if (total >= MAX) return false;
		PER_TICK[(int) (gameTime & (PER_TICK.length - 1))]++;
		total++;
		return true;
	}

	private HazeBudget() {}
}
