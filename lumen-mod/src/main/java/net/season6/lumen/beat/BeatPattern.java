package net.season6.lumen.beat;

import com.mojang.serialization.Codec;

/**
 * A beat machine's one-bar loop: 8 rows × 16 steps (sixteenth notes). Drum rows hold 0 / 1; the bass
 * and stab rows hold 0 or a note, the scale degree 1-8 of the machine's minor key. Stored as a
 * 128-character string ('0'-'8'), row by row.
 */
public final class BeatPattern {
	public static final int ROWS = 8, STEPS = 16;
	public static final int KICK = 0, SNARE = 1, CLAP = 2, HAT = 3, OPEN_HAT = 4, PERC = 5, BASS = 6, STAB = 7;
	public static final String[] ROW_KEYS = { "kick", "snare", "clap", "hat", "open_hat", "perc", "bass", "stab" };
	/** Natural minor, degrees 1-8 in semitones above the key. */
	public static final int[] MINOR = { 0, 2, 3, 5, 7, 8, 10, 12 };
	public static final String[] NOTE_NAMES = { "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B" };

	public static final Codec<BeatPattern> CODEC = Codec.STRING.xmap(BeatPattern::parse, BeatPattern::toString);

	private final byte[] cells = new byte[ROWS * STEPS];

	public static boolean melodic(int row) {
		return row == BASS || row == STAB;
	}

	public static int max(int row) {
		return melodic(row) ? 8 : 1;
	}

	public int get(int row, int step) {
		return cells[row * STEPS + step];
	}

	public void set(int row, int step, int value) {
		if (row < 0 || row >= ROWS || step < 0 || step >= STEPS) return;
		cells[row * STEPS + step] = (byte) Math.clamp(value, 0, max(row));
	}

	public void clear() {
		java.util.Arrays.fill(cells, (byte) 0);
	}

	public BeatPattern copy() {
		BeatPattern p = new BeatPattern();
		System.arraycopy(cells, 0, p.cells, 0, cells.length);
		return p;
	}

	/** Note name of scale degree {@code degree} (1-8) in {@code key} (0 = C). */
	public static String noteName(int key, int degree) {
		return NOTE_NAMES[(key + MINOR[Math.clamp(degree, 1, 8) - 1]) % 12];
	}

	public static BeatPattern parse(String s) {
		BeatPattern p = new BeatPattern();
		for (int i = 0; i < Math.min(s.length(), p.cells.length); i++) {
			char c = s.charAt(i);
			int v = c >= '0' && c <= '8' ? c - '0' : 0;
			p.set(i / STEPS, i % STEPS, v);
		}
		return p;
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder(cells.length);
		for (byte b : cells) sb.append((char) ('0' + b));
		return sb.toString();
	}

	// --- presets: one line per row, '.' = off, 'x' = hit, digits = note

	public static final String[] PRESET_KEYS = { "house", "techno", "trap", "breakbeat", "dnb" };
	private static final String[][] PRESETS = {
			{ "x...x...x...x...", "................", "....x.......x...", "..x...x...x...x.", "..............x.", "...x......x.....", "..1...1...1...5.", "1.......6......." },
			{ "x...x...x...x...", "................", "....x.......x...", "xxxxxxxxxxxxxxxx", "..x...x...x...x.", "..........x..x..", "..1...1...1...1.", "................" },
			{ "x.......x.x.....", "........x.......", "........x.......", "x.x.x.x.xxx.x.xx", "................", "......x.......x.", "1.......1.4.....", "................" },
			{ "x.....x...x.....", "....x.......x..x", "................", "x.x.x.x.x.x.x.x.", "......x.........", "..x.......x.....", "1.....1...3.....", "....5.......4..." },
			{ "x.........x.....", "....x.......x...", "................", "x.xxx.xxx.xxx.xx", "................", "......x.....x...", "1.........1.....", "1...........6..." } };

	public static BeatPattern preset(int index) {
		BeatPattern p = new BeatPattern();
		String[] rows = PRESETS[Math.floorMod(index, PRESETS.length)];
		for (int r = 0; r < ROWS; r++) {
			for (int s = 0; s < STEPS; s++) {
				char c = rows[r].charAt(s);
				p.set(r, s, c == 'x' ? 1 : c >= '1' && c <= '8' ? c - '0' : 0);
			}
		}
		return p;
	}
}
