package net.season6.capes.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.season6.capes.CapeTheme;
import net.season6.capes.Capes;

/**
 * The storm and dark matter capes' trails, drawn as their element rather than as particles. Behind the Stormcloak: a bolt
 * of lightning along the path the hem took over the last third of a second, jagged afresh every other tick, forking,
 * flickering (vanilla's additive lightning layer: a golden glow, a yellow body and a white-hot core; under a shader pack,
 * which draws that layer plain white, a textured ribbon tinted yellow). Behind the Dark Matter Cape: a ribbon of open
 * space along the last three quarters of a second, as wide as the cape at the hem and tapering off, dark with drifting
 * nebula and stars, rimmed in violet, its stars fixed along the path. {@link CapeFx} records the hem's path every tick
 * while the wearer runs or goes fast; the player's renderer draws it ({@code mixin.client.LivingEntityRendererMixin}),
 * the newest end at the hem where the player is drawn this frame, so it never lags behind them.
 */
public final class CapeTrails {
	/** How long a point of the path stays in the trail (ticks). */
	private static final int BOLT_LIFE = 7, VOID_LIFE = 15;
	/** Above this many blocks between two ticks it's a teleport: the trail starts again. */
	private static final double JUMP = 6.0;
	/** Glow half-width of the bolt at the hem and at its tail. */
	private static final double BOLT_HEAD = 0.16, BOLT_TAIL = 0.06;
	/** Half-width of the space ribbon at the hem and at its tail; blocks of path per repeat of its texture. */
	private static final double VOID_HEAD = 0.27, VOID_TAIL = 0.04, VOID_TILE = 2.4;
	/** Trails fade out within this distance of the camera, so a trail rushing past a chase camera doesn't fill the screen. */
	private static final double NEAR = 2.2;
	private static final int SHADER_TINT = 0xFFE680;
	private static final Identifier VOID_TEX = Capes.id("textures/entity/cape/void_trail.png"), BOLT_TEX = Capes.id("textures/entity/cape/bolt_trail.png");

	private record Pt(Vec3 at, int tick, double dist) {}

	private static final class Trail {
		final ArrayDeque<Pt> pts = new ArrayDeque<>();
		CapeTheme theme;
		/** Hem minus the player's position at the last tick: where the newest end goes this frame. */
		Vec3 offset = Vec3.ZERO;
		boolean active;
		int seen;
		double dist;
	}

	private static final Map<Integer, Trail> TRAILS = new HashMap<>();
	private static int clock;

	private CapeTrails() {}

	/** Every client tick, before {@link CapeFx} records this tick's points: old points go, trails of players gone too. */
	static void tick() {
		clock++;
		for (Iterator<Trail> it = TRAILS.values().iterator(); it.hasNext(); ) {
			Trail t = it.next();
			int life = life(t.theme);
			while (!t.pts.isEmpty() && clock - t.pts.peekFirst().tick() > life) t.pts.removeFirst();
			if (clock - t.seen > 2) {
				t.active = false;
				if (t.pts.isEmpty()) it.remove();
			}
		}
	}

	static void clear() {
		TRAILS.clear();
	}

	/** Whether this theme leaves a trail drawn here (the others leave particles). */
	static boolean draws(CapeTheme theme) {
		return theme == CapeTheme.STORM || theme == CapeTheme.VOID;
	}

	/** {@link CapeFx}, every tick, for a player wearing a storm or void cape: their hem, and whether it is trailing. */
	static void record(AbstractClientPlayer p, CapeTheme theme, Vec3 hem, boolean trailing) {
		Trail t = TRAILS.computeIfAbsent(p.getId(), k -> new Trail());
		if (t.theme != theme) {
			t.pts.clear();
			t.theme = theme;
		}
		t.seen = clock;
		t.offset = hem.subtract(p.position());
		t.active = trailing;
		if (!trailing) return;
		Pt last = t.pts.peekLast();
		if (last != null && last.at().distanceToSqr(hem) > JUMP * JUMP) {
			t.pts.clear();
			last = null;
		}
		if (last != null) t.dist += last.at().distanceTo(hem);
		t.pts.addLast(new Pt(hem, clock, t.dist));
	}

