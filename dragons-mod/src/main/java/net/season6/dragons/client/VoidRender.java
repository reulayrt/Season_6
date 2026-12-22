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

	/** A trial crystal bursting (1.19.0): where, the dragon's chest, its colour, how far along (0..1), ticks, seed. */
	record Shatter(Vec3 c, Vec3 to, int rgb, float k, float age) {}

	/** What to draw this frame (world positions). */
	public record Frame(List<Hole> holes, List<Rift> rifts, List<Star> stars, List<Nova> novas, List<Shatter> shatters) {
		public boolean empty() {
			return holes.isEmpty() && rifts.isEmpty() && stars.isEmpty() && novas.isEmpty() && shatters.isEmpty();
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
		return new Frame(holes, rifts, stars, novas, shatters);
	}

	/** Everything in {@code frame}, relative to an entity at {@code base}. */
	public static void submit(Frame frame, Vec3 base, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (frame == null || frame.empty()) return;
		Vec3 cam = camera.pos.subtract(base);
		org.joml.Vector3f r = camera.orientation.transform(new org.joml.Vector3f(1.0F, 0.0F, 0.0F));
		org.joml.Vector3f u = camera.orientation.transform(new org.joml.Vector3f(0.0F, 1.0F, 0.0F));
		Vec3 right = new Vec3(r.x(), r.y(), r.z()), up = new Vec3(u.x(), u.y(), u.z());
		if (!frame.holes.isEmpty() || !frame.stars.isEmpty() || !frame.novas.isEmpty() || !frame.shatters.isEmpty()) {
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(FX), (p, vc) -> {
				for (Shatter sh : frame.shatters) shatter(vc, p, sh, base, cam, right, up);
				for (Nova n : frame.novas) nova(vc, p, n, base, cam, right, up);
				for (Hole h : frame.holes) hole(vc, p, h, base, cam, right, up);
				for (Star s : frame.stars) star(vc, p, s, base, cam, right, up);
			});
		}
		if (!frame.rifts.isEmpty()) {
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(RIFT), (p, vc) -> {
				for (Rift f : frame.rifts) rift(vc, p, f, base, cam);
			});
		}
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
