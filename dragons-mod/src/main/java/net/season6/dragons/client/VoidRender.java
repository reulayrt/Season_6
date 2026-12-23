package net.season6.dragons.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;

/**
 * Draws the void effects in {@link VoidFx} (1.17.0), relative to the dragon whose renderer draws them. Singularities,
 * stars and novas share one texture ({@code void_fx.png}: a black heart, a soft glow, a thin ring of light, a swirling
 * band for the disc), so they go in one render type and its quads are sorted together: the far half of a hole's disc
 * goes behind its black heart, the near half in front. A singularity is a soft violet glow, the black heart, a thin
 * ring of light hugging it and a turning disc of light tilted toward the viewer. A rift is a jagged tear standing on
 * the floor, turned to the viewer ({@code rift.png}). A star is a white-violet spark with a streak behind it; a nova a
 * swelling ball of darkness ringed with light.
 */
public final class VoidRender {
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final Identifier FX = Dragons.id("textures/entity/ender/void_fx.png");
	private static final Identifier RIFT = Dragons.id("textures/entity/ender/rift.png");
	/** Disc: segments round it, segments per texture tile (the band tiles 4 times round). */
	private static final int DISC_SEG = 48, DISC_TILE = 12;

	private VoidRender() {}

	record Hole(Vec3 c, float core, float disc, float spin, float alpha) {}

	record Rift(Vec3 foot, float h, float w) {}

	record Star(Vec3 head, Vec3 tail, float alpha) {}

	record Nova(Vec3 c, float r, float alpha) {}

	/** A portal (1.22.0): centre, facing, the two axes in its disc, rim radius, spin, how open (0..1), the opening flash (1 → 0). */
	record Portal(Vec3 c, Vec3 n, Vec3 e1, Vec3 e2, float r, float spin, float alpha, float flash) {}

	/** A tear in space (1.22.0): middle, its sideways axis, height, width, ticks since it began, seed, how open (0..1). */
	record Tear(Vec3 c, Vec3 side, float h, float w, float t, int seed, float open) {}

	/** A trial crystal bursting (1.19.0): where, the dragon's chest, its colour, how far along (0..1), ticks, seed. */
	record Shatter(Vec3 c, Vec3 to, int rgb, float k, float age) {}

	/** What to draw this frame (world positions). */
	public record Frame(List<Hole> holes, List<Rift> rifts, List<Star> stars, List<Nova> novas, List<Shatter> shatters, List<Portal> portals, List<Tear> tears) {
		public boolean empty() {
			return holes.isEmpty() && rifts.isEmpty() && stars.isEmpty() && novas.isEmpty() && shatters.isEmpty() && portals.isEmpty() && tears.isEmpty();
		}
	}

