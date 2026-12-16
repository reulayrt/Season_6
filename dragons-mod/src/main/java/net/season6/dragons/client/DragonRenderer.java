package net.season6.dragons.client;

import java.util.function.IntFunction;

import org.joml.Vector3fc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.boss.DragonBoss;
import net.season6.dragons.boss.Vorgrath;

/**
 * Draws a dragon boss: the generated box model at {@link #SCALE}, its glow texture full-bright on top (phase 2 has a
 * brighter one), and no vanilla death roll (the death animation does it). Fire dragons also get their breath drawn as
 * a solid jet of flame: a ribbon from the mouth along the synced breath direction (cut short where it hits
 * a block), widening like the damage cone, a flame texture scrolling outward along them.
 */
public class DragonRenderer extends MobRenderer<DragonBoss, DragonRenderState, DragonModel> {
	/** Model units are 1/16 block; the dragons are modelled at half size. */
	public static final float SCALE = 2.0F;
	private static final int FULL_BRIGHT = 0xF000F0;
	/** Jet: longest reach, blocks per texture tile, tiles per tick the flame races outward, segments. */
	private static final double JET_MAX = 26.0, JET_TILE = 3.2, JET_SPEED = 0.42;
	private static final int JET_SEGMENTS = 22;
	/** Phase-change tendrils: segments, ticks their tails take to be pulled into the orb, tiles per tick flowing in. Nova length. */
	private static final int STREAM_SEGMENTS = 24, STREAM_RETRACT = 8;
	private static final double STREAM_SPEED = 0.55;
	private static final float NOVA_TICKS = 16.0F;

	private final Identifier texture, glow, glow2, jet, core;
	private final IntFunction<String> actions;

	public DragonRenderer(EntityRendererProvider.Context ctx, DragonKind kind, IntFunction<String> actions) {
		super(ctx, new DragonModel(Geo.model(ctx.getResourceManager(), Dragons.id("geo/" + kind.id + ".json")),
				Geo.animations(ctx.getResourceManager(), Dragons.id("anim/" + kind.id + ".json"))), 3.5F);
		this.actions = actions;
		String base = "textures/entity/" + kind.id + "/" + kind.id;
		texture = Dragons.id(base + ".png");
		glow = Dragons.id(base + "_glow.png");
		glow2 = Dragons.id(base + "_glow2.png");
		jet = kind == DragonKind.VORGRATH ? Dragons.id("textures/entity/vorgrath/flame_jet.png") : null;
		core = kind == DragonKind.VORGRATH ? Dragons.id("textures/entity/vorgrath/fire_core.png") : null;
		addLayer(new Glow(this));
	}

	@Override
	public DragonRenderState createRenderState() {
		return new DragonRenderState();
	}