	private static int life(CapeTheme theme) {
		return theme == CapeTheme.STORM ? BOLT_LIFE : VOID_LIFE;
	}

	/** Draws a player's trail; the pose is at the player's render position (the renderer's submit, before it turns). */
	public static void submit(AvatarRenderState s, PoseStack pose, SubmitNodeCollector c, CameraRenderState camera) {
		Trail t = TRAILS.get(s.id);
		if (t == null || t.pts.isEmpty() || !draws(t.theme)) return;
		float partial = s.ageInTicks - Mth.floor(s.ageInTicks);
		Vec3 base = new Vec3(s.x, s.y, s.z);
		// the recorded path (relative to the player as drawn), oldest first; while trailing, the newest recorded point is
		// ahead of where the player is drawn this frame, so the hem as drawn takes its place
		List<Vec3> path = new ArrayList<>();
		List<Float> age = new ArrayList<>();
		List<Double> dist = new ArrayList<>();
		List<Integer> ticks = new ArrayList<>();
		int n = t.pts.size(), i = 0;
		Pt prev = null;
		for (Pt pt : t.pts) {
			if (t.active && i == n - 1 && n > 1) break;
			path.add(pt.at().subtract(base));
			age.add(clock - pt.tick() + partial);
			dist.add(pt.dist());
			ticks.add(pt.tick());
			prev = pt;
			i++;
		}
		if (t.active && prev != null) {
			Vec3 head = t.offset;
			path.add(head);
			age.add(0.0F);
			dist.add(prev.dist() + prev.at().subtract(base).distanceTo(head));
			ticks.add(clock + 1);
		}
		if (path.size() < 2) return;
		Vec3 cam = camera.pos.subtract(base);
		int life = life(t.theme);
		if (t.theme == CapeTheme.STORM) bolt(c, pose, s.id, path, age, ticks, cam, life);
		else space(c, pose, path, age, dist, cam, life, s.ageInTicks);
	}

	// ------------------------------------------------------------------------------------------------------ lightning

