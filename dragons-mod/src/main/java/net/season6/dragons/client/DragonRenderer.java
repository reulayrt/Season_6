package net.season6.dragons.client;

import java.util.function.IntFunction;

import org.joml.Vector3fc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.boss.DragonBoss;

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

	private final Identifier texture, glow, glow2, jet;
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
		}
	}
}