	@Override
	public void extractRenderState(DragonBoss e, DragonRenderState s, float partial) {
		super.extractRenderState(e, s, partial);
		s.phase = e.phase();
		s.dying = e.isDeadOrDying();
		s.sleeping = s.phase == 0 && !s.dying;
		s.flying = e.isFlying();
		s.action = e.clientAction == DragonBoss.ACTION_NONE ? null : actions.apply(e.clientAction);
		s.actionMs = e.actionAnim.isStarted() ? e.actionAnim.getTimeInMillis(s.ageInTicks) : -1;
		s.hasRedOverlay = e.hurtTime > 0 && !s.dying;
		s.pitch = e.getXRot(partial);
		s.bank = Mth.lerp(partial, e.bankO, e.bank);
		s.jetLen = 0.0F;
		s.orb = 0.0F;
		s.glowFade = 0.0F;
		s.streamCount = 0;
		s.nova = -1.0F;
		if (core != null && "phase".equals(s.action) && s.actionMs >= 0 && !s.dying) {
			// the phase change: an orb of fire swelling at her chest while she channels, her glow coming on
			float t = s.actionMs / 50.0F;
			float yaw = s.bodyRot * Mth.DEG_TO_RAD;
			float ox = (float) (-Mth.sin(yaw) * Vorgrath.ORB_FWD), oy = (float) Vorgrath.ORB_UP, oz = (float) (Mth.cos(yaw) * Vorgrath.ORB_FWD);
			s.orb = Vorgrath.orbRadius(t);
			if (s.orb > 0.0F) {
				s.orbX = ox;
				s.orbY = oy;
				s.orbZ = oz;
				s.orbHot = Vorgrath.orbHeat(t);
			}
			// tendrils of fire from the pillar crowns and the moat into the orb
			if (e instanceof Vorgrath v && t >= Vorgrath.CHANNEL_START && t < Vorgrath.CHANNEL_END + STREAM_RETRACT && !v.channelFrom.isEmpty()) {
				int n = Math.min(64, v.channelFrom.size());
				if (s.streams.length < n * 3) s.streams = new float[n * 3];
				for (int i = 0; i < n; i++) {
					Vec3 f = v.channelFrom.get(i);
					s.streams[i * 3] = (float) (f.x - s.x);
					s.streams[i * 3 + 1] = (float) (f.y - s.y);
					s.streams[i * 3 + 2] = (float) (f.z - s.z);
				}
				s.streamCount = n;
				s.streamT = t;
				s.orbX = ox;
				s.orbY = oy;
				s.orbZ = oz;
			}
			// the burst: a nova of fire from the orb
			if (t >= Vorgrath.BURST && t < Vorgrath.BURST + NOVA_TICKS) {
				s.nova = (t - Vorgrath.BURST) / NOVA_TICKS;
				s.novaX = ox;
				s.novaY = oy;
				s.novaZ = oz;
			}
			if (s.phase < 2) s.glowFade = Vorgrath.glowFade(t) * (0.8F + 0.2F * Mth.sin(s.ageInTicks * (0.3F + Vorgrath.glowFade(t) * 0.9F)));
		}
		Vector3fc b = e.breathState();
		if (jet != null && b.x() > 0.0F && !s.dying) {
			float yaw = s.bodyRot * Mth.DEG_TO_RAD, pitch = b.z() * Mth.DEG_TO_RAD;
			Vec3 dir = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
			Vec3 rel = new Vec3(-Mth.sin(yaw) * b.x(), b.y(), Mth.cos(yaw) * b.x());
			Vec3 mouth = new Vec3(s.x, s.y, s.z).add(rel);
			BlockHitResult hit = e.level().clip(new ClipContext(mouth, mouth.add(dir.scale(JET_MAX)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
			double len = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().distanceTo(mouth) + 0.6 : JET_MAX;
			float grow = Math.min(1.0F, (e.breathTicks + partial) / 5.0F);
			s.jetX = (float) rel.x;
			s.jetY = (float) rel.y;
			s.jetZ = (float) rel.z;
			s.jetDx = (float) dir.x;
			s.jetDy = (float) dir.y;
			s.jetDz = (float) dir.z;
			s.jetLen = (float) (len * grow);
		}
	}

	@Override
	public void submit(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(s, pose, collector, camera);
		if (jet != null && s.jetLen > 0.3F) submitJet(s, pose, collector, camera);
		if (core != null && s.orb > 0.0F) submitOrb(s, pose, collector, camera);
		if (jet != null && s.streamCount > 0) submitStreams(s, pose, collector, camera);
		if (core != null && s.nova >= 0.0F) submitNova(s, pose, collector, camera);
	}

	/** During the phase change the tendrils and the nova reach far past her hitbox: always drawn. */
	@Override
	public boolean shouldRender(DragonBoss e, Frustum frustum, double x, double y, double z) {
		if (core != null && e.clientAction == Vorgrath.PHASE) return true;
		return super.shouldRender(e, frustum, x, y, z);
	}

	/**
	 * The channel: a ribbon of flame from every source (pillar crowns, moat) arcing up and into the orb, the flame
	 * texture racing inward. They reach out one after another, thicken as she draws harder, sway, and at the end of the
	 * channel their tails are pulled in after them.
	 */
	private void submitStreams(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		Vec3 cam = camera.pos.subtract(s.x, s.y, s.z);
		Vec3 orb = new Vec3(s.orbX, s.orbY, s.orbZ);
		float t = s.streamT, age = s.ageInTicks;
		float k = Mth.clamp((t - Vorgrath.CHANNEL_START) / (float) (Vorgrath.CHANNEL_END - Vorgrath.CHANNEL_START), 0.0F, 1.0F);
		double tail = Mth.clamp((t - (Vorgrath.CHANNEL_END - 2)) / (double) STREAM_RETRACT, 0.0, 1.0);
		int n = s.streamCount;
		float[] src = s.streams;
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(jet), (p, vc) -> {
			for (int i = 0; i < n; i++) {
				double start = Vorgrath.CHANNEL_START + (i % 8) * 3.5 + (i / 8) * 1.7;
				double head = Mth.clamp((t - start) / 14.0, 0.0, 1.0);
				if (head <= tail + 0.02) continue;
				Vec3 a = new Vec3(src[i * 3], src[i * 3 + 1], src[i * 3 + 2]);
				stream(vc, p, a, orb, cam, i, tail, head, k, age);
			}
		});
	}

	private static void stream(VertexConsumer vc, PoseStack.Pose p, Vec3 from, Vec3 to, Vec3 cam, int i, double tail, double head, float k, float age) {
		Vec3 span = to.subtract(from);
		double len = span.length();
		Vec3 flat = new Vec3(-span.z, 0.0, span.x);
		flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : flat.normalize();
		// a high arc that leans sideways, swaying
		Vec3 ctrl = from.add(span.scale(0.5)).add(0.0, 3.0 + len * 0.18, 0.0).add(flat.scale(Mth.sin(age * 0.07F + i * 1.7F) * (2.0 + len * 0.05)));
		Vec3[] pts = new Vec3[STREAM_SEGMENTS + 1];
		double[] hw = new double[STREAM_SEGMENTS + 1];
		int[] col = new int[STREAM_SEGMENTS + 1];
		double w = 0.3 + 0.7 * k;
		for (int j = 0; j <= STREAM_SEGMENTS; j++) {
			double u = Mth.lerp(j / (double) STREAM_SEGMENTS, tail, head), v = 1.0 - u;
			Vec3 q = from.scale(v * v).add(ctrl.scale(2 * u * v)).add(to.scale(u * u));
			// a living wobble across the line
			double wob = Math.sin(Math.PI * u) * Math.sin(age * 0.31 + i * 2.3 + u * 7.0) * 0.55;
			pts[j] = q.add(flat.scale(wob)).add(0.0, Math.sin(age * 0.23 + i + u * 5.0) * 0.3 * Math.sin(Math.PI * u), 0.0);
			hw[j] = w * (0.75 + 0.35 * Math.sin(Math.PI * u)) * (1.0 - 0.55 * u * u);
			// fades in at the source, at the growing head and at the retreating tail; whiter toward the orb
			double fa = Math.min(1.0, u / 0.06) * Math.min(1.0, (head - u) / 0.08 + (head >= 1.0 ? 1.0 : 0.0)) * Math.min(1.0, (u - tail) / 0.08 + (tail <= 0.0 ? 1.0 : 0.0));
			int alpha = (int) (Mth.clamp(fa, 0.0, 1.0) * (0.55 + 0.4 * k) * 255);
			int g = (int) (255 * Mth.lerp(u, 0.6, 0.92)), b = (int) (255 * Mth.lerp(u, 0.3, 0.72));
			col[j] = alpha << 24 | 255 << 16 | g << 8 | b;
		}
		strip(vc, p, pts, hw, col, cam, JET_TILE, age * STREAM_SPEED);
	}

	/** A ribbon along a line of points, square to the line of sight at each, the texture scrolling along it. */
	private static void strip(VertexConsumer vc, PoseStack.Pose p, Vec3[] pts, double[] hw, int[] col, Vec3 cam, double tile, double scroll) {
		int m = pts.length;
		Vec3[] sides = new Vec3[m];
		for (int j = 0; j < m; j++) {
			Vec3 tan = pts[Math.min(m - 1, j + 1)].subtract(pts[Math.max(0, j - 1)]);
			sides[j] = side(pts[j], tan.lengthSqr() < 1.0E-8 ? new Vec3(0, 1, 0) : tan.normalize(), cam, hw[j]);
		}
		double d = 0.0;
		for (int j = 0; j + 1 < m; j++) {
			double seg = pts[j + 1].distanceTo(pts[j]);
			double u = d / tile - scroll, du = seg / tile;
			double f0 = u - Math.floor(u);
			if (f0 + du <= 1.0) {
				quad(vc, p, pts[j], pts[j + 1], sides[j], sides[j + 1], col[j], col[j + 1], (float) f0, (float) (f0 + du));
			} else {
				float c = (float) ((1.0 - f0) / du);
				Vec3 mid = pts[j].lerp(pts[j + 1], c), sm = sides[j].lerp(sides[j + 1], c);
				int cm = ARGB.linearLerp(c, col[j], col[j + 1]);
				quad(vc, p, pts[j], mid, sides[j], sm, col[j], cm, (float) f0, 1.0F);
				quad(vc, p, mid, pts[j + 1], sm, sides[j + 1], cm, col[j + 1], 0.0F, (float) Math.min(1.0, f0 + du - 1.0));
			}
			d += seg;
		}
	}

	/** The burst: a ball of white-hot fire swelling out of the orb and fading, a wider, redder one behind it. */
	private void submitNova(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		org.joml.Vector3f r = camera.orientation.transform(new org.joml.Vector3f(1.0F, 0.0F, 0.0F));
		org.joml.Vector3f u = camera.orientation.transform(new org.joml.Vector3f(0.0F, 1.0F, 0.0F));
		Vec3 right = new Vec3(r.x(), r.y(), r.z()), up = new Vec3(u.x(), u.y(), u.z());
		Vec3 c = new Vec3(s.novaX, s.novaY, s.novaZ);
		float n = s.nova, ease = 1.0F - (1.0F - n) * (1.0F - n) * (1.0F - n);
		float inner = 1.5F + 20.0F * ease, outer = 3.0F + 34.0F * (1.0F - (1.0F - n) * (1.0F - n));
		int a1 = (int) (Math.pow(1.0F - n, 1.6) * 0.95F * 255), a2 = (int) (Math.pow(1.0F - n, 1.2) * 0.6F * 255);
		int g1 = (int) (255 * Mth.lerp(n, 0.97F, 0.62F)), b1 = (int) (255 * Mth.lerp(n, 0.85F, 0.25F));
		int hot = a1 << 24 | 255 << 16 | g1 << 8 | b1, red = a2 << 24 | 255 << 16 | (int) (255 * 0.45F) << 8 | (int) (255 * 0.12F);
		float spin = s.ageInTicks * 0.04F;
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(core), (p, vc) -> {
			billboard(vc, p, c, right, up, outer, -spin, red);
			billboard(vc, p, c, right, up, inner, spin, hot);
		});
	}

	/**
	 * The orb of fire: two billboards facing the camera, a big soft halo and a bright core turning the other way,
	 * flickering in size; whiter as it is pressed together.
	 */
	private void submitOrb(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		org.joml.Vector3f r = camera.orientation.transform(new org.joml.Vector3f(1.0F, 0.0F, 0.0F));
		org.joml.Vector3f u = camera.orientation.transform(new org.joml.Vector3f(0.0F, 1.0F, 0.0F));
		Vec3 right = new Vec3(r.x(), r.y(), r.z()), up = new Vec3(u.x(), u.y(), u.z());
		Vec3 c = new Vec3(s.orbX, s.orbY, s.orbZ);
		float t = s.ageInTicks, flicker = 1.0F + 0.06F * Mth.sin(t * 1.7F) + 0.04F * Mth.sin(t * 2.9F + 1.0F);
		float size = s.orb * flicker, hot = s.orbHot;
		int g = (int) (Mth.lerp(hot, 0.86F, 1.0F) * 255), bl = (int) (Mth.lerp(hot, 0.62F, 0.95F) * 255);
		int halo = (int) (0.55F * 255) << 24 | 255 << 16 | g << 8 | bl, heart = 0xFF << 24 | 255 << 16 | g << 8 | bl;
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(core), (p, vc) -> {
			billboard(vc, p, c, right, up, size * 1.7F, t * 0.05F, halo);
			billboard(vc, p, c, right, up, size, -t * 0.09F, heart);
		});
	}