	private static void bolt(SubmitNodeCollector c, PoseStack pose, int id, List<Vec3> path, List<Float> age, List<Integer> ticks, Vec3 cam, int life) {
		int frame = clock / 2;
		Random flick = new Random(id * 92821L + frame * 31L);
		// lightning flickers: mostly bright, now and then it dips, now and then it flares
		float bright = flick.nextFloat() < 0.15F ? 0.45F : flick.nextFloat() < 0.2F ? 1.0F : 0.8F + 0.15F * flick.nextFloat();
		List<Vec3> pts = new ArrayList<>();
		List<Double> hw = new ArrayList<>();
		List<Integer> col = new ArrayList<>();
		for (int k = 0; k + 1 < path.size(); k++) {
			Vec3 a = path.get(k), b = path.get(k + 1);
			float ka = fade(age.get(k), life), kb = fade(age.get(k + 1), life);
			double len = a.distanceTo(b);
			int steps = Math.max(1, (int) Math.ceil(len / 0.28));
			Random r = new Random(id * 7919L + ticks.get(k) * 104729L + frame * 13L);
			Vec3 axis = len < 1.0E-5 ? new Vec3(0, 1, 0) : b.subtract(a).scale(1.0 / len);
			for (int j = 0; j < steps; j++) {
				double f = j / (double) steps;
				Vec3 q = a.lerp(b, f);
				float kf = Mth.lerp((float) f, ka, kb);
				if (j > 0 || k > 0) {
					// pushed sideways (square to the path), more towards the tail
					Vec3 off = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian());
					off = off.subtract(axis.scale(off.dot(axis)));
					q = q.add(off.scale(0.06 + 0.08 * (1.0F - kf)));
				}
				pts.add(q);
				hw.add(Mth.lerp(kf, BOLT_TAIL, BOLT_HEAD));
				col.add((int) (kf * bright * 255) << 24 | 0xFFFFFF);
			}
		}
		pts.add(path.get(path.size() - 1));
		hw.add(BOLT_HEAD);
		col.add((int) (bright * 255) << 24 | 0xFFFFFF);
		List<Vec3[]> lines = new ArrayList<>();
		List<double[]> widths = new ArrayList<>();
		List<int[]> colours = new ArrayList<>();
		lines.add(pts.toArray(new Vec3[0]));
		widths.add(hw.stream().mapToDouble(Double::doubleValue).toArray());
		colours.add(col.stream().mapToInt(Integer::intValue).toArray());
		// a fork or two off the bolt, away from the hem
		Random fr = new Random(id * 31337L + frame * 7L);
		int m = pts.size();
		for (int f = fr.nextInt(3); f > 0 && m > 4; f--) {
			int at = (int) (m * (0.1 + fr.nextDouble() * 0.6));
			Vec3 from = pts.get(at);
			Vec3 along = pts.get(Math.max(0, at - 1)).subtract(pts.get(Math.min(m - 1, at + 1)));
			Vec3 dir = along.normalize().add(new Vec3(fr.nextGaussian(), fr.nextGaussian(), fr.nextGaussian()).scale(0.8)).normalize();
			double flen = 0.3 + fr.nextDouble() * 0.45;
			int fn = 4;
			Vec3[] fp = new Vec3[fn + 1];
			double[] fw = new double[fn + 1];
			int[] fc = new int[fn + 1];
			int a0 = col.get(at) >>> 24;
			for (int j = 0; j <= fn; j++) {
				double g = j / (double) fn;
				Vec3 q = from.add(dir.scale(flen * g));
				if (j > 0) q = q.add(new Vec3(fr.nextGaussian(), fr.nextGaussian(), fr.nextGaussian()).scale(0.05));
				fp[j] = q;
				fw[j] = hw.get(at) * 0.55 * (1.0 - 0.6 * g);
				fc[j] = (int) (a0 * 0.75 * (1.0 - g * 0.7)) << 24 | 0xFFFFFF;
			}
			lines.add(fp);
			widths.add(fw);
			colours.add(fc);
		}
		boolean shaders = SoftLayer.shaderPack();
		c.submitCustomGeometry(pose, shaders ? RenderTypes.entityTranslucentEmissive(BOLT_TEX) : RenderTypes.lightning(), (p, vc) -> {
			for (int l = 0; l < lines.size(); l++) {
				Vec3[] q = lines.get(l);
				int[] cl = near(q, colours.get(l), cam);
				if (shaders) {
					// a shader pack (Photon) tone-maps the bright texture toward white: tint it so the core stays yellow
					for (int j = 0; j < cl.length; j++) cl[j] = cl[j] & 0xFF000000 | SHADER_TINT;
					strip(vc, p, q, widths.get(l), cl, cam, 0.0, 0.0);
				} else {
					layer(vc, p, q, widths.get(l), cl, cam, 1.0, 0xFFA81E, 0.32, 0.0);
					layer(vc, p, q, widths.get(l), cl, cam, 0.4, 0xFFDC3C, 0.8, 0.02);
					layer(vc, p, q, widths.get(l), cl, cam, 0.12, 0xFFFFF2, 1.0, 0.04);
				}
			}
		});
	}

	/** One colour strip of the bolt: wk of its width, ak of its alpha, lifted a hair toward the camera (layers never fight). */
	private static void layer(VertexConsumer vc, PoseStack.Pose p, Vec3[] pts, double[] hw, int[] col, Vec3 cam, double wk, int rgb, double ak, double lift) {
		int m = pts.length;
		Vec3[] q = new Vec3[m];
		double[] w = new double[m];
		int[] c = new int[m];
		for (int j = 0; j < m; j++) {
			Vec3 to = cam.subtract(pts[j]);
			double len = to.length();
			q[j] = lift > 0.0 && len > 1.0E-4 ? pts[j].add(to.scale(lift / len)) : pts[j];
			w[j] = hw[j] * wk;
			c[j] = (int) ((col[j] >>> 24) * ak) << 24 | rgb;
		}
		strip(vc, p, q, w, c, cam, 0.0, 0.0);
	}

	// ---------------------------------------------------------------------------------------------------------- space

	private static void space(SubmitNodeCollector c, PoseStack pose, List<Vec3> path, List<Float> age, List<Double> dist, Vec3 cam, int life, float t) {
		// a little smoother than one point a tick: a point between each two (Catmull-Rom)
		int n = path.size();
		List<Vec3> pts = new ArrayList<>();
		List<Double> hw = new ArrayList<>(), u = new ArrayList<>();
		List<Integer> col = new ArrayList<>();
		double total = dist.get(n - 1);
		for (int k = 0; k < n; k++) {
			for (int half = 0; half < (k + 1 < n ? 2 : 1); half++) {
				double f = half * 0.5;
				Vec3 q = half == 0 ? path.get(k) : catmull(path.get(Math.max(0, k - 1)), path.get(k), path.get(k + 1), path.get(Math.min(n - 1, k + 2)), f);
				float a = half == 0 ? age.get(k) : Mth.lerp(0.5F, age.get(k), age.get(k + 1));
				double d = half == 0 ? dist.get(k) : Mth.lerp(0.5, dist.get(k), dist.get(k + 1));
				float k1 = fade(a, life);
				// eases in over the first quarter block behind the hem, so it grows out of the cloth
				double grow = Mth.clamp((total - d) / 0.25, 0.25, 1.0);
				// it drifts into a slow wave as it ages, and swells and narrows along its length, so it flows instead of lying straight
				double drift = (1.0 - k1) * 0.07;
				pts.add(q.add(0.0, Math.sin(d * 2.1 - t * 0.22) * drift, 0.0));
				hw.add(Mth.lerp(Math.pow(k1, 0.8), VOID_TAIL, VOID_HEAD) * (0.6 + 0.4 * grow) * (0.86 + 0.14 * Math.sin(d * 3.3 - t * 0.31)));
				col.add((int) (Math.pow(k1, 0.9) * Math.min(1.0, grow * 1.3) * 255) << 24 | 0xFFFFFF);
				u.add(d / VOID_TILE - t * 0.006);
			}
		}
		Vec3[] q = pts.toArray(new Vec3[0]);
		double[] w = hw.stream().mapToDouble(Double::doubleValue).toArray();
		double[] uu = u.stream().mapToDouble(Double::doubleValue).toArray();
		int[] cl = near(q, col.stream().mapToInt(Integer::intValue).toArray(), cam);
		c.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(VOID_TEX), (p, vc) -> texturedStrip(vc, p, q, w, cl, uu, cam));
	}

	private static Vec3 catmull(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
		double t2 = t * t, t3 = t2 * t;
		return p1.scale(2.0).add(p2.subtract(p0).scale(t)).add(p0.scale(2.0).subtract(p1.scale(5.0)).add(p2.scale(4.0)).subtract(p3).scale(t2))
				.add(p1.scale(3.0).subtract(p0).subtract(p2.scale(3.0)).add(p3).scale(t3)).scale(0.5);
	}

	/** A ribbon whose texture runs along it by u (one repeat per 1.0), split where u crosses a whole number (textures clamp). */
	private static void texturedStrip(VertexConsumer vc, PoseStack.Pose p, Vec3[] pts, double[] hw, int[] col, double[] u, Vec3 cam) {
		Vec3[] sides = sides(pts, hw, cam);
		for (int j = 0; j + 1 < pts.length; j++) {
			double u0 = u[j], u1 = u[j + 1];
			if (Math.abs(u1 - u0) < 1.0E-6) continue;
			// walk from u0 to u1, cutting at whole numbers
			double from = u0;
			while (true) {
				double cut = u1 > u0 ? Math.min(u1, Math.floor(from) + 1.0) : Math.max(u1, Math.ceil(from) - 1.0);
				float fa = (float) ((from - u0) / (u1 - u0)), fb = (float) ((cut - u0) / (u1 - u0));
				double tile = u1 > u0 ? Math.floor(from) : Math.ceil(from) - 1.0;
				Vec3 a = pts[j].lerp(pts[j + 1], fa), b = pts[j].lerp(pts[j + 1], fb);
				Vec3 sa = sides[j].lerp(sides[j + 1], fa), sb = sides[j].lerp(sides[j + 1], fb);
				quad(vc, p, a, b, sa, sb, ARGB.linearLerp(fa, col[j], col[j + 1]), ARGB.linearLerp(fb, col[j], col[j + 1]), (float) (from - tile),
						(float) (cut - tile));
				if (cut == u1) break;
				from = cut;
			}
		}
	}

	// --------------------------------------------------------------------------------------------------------- shared

	/** 1 at the hem, 0 when the point is as old as the trail lasts. */
	private static float fade(float age, int life) {
		float k = Mth.clamp(1.0F - age / life, 0.0F, 1.0F);
		return (float) Math.pow(k, 1.2);
	}

	/** Alpha cut to nothing right at the camera, full from {@link #NEAR} blocks. */
	private static int[] near(Vec3[] pts, int[] col, Vec3 cam) {
		int[] out = new int[col.length];
		for (int j = 0; j < col.length; j++) {
			double k = Mth.clamp((pts[j].distanceTo(cam) - 0.6) / (NEAR - 0.6), 0.0, 1.0);
			out[j] = (int) ((col[j] >>> 24) * k * k) << 24 | (col[j] & 0xFFFFFF);
		}
		return out;
	}

	private static Vec3[] sides(Vec3[] pts, double[] hw, Vec3 cam) {
		int m = pts.length;
		Vec3[] sides = new Vec3[m];
		for (int j = 0; j < m; j++) {
			Vec3 tan = pts[Math.min(m - 1, j + 1)].subtract(pts[Math.max(0, j - 1)]);
			sides[j] = side(pts[j], tan.lengthSqr() < 1.0E-8 ? new Vec3(0, 1, 0) : tan.normalize(), cam, hw[j]);
		}
		return sides;
	}

	/** A ribbon along the points, square to the line of sight at each; the texture's u is constant (a cross-section). */
	private static void strip(VertexConsumer vc, PoseStack.Pose p, Vec3[] pts, double[] hw, int[] col, Vec3 cam, double u0, double u1) {
		Vec3[] sides = sides(pts, hw, cam);
		for (int j = 0; j + 1 < pts.length; j++) quad(vc, p, pts[j], pts[j + 1], sides[j], sides[j + 1], col[j], col[j + 1], 0.5F, 0.5F);
	}

	private static Vec3 side(Vec3 at, Vec3 dir, Vec3 cam, double width) {
		Vec3 f = dir.cross(cam.subtract(at));
		if (f.lengthSqr() < 1.0E-6) f = dir.cross(new Vec3(0, 1, 0));
		if (f.lengthSqr() < 1.0E-6) f = new Vec3(1, 0, 0);
		return f.normalize().scale(width);
	}

	/** Both windings (entity render types cull back faces; a ribbon turns as the camera moves round it). */
	private static void quad(VertexConsumer vc, PoseStack.Pose p, Vec3 a, Vec3 b, Vec3 sa, Vec3 sb, int c0, int c1, float u0, float u1) {
		vertex(vc, p, a.subtract(sa), c0, u0, 0.0F);
		vertex(vc, p, a.add(sa), c0, u0, 1.0F);
		vertex(vc, p, b.add(sb), c1, u1, 1.0F);
		vertex(vc, p, b.subtract(sb), c1, u1, 0.0F);
		vertex(vc, p, b.subtract(sb), c1, u1, 0.0F);
		vertex(vc, p, b.add(sb), c1, u1, 1.0F);
		vertex(vc, p, a.add(sa), c0, u0, 1.0F);
		vertex(vc, p, a.subtract(sa), c0, u0, 0.0F);
	}

	private static void vertex(VertexConsumer vc, PoseStack.Pose p, Vec3 v, int argb, float u, float w) {
		vc.addVertex(p, (float) v.x, (float) v.y, (float) v.z).setColor(argb).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
				.setNormal(p, 0.0F, 1.0F, 0.0F);
	}
}
