package net.season6.dragons.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.net.BoltPayload;

/**
 * Mythrax's lightning as each client draws it (never the vanilla bolt): jagged lines made by midpoint displacement,
 * drawn as camera-facing ribbons with a texture that is a white-hot core inside a golden glow (one ribbon per line, so
 * translucent sorting can't stripe it). Strikes from the sky keep their shape, fork into branches and flicker like a
 * real stroke (bright, dim, bright again, fading); arcs (charged players, dashes, the breath's sparks) take a new shape
 * every other tick, so they crackle. Bolts come from the server ({@link BoltPayload}) or are made here (the storm out
 * at sea, sparks round a ball of lightning).
 */
public final class Bolts {
	/** One ribbon to draw: points in world space, half-widths, colours (ARGB). */
	public record Line(Vec3[] pts, double[] hw, int[] col) {}

	private static final class Bolt {
		final Vec3 a, b;
		final float width;
		final int life, style;
		final long seed;
		int age;
		List<Vec3[]> shape;
		List<Double> widths;

		Bolt(Vec3 a, Vec3 b, float width, int life, int style, long seed) {
			this.a = a;
			this.b = b;
			this.width = width;
			this.life = Math.max(2, life);
			this.style = style;
			this.seed = seed;
		}
	}

	private static final List<Bolt> BOLTS = new ArrayList<>();
	private static List<Line> snapshot = List.of();

	private Bolts() {}

	public static boolean active() {
		return !BOLTS.isEmpty();
	}

	public static void add(BoltPayload p) {
		Vec3 a = new Vec3(p.x1(), p.y1(), p.z1()), b = new Vec3(p.x2(), p.y2(), p.z2());
		spawn(a, b, p.width(), p.life(), p.style(), p.seed());
		StormFx.onBolt(a, b, p.style());
	}

	/** A bolt made on this client. */
	public static void spawn(Vec3 a, Vec3 b, float width, int life, int style, long seed) {
		if (BOLTS.size() > 400) return;
		Bolt bolt = new Bolt(a, b, width, life, style, seed);
		shape(bolt, seed);
		BOLTS.add(bolt);
		rebuild();
	}

	public static void tick(Minecraft mc) {
		if (mc.level == null) {
			BOLTS.clear();
			snapshot = List.of();
			return;
		}
		if (mc.isPaused()) return;
		for (Iterator<Bolt> it = BOLTS.iterator(); it.hasNext(); ) {
			Bolt b = it.next();
			if (++b.age >= b.life) {
				it.remove();
				continue;
			}
			// arcs crackle: a new shape every other tick
			if (b.style == BoltPayload.ARC && b.age % 2 == 0) shape(b, b.seed + b.age * 7919L);
		}
		rebuild();
	}

	/** What to draw this frame (rebuilt each tick). */
	public static List<Line> lines() {
		return snapshot;
	}

	/** Brightness over a bolt's life: strikes flash, dim, flash again and fade; arcs flicker. */
	private static float brightness(Bolt b) {
		float k = b.age / (float) b.life;
		if (b.style == BoltPayload.ARC) return (0.75F + 0.25F * (float) Math.sin(b.age * 2.7 + b.seed)) * (1.0F - k * k);
		if (b.age <= 1) return 1.0F;
		float fade = (float) Math.sqrt(Math.max(0.0F, 1.0F - k));
		return (b.age % 3 == 2 ? 0.35F : 0.95F) * fade;
	}

	private static void rebuild() {
		List<Line> out = new ArrayList<>();
		for (Bolt b : BOLTS) {
			float bright = brightness(b);
			if (bright <= 0.01F) continue;
			for (int i = 0; i < b.shape.size(); i++) {
				Vec3[] pts = b.shape.get(i);
				boolean branch = i > 0;
				// branches go out sooner than the main stroke
				if (branch && b.style != BoltPayload.ARC && b.age > b.life * 0.6) continue;
				double w = b.widths.get(i);
				double[] hw = new double[pts.length];
				int[] col = new int[pts.length];
				for (int j = 0; j < pts.length; j++) {
					double u = j / (double) (pts.length - 1);
					// strikes come out of the clouds (faded at the top); branches thin out to their tips
					double fa = b.style == BoltPayload.ARC ? 1.0 : Math.min(1.0, u / 0.12 + (branch ? 1.0 : 0.0));
					double taper = branch ? 1.0 - 0.75 * u : 1.0;
					hw[j] = w * taper;
					int alpha = (int) (Math.min(1.0, fa) * bright * 255);
					col[j] = alpha << 24 | 0xFFFFFF;
				}
				out.add(new Line(pts, hw, col));
			}
		}
		snapshot = out;
	}

	/** The main stroke and (strikes) its branches. Ribbon half-widths include the glow round the core (the texture). */
	private static void shape(Bolt b, long seed) {
		Random r = new Random(seed);
		List<Vec3[]> lines = new ArrayList<>();
		List<Double> widths = new ArrayList<>();
		double len = b.a.distanceTo(b.b);
		double rough = b.style == BoltPayload.ARC ? 0.22 : 0.16;
		Vec3[] main = jag(b.a, b.b, rough, r);
		lines.add(main);
		double glow = b.width * 2.6;
		widths.add(glow);
		if (b.style != BoltPayload.ARC) {
			int branches = b.style == BoltPayload.COLOSSAL ? 6 + r.nextInt(4) : 2 + r.nextInt(3);
			Vec3 down = b.b.subtract(b.a).normalize();
			for (int k = 0; k < branches; k++) {
				int at = (int) (main.length * (0.12 + r.nextDouble() * 0.6));
				Vec3 from = main[Math.min(main.length - 1, at)];
				Vec3 out = new Vec3(r.nextGaussian(), r.nextGaussian() * 0.3, r.nextGaussian()).normalize();
				Vec3 dir = down.scale(0.8).add(out.scale(0.7)).normalize();
				double bl = len * (0.12 + r.nextDouble() * 0.25);
				lines.add(jag(from, from.add(dir.scale(bl)), 0.2, r));
				widths.add(glow * (0.35 + r.nextDouble() * 0.2));
			}
		}
		b.shape = lines;
		b.widths = widths;
	}

	/** A jagged line from a to b: segments halved, each midpoint pushed sideways by up to {@code rough} of its length. */
	public static Vec3[] jag(Vec3 a, Vec3 b, double rough, Random r) {
		double len = a.distanceTo(b);
		int levels = (int) Math.max(2, Math.min(7, Math.ceil(Math.log(Math.max(1.0, len / 0.9)) / Math.log(2))));
		List<Vec3> pts = new ArrayList<>();
		pts.add(a);
		pts.add(b);
		Vec3 axis = b.subtract(a);
		axis = axis.lengthSqr() < 1.0E-8 ? new Vec3(0, 1, 0) : axis.normalize();
		for (int l = 0; l < levels; l++) {
			List<Vec3> next = new ArrayList<>(pts.size() * 2);
			for (int i = 0; i + 1 < pts.size(); i++) {
				Vec3 p = pts.get(i), q = pts.get(i + 1);
				next.add(p);
				double seg = p.distanceTo(q);
				Vec3 off = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian());
				off = off.subtract(axis.scale(off.dot(axis)));
				next.add(p.lerp(q, 0.5).add(off.scale(seg * rough)));
			}
			next.add(pts.get(pts.size() - 1));
			pts = next;
		}
		return pts.toArray(new Vec3[0]);
	}
}