	private static void billboard(VertexConsumer vc, PoseStack.Pose p, Vec3 c, Vec3 right, Vec3 up, float half, float angle, int argb) {
		double cs = Math.cos(angle), sn = Math.sin(angle);
		Vec3 a = right.scale(cs).add(up.scale(sn)).scale(half), b = up.scale(cs).subtract(right.scale(sn)).scale(half);
		Vec3 p0 = c.subtract(a).subtract(b), p1 = c.add(a).subtract(b), p2 = c.add(a).add(b), p3 = c.subtract(a).add(b);
		vertex(vc, p, p0, argb, 0.0F, 1.0F);
		vertex(vc, p, p1, argb, 1.0F, 1.0F);
		vertex(vc, p, p2, argb, 1.0F, 0.0F);
		vertex(vc, p, p3, argb, 0.0F, 0.0F);
		vertex(vc, p, p3, argb, 0.0F, 0.0F);
		vertex(vc, p, p2, argb, 1.0F, 0.0F);
		vertex(vc, p, p1, argb, 1.0F, 1.0F);
		vertex(vc, p, p0, argb, 0.0F, 1.0F);
	}

	/** The breath jet: a ribbon along the breath, turned toward the camera at every point along it, double-sided. */
	private void submitJet(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		Vec3 dir = new Vec3(s.jetDx, s.jetDy, s.jetDz);
		Vec3 from = new Vec3(s.jetX, s.jetY, s.jetZ);
		Vec3 cam = camera.pos.subtract(s.x, s.y, s.z); // camera relative to the dragon
		float len = s.jetLen, t = s.ageInTicks;
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(jet), (p, vc) -> ribbon(vc, p, from, dir, cam, len, t));
	}

	/** Across the jet at a point, square to the line of sight, half the given width long. */
	private static Vec3 side(Vec3 at, Vec3 dir, Vec3 cam, double width) {
		Vec3 f = dir.cross(cam.subtract(at));
		if (f.lengthSqr() < 1.0E-6) f = dir.cross(new Vec3(0, 1, 0));
		if (f.lengthSqr() < 1.0E-6) f = new Vec3(1, 0, 0);
		return f.normalize().scale(width);
	}

	private static void ribbon(VertexConsumer vc, PoseStack.Pose p, Vec3 from, Vec3 dir, Vec3 cam, float len, float t) {
		for (int i = 0; i < JET_SEGMENTS; i++) {
			double d0 = len * i / JET_SEGMENTS, d1 = len * (i + 1) / JET_SEGMENTS;
			Vec3 a = from.add(dir.scale(d0)), b = from.add(dir.scale(d1));
			Vec3 sa = side(a, dir, cam, halfWidth(d0)), sb = side(b, dir, cam, halfWidth(d1));
			// the texture scrolls along the jet; UVs stay within 0..1 (a segment crossing a tile edge is split), so it
			// doesn't depend on the texture wrapping
			double u = d0 / JET_TILE - t * JET_SPEED, du = (d1 - d0) / JET_TILE;
			double f0 = u - Math.floor(u);
			if (f0 + du <= 1.0) {
				quad(vc, p, a, b, sa, sb, colour(d0, len), colour(d1, len), (float) f0, (float) (f0 + du));
			} else {
				double k = (1.0 - f0) / du, dm = d0 + (d1 - d0) * k;
				Vec3 m = from.add(dir.scale(dm)), sm = side(m, dir, cam, halfWidth(dm));
				int cm = colour(dm, len);
				quad(vc, p, a, m, sa, sm, colour(d0, len), cm, (float) f0, 1.0F);
				quad(vc, p, m, b, sm, sb, cm, colour(d1, len), 0.0F, (float) (f0 + du - 1.0));
			}
		}
	}

	/** One stretch of ribbon, both windings so it shows from either side. */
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

	/** Matches the damage cone (12 degrees): narrow at the mouth, ~4 blocks across at 18. */
	private static double halfWidth(double d) {
		return 0.32 + d * 0.2;
	}

	/** Fades in at the mouth and out at the tip; reddens a little toward the end. */
	private static int colour(double d, float len) {
		double k = d / Math.max(0.01, len);
		double a = Math.min(1.0, d / 0.9) * (d > len - 2.5 ? Math.max(0.0, (len - d) / 2.5) : 1.0);
		int alpha = (int) (Mth.clamp(a, 0.0, 1.0) * 255);
		int g = (int) (255 * (1.0 - 0.22 * k)), bl = (int) (255 * (1.0 - 0.45 * k));
		return alpha << 24 | 255 << 16 | g << 8 | bl;
	}

	private static void vertex(VertexConsumer vc, PoseStack.Pose p, Vec3 v, int argb, float u, float w) {
		vc.addVertex(p, (float) v.x, (float) v.y, (float) v.z).setColor(argb).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(FULL_BRIGHT).setNormal(p, 0.0F, 1.0F, 0.0F);
	}

	@Override
	public Identifier getTextureLocation(DragonRenderState s) {
		return texture;
	}

	@Override
	protected void setupRotations(DragonRenderState s, PoseStack pose, float bodyRot, float scale) {
		pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
		if (s.pitch != 0.0F || s.bank != 0.0F) {
			// the model faces -z here: nose down is a negative turn about x, a right bank a negative turn about z
			pose.translate(0.0, DragonBoss.PIVOT_UP, 0.0);
			if (s.pitch != 0.0F) pose.mulPose(Axis.XP.rotationDegrees(-s.pitch));
			if (s.bank != 0.0F) pose.mulPose(Axis.ZP.rotationDegrees(-s.bank));
			pose.translate(0.0, -DragonBoss.PIVOT_UP, 0.0);
		}
	}

	@Override
	protected void scale(DragonRenderState s, PoseStack pose) {
		pose.scale(SCALE, SCALE, SCALE);
	}

	@Override
	protected AABB getBoundingBoxForCulling(DragonBoss e) {
		// a breathing dragon's jet reaches far beyond its body
		double r = e.breathState().x() > 0.0F ? 28.0 : 10.0;
		return e.getBoundingBox().inflate(r, e.getXRot() != 0.0F ? 12.0 : 6.0, r);
	}

	@Override
	protected boolean shouldShowName(DragonBoss e, double distSq) {
		return false;
	}

	private class Glow extends RenderLayer<DragonRenderState, DragonModel> {
		Glow(RenderLayerParent<DragonRenderState, DragonModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack pose, SubmitNodeCollector collector, int light, DragonRenderState s, float yRot, float xRot) {
			if (s.isInvisible) return;
			collector.order(1).submitModel(getParentModel(), s, pose, RenderTypes.eyes(s.phase >= 2 ? glow2 : glow), light,
					OverlayTexture.NO_OVERLAY, s.outlineColor, null);
			if (s.glowFade > 0.01F && s.phase < 2) {
				// building up to phase 2: its blazing cracks come on, pulsing (additive, so a darker tint is fainter)
				int v = (int) (Mth.clamp(s.glowFade, 0.0F, 1.0F) * 255);
				collector.order(2).submitModel(getParentModel(), s, pose, RenderTypes.eyes(glow2), light, OverlayTexture.NO_OVERLAY,
						v << 24 | v << 16 | v << 8 | v, null, s.outlineColor, null);
			}
		}
	}
}
