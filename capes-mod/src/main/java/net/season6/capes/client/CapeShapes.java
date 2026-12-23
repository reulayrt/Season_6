package net.season6.capes.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.season6.capes.Capes;
import net.season6.capes.CapeType;

/**
 * The capes' outlines (gathered at the collar, their own hem), as {@code tools/make_assets.js} cut them out of the
 * textures: {@code assets/capes/cape_shapes.txt} lists, for each of the outer face's 64 rows, the runs of cloth among its
 * 40 columns. The renderer cuts the animated capes' glowing layers to them, so nothing glows where there is no cloth.
 */
public final class CapeShapes {
	public static final int COLUMNS = 40, ROWS = 64;
	/**
	 * Our capes are drawn on vanilla's cape box (10 × 16 pixels) scaled by these (Logan: a bit longer, towards the
	 * knees, and a little wider; 1.2.2: wider still, 1.25): the cape part's scale, set by {@code mixin.client.PlayerCapeModelMixin}, so the swing,
	 * the glowing layers and the outline all follow; the particles use the same size.
	 */
	public static final float WIDTH = 1.25F, LENGTH = 1.15F;
	/** Rows with the same runs are drawn together, at most this many (the layers' fades are worked out per run's ends). */
	private static final int MAX_RUN = 6;
	/** Width at the collar and how far down the cape falls open to its full width: the same curve as the asset tool's. */
	private static final double NECK = 0.5, TAPER_END = 0.62;

	/**
	 * A band of rows [y0, y1) of the face (0 = collar, 1 = the box's bottom) and its cloth as x pairs (0 = the texture's
	 * left, 1 = its right): x[0]..x[1], x[2]..x[3], ...
	 */
	public record Run(float y0, float y1, float[] x) {}

	/** A whole rectangle, for a cape with no outline on file. */
	private static final List<Run> FULL = List.of(new Run(0.0F, 1.0F, new float[] {0.0F, 1.0F}));
	private static final Map<String, List<Run>> SHAPES = load();

	private CapeShapes() {}

	public static List<Run> of(CapeType cape) {
		return SHAPES.getOrDefault(cape.id, FULL);
	}

	/** How much of its full width the cape is at s (0 = the collar, 1 = the hem). */
	public static double width(double s) {
		double t = Math.min(1.0, Math.max(0.0, s / TAPER_END));
		return NECK + (1.0 - NECK) * (1.0 - Math.pow(1.0 - t, 1.6));
	}

	private static Map<String, List<Run>> load() {
		Map<String, List<Run>> out = new HashMap<>();
		try (InputStream in = CapeShapes.class.getResourceAsStream("/assets/capes/cape_shapes.txt")) {
			if (in == null) {
				Capes.LOG.warn("Capes: cape_shapes.txt missing, the glowing layers aren't cut to the capes' outlines");
				return out;
			}
			BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			for (String line; (line = r.readLine()) != null; ) {
				line = line.strip();
				if (line.isEmpty() || line.startsWith("#")) continue;
				int sp = line.indexOf(' ');
				if (sp < 0) continue;
				String[] rows = line.substring(sp + 1).split("/", -1);
				if (rows.length != ROWS) continue;
				out.put(line.substring(0, sp), runs(rows));
			}
		} catch (IOException | RuntimeException e) {
			Capes.LOG.warn("Capes: couldn't read cape_shapes.txt", e);
		}
		return out;
	}

	private static List<Run> runs(String[] rows) {
		List<Run> out = new ArrayList<>();
		float[] prev = null;
		int from = 0;
		for (int y = 0; y <= ROWS; y++) {
			float[] cur = y < ROWS ? row(rows[y]) : null;
			if (prev != null && (cur == null || !Arrays.equals(prev, cur) || y - from >= MAX_RUN)) {
				if (prev.length > 0) out.add(new Run(from / (float) ROWS, y / (float) ROWS, prev));
				from = y;
			}
			if (prev == null) from = y;
			prev = cur;
		}
		return List.copyOf(out);
	}

	private static float[] row(String s) {
		if (s.isEmpty()) return new float[0];
		String[] spans = s.split(",");
		float[] x = new float[spans.length * 2];
		for (int i = 0; i < spans.length; i++) {
			int dash = spans[i].indexOf('-');
			x[i * 2] = Integer.parseInt(spans[i].substring(0, dash)) / (float) COLUMNS;
			x[i * 2 + 1] = Integer.parseInt(spans[i].substring(dash + 1)) / (float) COLUMNS;
		}
		return x;
	}
}