	/** Taken at extract time, so the frame keeps its partial tick. */
	public static Frame frame(float partial) {
		List<Hole> holes = new ArrayList<>();
		for (VoidFx.Fx f : VoidFx.HOLES) {
			float t = f.age + partial, life = f.p.life(), size = f.p.size();
			float open = Mth.clamp(t / 6.0F, 0.0F, 1.0F);
			open = 1.0F - (1.0F - open) * (1.0F - open);
			// the attack ones swell a little before they burst; the quiet ones just close
			float end = Mth.clamp((life - t) / 5.0F, 0.0F, 1.0F);
			float swell = f.p.reach() > 0.0F ? 1.0F + 0.25F * (1.0F - end) * end * 4.0F : 1.0F;
			float core = size * 0.5F * open * swell * (f.p.reach() > 0.0F ? Math.max(end, 0.2F) : end);
			float pulse = 1.0F + 0.05F * Mth.sin(t * 0.4F + (f.p.seed() & 15));
			holes.add(new Hole(f.at, core * pulse, size * 1.75F * open * Math.max(end, 0.3F), t * 0.09F + (f.p.seed() & 255) * 0.1F, Math.max(end, 0.0F)));
		}
		List<Rift> rifts = new ArrayList<>();
		for (VoidFx.Fx f : VoidFx.RIFTS) {
			float open = VoidFx.riftOpen(f, partial);
			if (open <= 0.01F) continue;
			float h = f.p.size() * (0.6F + 0.4F * open);
			rifts.add(new Rift(f.at.add(0, f.p.size() * 0.2F * (1.0F - open), 0), h, h * 0.42F * open));
		}
		List<Star> stars = new ArrayList<>();
		for (VoidFx.Fx f : VoidFx.STARS) {
			Vec3 head = VoidFx.starAt(f, partial);
			Vec3 tail = VoidFx.starAt(f, Math.max(-f.age, partial - 3.0F));
			stars.add(new Star(head, tail, Mth.clamp((f.age + partial) / 3.0F, 0.0F, 1.0F)));
		}
		List<Nova> novas = new ArrayList<>();
		for (VoidFx.Fx f : VoidFx.NOVAS) {
			float k = f.k(partial);
			float ease = 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
			novas.add(new Nova(f.at, f.p.size() * (0.08F + 0.92F * ease), (1.0F - k) * (1.0F - k)));
		}
		List<Shatter> shatters = new ArrayList<>();
		for (VoidFx.Fx f : VoidFx.SHATTERS)
			shatters.add(new Shatter(f.at, f.at.add(f.p.size(), f.p.reach(), f.p.pull()), f.p.seed() & 0xFFFFFF, f.k(partial), f.age + partial));
		List<Portal> portals = new ArrayList<>();
		for (VoidFx.Fx f : VoidFx.PORTALS) {
			float open = VoidFx.portalOpen(f, partial);
			if (open <= 0.01F) continue;
			Vec3[] ax = VoidFx.portalAxes(f.p);
			float t = f.age + partial;
			portals.add(new Portal(f.at, ax[0], ax[1], ax[2], f.p.size() * 0.5F * open, t * 0.17F + (f.p.seed() & 255) * 0.1F, Math.min(1.0F, open),
					Math.max(0.0F, 1.0F - t / 6.0F)));
		}
		List<Tear> tears = new ArrayList<>();
		for (VoidFx.Fx f : VoidFx.TEARS) {
			float t = f.age + partial, open = VoidFx.tearOpen(f, partial);
			// the rip races up and down first, then gapes open
			float tall = f.p.size() * (0.15F + 0.85F * Math.min(1.0F, t / (VoidFx.TEAR_OPEN * 0.6F)));
			if (open <= 0.002F && t > VoidFx.TEAR_OPEN) continue;
			double yaw = f.p.reach() * Mth.DEG_TO_RAD;
			tears.add(new Tear(f.at, new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw)), tall, f.p.pull() * open, t, f.p.seed(), open));
		}
		return new Frame(holes, rifts, stars, novas, shatters, portals, tears);
	}

	/** Everything in {@code frame}, relative to an entity at {@code base}. */
	public static void submit(Frame frame, Vec3 base, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (frame == null || frame.empty()) return;
		Vec3 cam = camera.pos.subtract(base);
		org.joml.Vector3f r = camera.orientation.transform(new org.joml.Vector3f(1.0F, 0.0F, 0.0F));
		org.joml.Vector3f u = camera.orientation.transform(new org.joml.Vector3f(0.0F, 1.0F, 0.0F));
		Vec3 right = new Vec3(r.x(), r.y(), r.z()), up = new Vec3(u.x(), u.y(), u.z());
		boolean shaders = SoftLayer.shaderPack();
		if (!frame.tears.isEmpty() && !shaders) {
			// the inside of a tear: a window onto the far side (the End's own starfield)
			collector.submitCustomGeometry(pose, RenderTypes.endPortal(), (p, vc) -> {
				for (Tear t : frame.tears) tearInside(vc, p, tearShape(t, base));
			});
		}
		if (!frame.holes.isEmpty() || !frame.stars.isEmpty() || !frame.novas.isEmpty() || !frame.shatters.isEmpty() || !frame.portals.isEmpty()
				|| !frame.tears.isEmpty() || !frame.rifts.isEmpty()) {
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(FX), (p, vc) -> {
				for (Tear t : frame.tears) tearEdges(vc, p, t, tearShape(t, base), base, cam, right, up);
				for (Shatter sh : frame.shatters) shatter(vc, p, sh, base, cam, right, up);
				for (Nova n : frame.novas) nova(vc, p, n, base, cam, right, up);
				for (Rift f : frame.rifts) riftSwirl(vc, p, f, base, cam, right, up);
				for (Portal o : frame.portals) portal(vc, p, o, base, cam, right, up);
				for (Hole h : frame.holes) hole(vc, p, h, base, cam, right, up);
				for (Star s : frame.stars) star(vc, p, s, base, cam, right, up);
			});
		}
		if (!frame.rifts.isEmpty() || shaders && !frame.tears.isEmpty()) {
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(RIFT), (p, vc) -> {
				for (Rift f : frame.rifts) rift(vc, p, f, base, cam);
				// under a shader pack (no End starfield there) the tear is the rift texture, stretched
				if (shaders) for (Tear t : frame.tears) tearFallback(vc, p, t, base);
			});
		}
	}

	// ---- portals ---------------------------------------------------------------------------------------------------

	private static final int PORTAL_SEG = 40, PORTAL_TILE = 10;

	/**
	 * A portal: a soft violet glow behind it, a black heart in its disc with specks of the far side turning in it, two
	 * twisted bands of light spiralling into the heart in opposite directions, a violet rim with a white-hot line, and a
	 * flash as it tears open. The layers sit a hair apart along the disc's facing, toward the viewer, so they sort in order.
	 */
	private static void portal(VertexConsumer vc, PoseStack.Pose p, Portal o, Vec3 base, Vec3 cam, Vec3 right, Vec3 up) {
		Vec3 c = o.c.subtract(base);
		Vec3 toCam = cam.subtract(c);
		double dist = toCam.length();
		if (dist < 1.0E-3) return;
		Vec3 view = toCam.scale(1.0 / dist);
		float near = (float) Mth.clamp((dist - o.r * 0.4) / 2.5, 0.0, 1.0);
		float a = o.alpha * near, r = o.r;
		if (a <= 0.01F || r <= 0.05F) return;
		Vec3 n = o.n.dot(toCam) >= 0.0 ? o.n : o.n.scale(-1.0);
		double lift = Math.max(0.02, Math.min(0.06, r * 0.012));
		billboard(vc, p, c.subtract(view.scale(r + 0.3)), right, up, r * 1.9F, o.spin * 0.2F, argb(0.6F * a, 0x7A3CE0), GLOW_U, GLOW_V);
		flat(vc, p, c, o.e1, o.e2, r * 0.68F, argb(0.97F * a, 0x000000), CORE_U, CORE_V);
		for (int i = 0; i < 7; i++) {
			double ang = o.spin * 0.25 + i * 2.39996, rr = r * (0.1 + 0.065 * i);
			Vec3 at = c.add(o.e1.scale(Math.cos(ang) * rr)).add(o.e2.scale(Math.sin(ang) * rr)).add(n.scale(lift));
			billboard(vc, p, at, right, up, r * 0.045F + 0.04F, 0.0F, argb(0.85F * a, i % 2 == 0 ? 0xFFFFFF : 0xC9A2FF), GLOW_U, GLOW_V);
		}
		swirl(vc, p, c.add(n.scale(lift * 2)), o.e1, o.e2, r * 0.5F, r * 1.02F, r * 0.5F, r * 1.02F, o.spin, 0.9F, argb(0.85F * a, 0xB27BFF));
		swirl(vc, p, c.add(n.scale(lift * 3)), o.e1, o.e2, r * 0.56F, r * 0.95F, r * 0.56F, r * 0.95F, -o.spin * 1.5F, -0.7F, argb(0.45F * a, 0xF2E6FF));
		rim(vc, p, c.add(n.scale(lift * 4)), o.e1, o.e2, r, r * 0.3F + 0.1F, argb(0.6F * a, 0x9A5CFF));
		rim(vc, p, c.add(n.scale(lift * 5)), o.e1, o.e2, r, r * 0.07F + 0.07F, argb(0.95F * a, 0xF4ECFF));
		if (o.flash > 0.0F)
			billboard(vc, p, c.add(view.scale(Math.min(0.3, dist * 0.2))), right, up, r * 1.5F * (0.6F + 0.4F * o.flash), 0.0F, argb(o.flash * near, 0xFFFFFF), GLOW_U, GLOW_V);
	}

	/** A band of light round {@code c} in the plane (e1, e2), its inner edge twisted ahead of its outer edge (a spiral), turning. */
	private static void swirl(VertexConsumer vc, PoseStack.Pose p, Vec3 c, Vec3 e1, Vec3 e2, float in1, float out1, float in2, float out2, float spin, float twist,
			int col) {
		if (col >>> 24 == 0) return;
		for (int i = 0; i < PORTAL_SEG; i++) {
			double a0 = spin + Mth.TWO_PI * i / PORTAL_SEG, a1 = spin + Mth.TWO_PI * (i + 1) / PORTAL_SEG;
			Vec3 i0 = c.add(e1.scale(Math.cos(a0 + twist) * in1)).add(e2.scale(Math.sin(a0 + twist) * in2));
			Vec3 i1 = c.add(e1.scale(Math.cos(a1 + twist) * in1)).add(e2.scale(Math.sin(a1 + twist) * in2));
			Vec3 o0 = c.add(e1.scale(Math.cos(a0) * out1)).add(e2.scale(Math.sin(a0) * out2));
			Vec3 o1 = c.add(e1.scale(Math.cos(a1) * out1)).add(e2.scale(Math.sin(a1) * out2));
			float u0 = DISC_U + 0.5F * (i % PORTAL_TILE) / PORTAL_TILE, u1 = DISC_U + 0.5F * (i % PORTAL_TILE + 1) / PORTAL_TILE;
			quad(vc, p, i0, i1, o1, o0, col, u0, DISC_V, u1, DISC_V + 0.5F);
		}
	}

	/** A ring of light {@code width} wide at {@code radius} in the plane (e1, e2): bright along its middle, soft at its edges. */
	private static void rim(VertexConsumer vc, PoseStack.Pose p, Vec3 c, Vec3 e1, Vec3 e2, float radius, float width, int col) {
		if (col >>> 24 == 0) return;
		float uc = GLOW_U + 0.25F, ri = radius - width * 0.5F, ro = radius + width * 0.5F;
		for (int i = 0; i < PORTAL_SEG; i++) {
			double a0 = Mth.TWO_PI * i / PORTAL_SEG, a1 = Mth.TWO_PI * (i + 1) / PORTAL_SEG;
			Vec3 d0 = e1.scale(Math.cos(a0)).add(e2.scale(Math.sin(a0))), d1 = e1.scale(Math.cos(a1)).add(e2.scale(Math.sin(a1)));
			quad(vc, p, c.add(d0.scale(Math.max(0.0F, ri))), c.add(d1.scale(Math.max(0.0F, ri))), c.add(d1.scale(ro)), c.add(d0.scale(ro)), col, uc, GLOW_V, uc + 0.001F,
					GLOW_V + 0.5F);
		}
	}

	/** A square of one atlas quarter lying in the plane (e1, e2). */
	private static void flat(VertexConsumer vc, PoseStack.Pose p, Vec3 c, Vec3 e1, Vec3 e2, float half, int argb, float u0, float v0) {
		if (half <= 0.0F || argb >>> 24 == 0) return;
		Vec3 a = e1.scale(half), b = e2.scale(half);
		quad(vc, p, c.subtract(a).subtract(b), c.add(a).subtract(b), c.add(a).add(b), c.subtract(a).add(b), argb, u0, v0 + 0.5F, u0 + 0.5F, v0);
	}

	/** Behind a rift: a soft glow and a vortex of light turning round the gash, so it reads as a way through, not a stain. */
	private static void riftSwirl(VertexConsumer vc, PoseStack.Pose p, Rift f, Vec3 base, Vec3 cam, Vec3 right, Vec3 up) {
		Vec3 c = f.foot.subtract(base).add(0, f.h * 0.5, 0);
		Vec3 toCam = cam.subtract(c);
		double dist = toCam.length();
		if (dist < 1.0E-3) return;
		Vec3 view = toCam.scale(1.0 / dist);
		float near = (float) Mth.clamp((dist - 1.5) / 3.0, 0.0, 1.0);
		if (near <= 0.01F) return;
		Vec3 back = c.subtract(view.scale(0.35));
		float spin = (float) ((System.nanoTime() / 1.0E9 * 2.2) % Mth.TWO_PI);
		float rx = Math.max(0.6F, f.w * 1.15F), ry = f.h * 0.55F;
		ellipse(vc, p, back.subtract(view.scale(0.2)), right, up, rx * 1.6F, ry * 1.25F, argb(0.5F * near, 0x7A3CE0), GLOW_U, GLOW_V);
		swirl(vc, p, back, right, up, rx * 0.3F, rx, ry * 0.3F, ry, spin, 0.8F, argb(0.55F * near, 0xB27BFF));
		swirl(vc, p, back.add(view.scale(0.05)), right, up, rx * 0.4F, rx * 0.85F, ry * 0.4F, ry * 0.85F, -spin * 1.4F, -0.6F, argb(0.3F * near, 0xF2E6FF));
	}

	/** A camera-facing rectangle of one atlas quarter, {@code hx} by {@code hy}. */
	private static void ellipse(VertexConsumer vc, PoseStack.Pose p, Vec3 c, Vec3 right, Vec3 up, float hx, float hy, int argb, float u0, float v0) {
		if (hx <= 0.0F || hy <= 0.0F || argb >>> 24 == 0) return;
		Vec3 a = right.scale(hx), b = up.scale(hy);
		quad(vc, p, c.subtract(a).subtract(b), c.add(a).subtract(b), c.add(a).add(b), c.subtract(a).add(b), argb, u0, v0 + 0.5F, u0 + 0.5F, v0);
	}

	// ---- tears in space --------------------------------------------------------------------------------------------

	private static final int TEAR_SEG = 30;

	/** A tear's outline relative to {@code base}: the left and right edges, bottom to top, pointed at both ends, a little crooked. */
	private static Vec3[][] tearShape(Tear t, Vec3 base) {
		Vec3 c = t.c.subtract(base);
		net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(t.seed * 341873128712L + 132897987541L);
		Vec3[] left = new Vec3[TEAR_SEG + 1], rightEdge = new Vec3[TEAR_SEG + 1];
		double phase = (t.seed & 63) * 0.1;
		for (int i = 0; i <= TEAR_SEG; i++) {
			double k = i / (double) TEAR_SEG, y = (k - 0.5) * t.h;
			double env = Math.pow(Math.sin(Math.PI * k), 0.7);
			double jl = 1.0 + 0.45 * (r.nextDouble() - 0.5), jr = 1.0 + 0.45 * (r.nextDouble() - 0.5);
			double wob = 0.05 * Math.sin(t.t * 0.21 + i * 1.7);
			double bend = t.w * 0.25 * Math.sin(k * 4.1 + phase) + t.h * 0.03 * Math.sin(k * 9.0 + phase * 2.0);
			Vec3 mid = c.add(0, y, 0);
			left[i] = mid.add(t.side.scale(bend - env * t.w * 0.5 * jl * (1.0 + wob)));
			rightEdge[i] = mid.add(t.side.scale(bend + env * t.w * 0.5 * jr * (1.0 - wob)));
		}
		return new Vec3[][] { left, rightEdge };
	}

	/** The inside of a tear as slices between its edges (position only, both windings: the End portal's layer culls back faces). */
	private static void tearInside(VertexConsumer vc, PoseStack.Pose p, Vec3[][] shape) {
		Vec3[] l = shape[0], r = shape[1];
		for (int i = 0; i < TEAR_SEG; i++) {
			Vec3[] q = { l[i], r[i], r[i + 1], l[i + 1] };
			for (Vec3 v : q) vc.addVertex(p, (float) v.x, (float) v.y, (float) v.z);
			for (int j = 3; j >= 0; j--) vc.addVertex(p, (float) q[j].x, (float) q[j].y, (float) q[j].z);
		}
	}

	/**
	 * Round a tear: a great violet glow behind it, its lips drawn as jagged lines of violet light with white-hot cores,
	 * forks of light crackling off them (re-forked every 2 ticks), and while it rips, white flares racing to its ends.
	 */
	private static void tearEdges(VertexConsumer vc, PoseStack.Pose p, Tear t, Vec3[][] shape, Vec3 base, Vec3 cam, Vec3 right, Vec3 up) {
		Vec3 c = t.c.subtract(base);
		Vec3 view = cam.subtract(c).normalize();
		float lit = Math.max(t.open, t.t < VoidFx.TEAR_OPEN ? 1.0F : 0.0F);
		if (lit <= 0.01F) return;
		float edge = Math.max(0.5F, t.h * 0.018F);
		ellipse(vc, p, c.subtract(view.scale(t.w * 0.5 + 2.0)), right, up, t.w * 0.9F + t.h * 0.18F, t.h * 0.68F, argb(0.55F * lit, 0x7A3CE0), GLOW_U, GLOW_V);
		ellipse(vc, p, c.subtract(view.scale(t.w * 0.5 + 1.5)), right, up, t.w * 0.6F + t.h * 0.06F, t.h * 0.56F, argb(0.35F * lit, 0xC9A2FF), GLOW_U, GLOW_V);
		for (Vec3[] side : shape) {
			for (int i = 0; i < TEAR_SEG; i++) {
				Vec3 a = side[i].add(view.scale(0.2)), b = side[i + 1].add(view.scale(0.2));
				strip(vc, p, a, b, edge * 2.6F, cam, argb(0.7F * lit, 0x9A5CFF));
				strip(vc, p, a, b, edge * 0.7F, cam, argb(0.95F * lit, 0xF4ECFF));
			}
		}
		// forks crackling off the lips
		int step = (int) t.t / 2;
		net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(t.seed * 7919L + step * 104729L);
		for (int f = 0; f < 6; f++) {
			int s = r.nextInt(2), i = 3 + r.nextInt(TEAR_SEG - 6);
			Vec3 from = shape[s][i].add(view.scale(0.25));
			Vec3 out = t.side.scale(s == 0 ? -1.0 : 1.0).add(0, r.nextGaussian() * 0.6, 0).normalize();
			double len = t.h * (0.04 + r.nextDouble() * 0.08);
			Vec3 prev = from;
			for (int k = 1; k <= 3; k++) {
				Vec3 pt = from.add(out.scale(len * k / 3.0)).add(r.nextGaussian() * len * 0.15, r.nextGaussian() * len * 0.15, r.nextGaussian() * len * 0.15);
				strip(vc, p, prev, pt, edge * 1.4F, cam, argb(0.6F * lit, 0xB27BFF));
				strip(vc, p, prev, pt, edge * 0.4F, cam, argb(0.85F * lit, 0xFFFFFF));
				prev = pt;
			}
		}
		if (t.t < VoidFx.TEAR_OPEN) {
			float fl = 1.0F - t.t / VoidFx.TEAR_OPEN;
			Vec3 top = shape[0][TEAR_SEG].add(view.scale(0.4)), bottom = shape[0][0].add(view.scale(0.4));
			billboard(vc, p, top, right, up, t.h * 0.06F + 1.5F, 0.0F, argb(0.9F * fl, 0xFFFFFF), GLOW_U, GLOW_V);
			billboard(vc, p, bottom, right, up, t.h * 0.06F + 1.5F, 0.0F, argb(0.9F * fl, 0xFFFFFF), GLOW_U, GLOW_V);
		}
	}

	/** Under a shader pack: the tear is the rift texture stretched over it (the End starfield layer isn't drawn there). */
	private static void tearFallback(VertexConsumer vc, PoseStack.Pose p, Tear t, Vec3 base) {
		if (t.w < 0.1F) return;
		Vec3 c = t.c.subtract(base);
		Vec3 sd = t.side.scale(t.w * 0.75), h = new Vec3(0, t.h * 0.5, 0);
		quad(vc, p, c.subtract(sd).subtract(h), c.add(sd).subtract(h), c.add(sd).add(h), c.subtract(sd).add(h), argb(t.open, 0xFFFFFF), 0.0F, 1.0F, 1.0F, 0.0F);
	}

	// atlas regions (u0, v0) of the four quarters
	private static final float CORE_U = 0.0F, CORE_V = 0.0F, GLOW_U = 0.5F, GLOW_V = 0.0F, RING_U = 0.0F, RING_V = 0.5F, DISC_U = 0.5F, DISC_V = 0.5F;

	private static void hole(VertexConsumer vc, PoseStack.Pose p, Hole h, Vec3 base, Vec3 cam, Vec3 right, Vec3 up) {
		Vec3 c = h.c.subtract(base);
		Vec3 toCam = cam.subtract(c);
		double dist = toCam.length();
		if (dist < 1.0E-3) return;
		Vec3 view = toCam.scale(1.0 / dist);
		// fades out right at the camera
		float near = (float) Mth.clamp((dist - h.core * 0.8) / 2.0, 0.0, 1.0);
		float a = h.alpha * near;
		if (a <= 0.01F) return;
		// the glow, a little behind everything else, so the far half of the disc sorts in front of it
		Vec3 back = c.subtract(view.scale(h.disc + 0.2));
		float glowR = (h.disc + h.core) * 1.3F;
		billboard(vc, p, back, right, up, glowR, h.spin * 0.3F, argb(0.55F * a, 0x7A3CE0), GLOW_U, GLOW_V);
		// the disc: a band of light round the heart, tilted toward the viewer, turning
		Vec3 n = new Vec3(0, 1, 0).scale(0.55).add(view.scale(0.45)).normalize();
		Vec3 e1 = n.cross(new Vec3(1, 0, 0));
		if (e1.lengthSqr() < 1.0E-4) e1 = n.cross(new Vec3(0, 0, 1));
		e1 = e1.normalize();
		Vec3 e2 = n.cross(e1).normalize();
		float inner = h.core * 1.08F, outer = Math.max(inner + 0.2F, h.disc);
		for (int i = 0; i < DISC_SEG; i++) {
			double a0 = h.spin + Mth.TWO_PI * i / DISC_SEG, a1 = h.spin + Mth.TWO_PI * (i + 1) / DISC_SEG;
			Vec3 d0 = e1.scale(Math.cos(a0)).add(e2.scale(Math.sin(a0))), d1 = e1.scale(Math.cos(a1)).add(e2.scale(Math.sin(a1)));
			float u0 = DISC_U + 0.5F * (i % DISC_TILE) / DISC_TILE, u1 = DISC_U + 0.5F * (i % DISC_TILE + 1) / DISC_TILE;
			// brighter on the side turning toward the viewer (light beaming at you)
			float lit = (float) (0.75 + 0.25 * d0.dot(view.cross(n).normalize()));
			int col = argb(a * lit, 0xFFFFFF);
			Vec3 i0 = c.add(d0.scale(inner)), i1 = c.add(d1.scale(inner)), o0 = c.add(d0.scale(outer)), o1 = c.add(d1.scale(outer));
			quad(vc, p, i0, i1, o1, o0, col, u0, DISC_V, u1, DISC_V + 0.5F);
		}
		// the black heart, and the thin ring of light hugging it (lifted toward the viewer so it sorts in front of the heart)
		billboard(vc, p, c, right, up, h.core * 1.12F, 0.0F, argb(Math.min(1.0F, a * 1.2F), 0x000000), CORE_U, CORE_V);
		Vec3 front = c.add(view.scale(Math.min(h.core * 0.5, dist * 0.3)));
		billboard(vc, p, front, right, up, h.core * 1.22F, -h.spin, argb(0.9F * a, 0xE6CCFF), RING_U, RING_V);
	}

	private static void star(VertexConsumer vc, PoseStack.Pose p, Star s, Vec3 base, Vec3 cam, Vec3 right, Vec3 up) {
		Vec3 head = s.head.subtract(base), tail = s.tail.subtract(base);
		Vec3 along = head.subtract(tail);
		double len = along.length();
		float near = (float) Mth.clamp((head.distanceTo(cam) - 0.5) / 3.0, 0.0, 1.0);
		float a = s.alpha * near;
		if (a <= 0.01F) return;
		if (len > 0.05) {
			// a streak: the glow's middle column across it (bright line, soft edges), fading toward the tail
			Vec3 dir = along.scale(1.0 / len);
			Vec3 sh = side(head, dir, cam, 0.45), st = side(tail, dir, cam, 0.12);
			float uc = GLOW_U + 0.25F;
			vertex(vc, p, tail.subtract(st), argb(0.0F, 0xB88CFF), uc, GLOW_V);
			vertex(vc, p, tail.add(st), argb(0.0F, 0xB88CFF), uc, GLOW_V + 0.5F);
			vertex(vc, p, head.add(sh), argb(0.9F * a, 0xE0CCFF), uc + 0.001F, GLOW_V + 0.5F);
			vertex(vc, p, head.subtract(sh), argb(0.9F * a, 0xE0CCFF), uc + 0.001F, GLOW_V);
			vertex(vc, p, head.subtract(sh), argb(0.9F * a, 0xE0CCFF), uc + 0.001F, GLOW_V);
			vertex(vc, p, head.add(sh), argb(0.9F * a, 0xE0CCFF), uc + 0.001F, GLOW_V + 0.5F);
			vertex(vc, p, tail.add(st), argb(0.0F, 0xB88CFF), uc, GLOW_V + 0.5F);
			vertex(vc, p, tail.subtract(st), argb(0.0F, 0xB88CFF), uc, GLOW_V);
		}
		billboard(vc, p, head, right, up, 1.4F, 0.0F, argb(0.7F * a, 0x9A5CFF), GLOW_U, GLOW_V);
		billboard(vc, p, head.add(cam.subtract(head).normalize().scale(0.05)), right, up, 0.55F, 0.0F, argb(a, 0xFFFFFF), GLOW_U, GLOW_V);
	}

	private static void nova(VertexConsumer vc, PoseStack.Pose p, Nova n, Vec3 base, Vec3 cam, Vec3 right, Vec3 up) {
		Vec3 c = n.c.subtract(base);
		double dist = cam.distanceTo(c);
		// inside the sphere: only its rim of light shows, not a black screen
		float inside = (float) Mth.clamp((dist - n.r * 0.6) / Math.max(1.0, n.r * 0.4), 0.0, 1.0);
		billboard(vc, p, c, right, up, n.r, 0.0F, argb(0.55F * n.alpha * inside, 0x0A0414), CORE_U, CORE_V);
		Vec3 front = c.add(cam.subtract(c).normalize().scale(Math.min(0.3, dist * 0.2)));
		billboard(vc, p, front, right, up, n.r * 1.15F, 0.0F, argb(0.85F * n.alpha, 0xC9A2FF), RING_U, RING_V);
	}

	/**
	 * A crystal bursting: a pillar of its colour shooting 120 blocks into the sky (white at its heart), a ring rolling
	 * out from it, a flash, and for the first 0.8 s a jagged arc of light leaping from it into the dragon.
	 */
	private static void shatter(VertexConsumer vc, PoseStack.Pose p, Shatter s, Vec3 base, Vec3 cam, Vec3 right, Vec3 up) {
		Vec3 c = s.c.subtract(base);
		float k = s.k, fade = (1.0F - k) * (1.0F - k);
		float rise = Mth.clamp(s.age / 5.0F, 0.0F, 1.0F);
		// the pillar of light
		Vec3 bottom = c.add(0, -3.0, 0), top = c.add(0, 3.0 + 117.0 * rise, 0);
		float w = 2.6F * (1.0F - 0.55F * k);
		strip(vc, p, bottom, top, w, cam, argb(0.8F * fade, s.rgb));
		strip(vc, p, bottom, top, w * 0.3F, cam, argb(0.9F * fade, 0xFFFFFF));
		// the ring, flat, rolling out
		float e = 1.0F - (1.0F - Math.min(1.0F, k * 1.6F)) * (1.0F - Math.min(1.0F, k * 1.6F));
		float h = 1.5F + 20.0F * e, ra = 0.9F * Math.max(0.0F, 1.0F - k * 1.6F);
		if (ra > 0.01F) quad(vc, p, c.add(-h, 0, -h), c.add(h, 0, -h), c.add(h, 0, h), c.add(-h, 0, h), argb(ra, s.rgb), RING_U, RING_V, RING_U + 0.5F, RING_V + 0.5F);
		// the flash
		float fl = Math.max(0.0F, 1.0F - s.age / 8.0F);
		if (fl > 0.0F) {
			float near = (float) Mth.clamp((cam.distanceTo(c) - 2.0) / 4.0, 0.0, 1.0);
			billboard(vc, p, c, right, up, 7.0F * (0.5F + 0.5F * fl), 0.0F, argb(0.9F * fl * near, s.rgb), GLOW_U, GLOW_V);
			billboard(vc, p, c, right, up, 2.5F, 0.0F, argb(fl * near, 0xFFFFFF), GLOW_U, GLOW_V);
		}
		// the arc into the dragon, re-forked every 2 ticks, flickering
		int step = (int) s.age / 2;
		if (s.age < 16 && (s.age < 6 || step % 3 != 2)) {
			Vec3 to = s.to.subtract(base), d = to.subtract(c);
			double len = d.length();
			if (len > 1.0) {
				Vec3 dir = d.scale(1.0 / len);
				Vec3 a1 = dir.cross(new Vec3(0, 1, 0));
				if (a1.lengthSqr() < 1.0E-4) a1 = new Vec3(1, 0, 0);
				a1 = a1.normalize();
				Vec3 a2 = dir.cross(a1).normalize();
				net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(s.rgb * 31L + step * 7919L);
				int n = Math.max(6, Math.min(18, (int) (len / 2.5)));
				double amp = 0.7 + len * 0.035;
				float aa = s.age < 6 ? 1.0F : 0.7F;
				Vec3 prev = c;
				for (int i = 1; i <= n; i++) {
					double t = i / (double) n, env = Math.sin(Math.PI * t);
					Vec3 pt = i == n ? to : c.add(d.scale(t)).add(a1.scale(r.nextGaussian() * amp * env)).add(a2.scale(r.nextGaussian() * amp * env));
					strip(vc, p, prev, pt, 0.9F, cam, argb(0.75F * aa, s.rgb));
					strip(vc, p, prev, pt, 0.28F, cam, argb(0.95F * aa, 0xFFFFFF));
					prev = pt;
				}
			}
		}
	}

	/** A camera-facing strip from a to b, {@code width} wide: the glow's middle column across it (bright line, soft edges). */
	private static void strip(VertexConsumer vc, PoseStack.Pose p, Vec3 a, Vec3 b, float width, Vec3 cam, int argb) {
		if (argb >>> 24 == 0) return;
		Vec3 dir = b.subtract(a);
		double l = dir.length();
		if (l < 1.0E-3) return;
		dir = dir.scale(1.0 / l);
		Vec3 sa = side(a, dir, cam, width * 0.5), sb = side(b, dir, cam, width * 0.5);
		float uc = GLOW_U + 0.25F;
		quad(vc, p, a.subtract(sa), b.subtract(sb), b.add(sb), a.add(sa), argb, uc, GLOW_V, uc + 0.001F, GLOW_V + 0.5F);
	}

	private static void rift(VertexConsumer vc, PoseStack.Pose p, Rift f, Vec3 base, Vec3 cam) {
		Vec3 foot = f.foot.subtract(base);
		// stands upright, turned to face the viewer about the vertical
		Vec3 to = new Vec3(cam.x - foot.x, 0.0, cam.z - foot.z);
		if (to.lengthSqr() < 1.0E-4) to = new Vec3(0, 0, 1);
		Vec3 side = new Vec3(to.z, 0.0, -to.x).normalize().scale(f.w * 0.5);
		Vec3 top = foot.add(0, f.h, 0);
		int col = 0xFFFFFFFF;
		quad(vc, p, foot.subtract(side), foot.add(side), top.add(side), top.subtract(side), col, 0.0F, 1.0F, 1.0F, 0.0F);
	}

	// ---- geometry --------------------------------------------------------------------------------------------------

	private static int argb(float a, int rgb) {
		return (int) (Mth.clamp(a, 0.0F, 1.0F) * 255) << 24 | rgb & 0xFFFFFF;
	}

	private static Vec3 side(Vec3 at, Vec3 dir, Vec3 cam, double width) {
		Vec3 f = dir.cross(cam.subtract(at));
		if (f.lengthSqr() < 1.0E-6) f = dir.cross(new Vec3(0, 1, 0));
		if (f.lengthSqr() < 1.0E-6) f = new Vec3(1, 0, 0);
		return f.normalize().scale(width);
	}

	/** A camera-facing square of one atlas quarter (u0, v0 its corner), turned by {@code angle}. */
	private static void billboard(VertexConsumer vc, PoseStack.Pose p, Vec3 c, Vec3 right, Vec3 up, float half, float angle, int argb, float u0, float v0) {
		if (half <= 0.0F || argb >>> 24 == 0) return;
		double cs = Math.cos(angle), sn = Math.sin(angle);
		Vec3 a = right.scale(cs).add(up.scale(sn)).scale(half), b = up.scale(cs).subtract(right.scale(sn)).scale(half);
		Vec3 p0 = c.subtract(a).subtract(b), p1 = c.add(a).subtract(b), p2 = c.add(a).add(b), p3 = c.subtract(a).add(b);
		quad(vc, p, p0, p1, p2, p3, argb, u0, v0 + 0.5F, u0 + 0.5F, v0);
	}

	/** A quad p0 p1 p2 p3 (u0 at p0 / p3, u1 at p1 / p2; v0 at p0 / p1, v1 at p2 / p3), both windings. */
	private static void quad(VertexConsumer vc, PoseStack.Pose p, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, int col, float u0, float v0, float u1, float v1) {
		vertex(vc, p, p0, col, u0, v0);
		vertex(vc, p, p1, col, u1, v0);
		vertex(vc, p, p2, col, u1, v1);
		vertex(vc, p, p3, col, u0, v1);
		vertex(vc, p, p3, col, u0, v1);
		vertex(vc, p, p2, col, u1, v1);
		vertex(vc, p, p1, col, u1, v0);
		vertex(vc, p, p0, col, u0, v0);
	}

	private static void vertex(VertexConsumer vc, PoseStack.Pose p, Vec3 v, int argb, float u, float w) {
		vc.addVertex(p, (float) v.x, (float) v.y, (float) v.z).setColor(argb).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(p, 0.0F, 1.0F, 0.0F);
	}
}
