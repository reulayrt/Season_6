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
import net.season6.dragons.boss.Ender;
import net.season6.dragons.boss.Glacius;
import net.season6.dragons.boss.Mythrax;
import net.season6.dragons.boss.Vorgrath;

/**
 * Draws a dragon boss: the generated box model at {@link #SCALE}, its glow texture full-bright on top (phase 2 has a
 * brighter one), and no vanilla death roll (the death animation does it). The breath is drawn as a jet: a ribbon from
 * the mouth along the synced breath direction (cut short where it hits a block), widening like the damage cone, its
 * texture scrolling outward (Vorgrath: solid flame; Glacius since 1.7.0: a white core of freezing breath inside a wider,
 * softer billow of frost). Vorgrath's phase change adds the orb, tendrils and nova; Glacius' (the long winter) the ice
 * cocoon and, from then on, the aurora over her arena.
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
	/** Frost jet reach (the perch breath reaches 30). Cocoon: centre height and half-lengths (forward, up, side) round her curled-up body. */
	private static final double FROST_JET_MAX = 30.0, COC_UP = 2.2, COC_F = 7.2, COC_U = 3.7, COC_S = 4.7;
	private static final Crystal[] CRYSTALS = crystals(128);

	private final Identifier texture, glow, glow2, jet, core, crystal, frostCore, auroraTex, orbTex;
	private static final Identifier BOLT_TEX = Dragons.id("textures/entity/mythrax/bolt.png");
	private final boolean frost, storm, voidK;
	private final IntFunction<String> actions;

	public DragonRenderer(EntityRendererProvider.Context ctx, DragonKind kind, IntFunction<String> actions) {
		super(ctx, new DragonModel(Geo.model(ctx.getResourceManager(), Dragons.id("geo/" + kind.id + ".json")),
				Geo.animations(ctx.getResourceManager(), Dragons.id("anim/" + kind.id + ".json"))), 3.5F);
		this.actions = actions;
		String base = "textures/entity/" + kind.id + "/" + kind.id;
		texture = Dragons.id(base + ".png");
		glow = Dragons.id(base + "_glow.png");
		glow2 = Dragons.id(base + "_glow2.png");
		frost = kind == DragonKind.GLACIUS;
		voidK = kind == DragonKind.ENDER;
		jet = kind == DragonKind.VORGRATH ? Dragons.id("textures/entity/vorgrath/flame_jet.png") : frost ? Dragons.id("textures/entity/glacius/frost_jet.png")
				: voidK ? Dragons.id("textures/entity/ender/void_jet.png") : null;
		core = kind == DragonKind.VORGRATH ? Dragons.id("textures/entity/vorgrath/fire_core.png") : null;
		crystal = Dragons.id("textures/entity/glacius/ice_crystal.png");
		frostCore = Dragons.id("textures/entity/glacius/frost_core.png");
		auroraTex = Dragons.id("textures/entity/glacius/aurora.png");
		storm = kind == DragonKind.MYTHRAX;
		orbTex = Dragons.id("textures/entity/mythrax/orb.png");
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
		s.cocoon = 0.0F;
		s.shatter = -1.0F;
		s.aurora = 0.0F;
		s.spokeT = -1.0F;
		s.bolts = null;
		s.orbCount = 0;
		s.voidFrame = null;
		s.voidScale = 1.0F;
		if (frost) extractWinter(e, s);
		if (storm) extractStorm(e, s, partial);
		if (voidK) extractVoid(e, s, partial);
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
		if ((jet != null || storm) && b.x() > 0.0F && !s.dying) {
			float yaw = s.bodyRot * Mth.DEG_TO_RAD, pitch = b.z() * Mth.DEG_TO_RAD;
			Vec3 dir = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
			Vec3 rel = new Vec3(-Mth.sin(yaw) * b.x(), b.y(), Mth.cos(yaw) * b.x());
			Vec3 mouth = new Vec3(s.x, s.y, s.z).add(rel);
			double max = frost ? FROST_JET_MAX : storm ? Mythrax.BEAM_MAX : voidK ? Ender.BEAM_MAX : JET_MAX;
			BlockHitResult hit = e.level().clip(new ClipContext(mouth, mouth.add(dir.scale(max)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
			double len = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().distanceTo(mouth) + 0.6 : max;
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
		if (frost && (s.cocoon > 0.0F || s.shatter >= 0.0F && s.shatter < 1.0F)) submitCocoon(s, pose, collector, camera);
		if (frost && s.aurora > 0.0F) submitAurora(s, pose, collector);
		if (storm && s.jetLen > 0.3F) submitBeam(s, pose, collector, camera);
		if (storm && s.spokeT >= 0.0F) submitSpokes(s, pose, collector, camera);
		if (s.bolts != null && !s.bolts.isEmpty()) submitBolts(s, pose, collector, camera);
		if (s.orbCount > 0) submitOrbs(s, pose, collector, camera);
		if (s.voidFrame != null) VoidRender.submit(s.voidFrame, new Vec3(s.x, s.y, s.z), pose, collector, camera);
	}

	// ---- the Ascendant: the void ----------------------------------------------------------------------------------

	/** The Ascendant: hidden while sunk into a rift or through a portal; shrinking into its own singularity as it dies; the void effects (drawn by one, {@link VoidFx#owner}). */
	private static void extractVoid(DragonBoss e, DragonRenderState s, float partial) {
		int action = e.clientAction;
		if (!s.dying && (Ender.hidden(action, e.actionTicks()) || e instanceof Ender c && c.isCloaked())) {
			s.isInvisible = true;
			s.isInvisibleToPlayer = true;
			s.shadowRadius = 0.0F;
		}
		s.voidScale = Ender.deathScale(action, e.actionTicks() + partial);
		if (s.voidScale < 0.02F) {
			s.isInvisible = true;
			s.shadowRadius = 0.0F;
		}
		if (e instanceof Ender d && VoidFx.owner(d)) s.voidFrame = VoidRender.frame(partial);
	}

	// ---- Mythrax: lightning ------------------------------------------------------------------------------------

	/** Mythrax: hidden while blinked away; his spokes; the bolts and orbs (drawn by one Mythrax, {@link StormFx#owner}). */
	private static void extractStorm(DragonBoss e, DragonRenderState s, float partial) {
		int action = e.clientAction;
		float t = e.actionTicks() + partial;
		if (!s.dying && Mythrax.hidden(action, e.actionTicks())) {
			s.isInvisible = true;
			s.isInvisibleToPlayer = true;
			s.shadowRadius = 0.0F;
		}
		if ((action == Mythrax.SPOKES || action == Mythrax.SPOKES_CCW) && t >= Mythrax.SPOKES_SHOW && t < Mythrax.SPOKES_OFF && !s.dying) {
			s.spokeT = t;
			s.spokeA0 = (float) Mythrax.spokeAngle(e.getYRot(), action == Mythrax.SPOKES_CCW, t);
		}
		if (e instanceof Mythrax m && StormFx.owner(m)) {
			s.bolts = Bolts.lines();
			s.orbCount = Orbs.positions(partial, s.orbs);
		}
	}

	/** The lightning breath: a jagged white-gold bolt from the mouth, a new shape every tick, two thin arcs twisting round it. */
	private void submitBeam(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		Vec3 from = new Vec3(s.jetX, s.jetY, s.jetZ), dir = new Vec3(s.jetDx, s.jetDy, s.jetDz);
		Vec3 to = from.add(dir.scale(s.jetLen));
		Vec3 cam = camera.pos.subtract(s.x, s.y, s.z);
		java.util.Random r = new java.util.Random((long) (int) s.ageInTicks * 7349L + 17);
		Vec3[] main = Bolts.jag(from, to, 0.06, r);
		Vec3[] arc1 = Bolts.jag(from, to, 0.16, r), arc2 = Bolts.jag(from, to, 0.2, r);
		boolean shaders = SoftLayer.shaderPack();
		collector.submitCustomGeometry(pose, boltType(shaders), (p, vc) -> {
			bolt(vc, p, main, widths(main, 0.85, 0.5), fades(main, 1.0F), cam, shaders);
			bolt(vc, p, arc1, widths(arc1, 0.26, 0.4), fades(arc1, 0.9F), cam, shaders);
			bolt(vc, p, arc2, widths(arc2, 0.2, 0.4), fades(arc2, 0.8F), cam, shaders);
		});
	}

	/**
	 * Mythrax's lightning goes on vanilla's additive lightning layer (light adds up, so it glows against the night: a
	 * translucent ribbon read as a dull khaki tube). Photon draws that layer plain white, so with a shader pack it falls
	 * back to the textured emissive ribbon (the colour in bolt.png).
	 */
	private static net.minecraft.client.renderer.rendertype.RenderType boltType(boolean shaders) {
		return shaders ? RenderTypes.entityTranslucentEmissive(BOLT_TEX) : RenderTypes.lightning();
	}

	/**
	 * One bolt along pts: hw is the whole glow's half-width, col its white-with-alpha fade. On the lightning layer: a
	 * golden glow, a yellow body and a white-hot core as plain colour strips, each lifted a hair toward the camera so the
	 * layers never fight over depth. Within {@link #BOLT_NEAR} blocks of the camera it fades out, so a bolt passing right
	 * by doesn't fill the screen with flat glow.
	 */
	private static void bolt(VertexConsumer vc, PoseStack.Pose p, Vec3[] pts, double[] hw, int[] colIn, Vec3 cam, boolean shaders) {
		int[] col = new int[pts.length];
		for (int j = 0; j < pts.length; j++) {
			double k = Mth.clamp((pts[j].distanceTo(cam) - 1.0) / (BOLT_NEAR - 1.0), 0.0, 1.0);
			col[j] = (int) ((colIn[j] >>> 24) * k * k) << 24 | (colIn[j] & 0xFFFFFF);
		}
		if (shaders) {
			// a shader pack (Photon) tone-maps the bright texture toward white: tint it so the core stays yellow
			for (int j = 0; j < col.length; j++) col[j] = col[j] & 0xFF000000 | SHADER_TINT;
			strip(vc, p, pts, hw, col, cam, 1000.0, 0.0);
			return;
		}
		layer(vc, p, pts, hw, col, cam, 1.0, 0xFFA81E, 0.32, 0.0);
		layer(vc, p, pts, hw, col, cam, 0.4, 0xFFDC3C, 0.8, 0.03);
		layer(vc, p, pts, hw, col, cam, 0.12, 0xFFFFF2, 1.0, 0.06);
	}

	private static final double BOLT_NEAR = 6.0;
	private static final int SHADER_TINT = 0xFFE680;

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
		strip(vc, p, q, w, c, cam, 1000.0, 0.0);
	}

	/** Half-width along a line: {@code w}, swelling from {@code start} of it at the first point. */
	private static double[] widths(Vec3[] pts, double w, double start) {
		double[] hw = new double[pts.length];
		for (int i = 0; i < pts.length; i++) hw[i] = w * Mth.lerp(Math.min(1.0, i / (pts.length * 0.15)), start, 1.0);
		return hw;
	}

	/** White, fading in over the first points and out over the last few. */
	private static int[] fades(Vec3[] pts, float alpha) {
		int[] col = new int[pts.length];
		int n = pts.length;
		for (int i = 0; i < n; i++) {
			double a = Math.min(1.0, (i + 1) / 3.0) * Math.min(1.0, (n - i) / 4.0) * alpha;
			col[i] = (int) (a * 255) << 24 | 0xFFFFFF;
		}
		return col;
	}

	/** Phase 2's spokes: a faint flickering line on the floor while they're coming, then four bolts turning round him. */
	private void submitSpokes(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		Vec3 cam = camera.pos.subtract(s.x, s.y, s.z);
		float t = s.spokeT;
		boolean live = t >= Mythrax.SPOKES_ON;
		float out = Mth.clamp((Mythrax.SPOKES_OFF - t) / 6.0F, 0.0F, 1.0F);
		boolean shaders = SoftLayer.shaderPack();
		collector.submitCustomGeometry(pose, boltType(shaders), (p, vc) -> {
			for (int i = 0; i < 4; i++) {
				double a = s.spokeA0 + i * Math.PI / 2;
				Vec3 d = new Vec3(Math.cos(a), 0.0, Math.sin(a));
				if (!live) {
					Vec3[] pts = new Vec3[9];
					for (int j = 0; j < pts.length; j++) pts[j] = d.scale(2.0 + (Mythrax.SPOKE_R - 2.0) * j / 8.0).add(0, 0.15, 0);
					float a0 = 0.3F + 0.2F * Mth.sin(t * 1.7F + i);
					bolt(vc, p, pts, widths(pts, 0.14, 1.0), fades(pts, a0), cam, shaders);
				} else {
					java.util.Random r = new java.util.Random((long) ((int) t / 2) * 977L + i * 31L);
					Vec3[] pts = Bolts.jag(d.scale(1.8).add(0, 0.7, 0), d.scale(Mythrax.SPOKE_R).add(0, 0.5, 0), 0.1, r);
					bolt(vc, p, pts, widths(pts, 0.55, 0.6), fades(pts, 0.95F * out), cam, shaders);
				}
			}
		});
	}

	/** Every bolt in the air (world positions, drawn relative to this dragon). */
	private void submitBolts(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		submitBolts(s.bolts, new Vec3(s.x, s.y, s.z), pose, collector, camera);
	}

	/** Draws bolts (world positions) relative to an entity at {@code base}; also used by a young Mythrax when no boss draws them. */
	public static void submitBolts(java.util.List<Bolts.Line> lines, Vec3 base, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		Vec3 cam = camera.pos.subtract(base);
		boolean shaders = SoftLayer.shaderPack();
		collector.submitCustomGeometry(pose, boltType(shaders), (p, vc) -> {
			for (Bolts.Line l : lines) {
				Vec3[] rel = new Vec3[l.pts().length];
				for (int i = 0; i < rel.length; i++) rel[i] = l.pts()[i].subtract(base);
				bolt(vc, p, rel, l.hw(), l.col(), cam, shaders);
			}
		});
	}

	/** Balls of lightning: a soft golden halo and a white-hot crackling heart, flickering, turning. */
	private void submitOrbs(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		org.joml.Vector3f r = camera.orientation.transform(new org.joml.Vector3f(1.0F, 0.0F, 0.0F));
		org.joml.Vector3f u = camera.orientation.transform(new org.joml.Vector3f(0.0F, 1.0F, 0.0F));
		Vec3 right = new Vec3(r.x(), r.y(), r.z()), up = new Vec3(u.x(), u.y(), u.z());
		float[] o = s.orbs[0];
		int n = s.orbCount;
		float t = s.ageInTicks;
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(orbTex), (p, vc) -> {
			for (int i = 0; i < n; i++) {
				Vec3 c = new Vec3(o[i * 3] - s.x, o[i * 3 + 1] - s.y, o[i * 3 + 2] - s.z);
				float flicker = 1.0F + 0.12F * Mth.sin(t * 2.3F + i) + 0.08F * Mth.sin(t * 3.7F + i * 2);
				billboard(vc, p, c, right, up, 1.25F * flicker, t * 0.07F + i, 0x99FFFFFF);
				billboard(vc, p, c, right, up, 0.55F * flicker, -t * 0.19F + i, 0xFFFFFFFF);
			}
		});
	}

	/** Glacius: the cocoon while her phase change runs, the aurora over her arena from the cocoon's shattering on. */
	private static void extractWinter(DragonBoss e, DragonRenderState s) {
		float t = "phase".equals(s.action) && s.actionMs >= 0 ? s.actionMs / 50.0F : -1.0F;
		if (t >= 0.0F && !s.dying) {
			s.winterT = t;
			s.cocoon = Glacius.cocoon(t);
			s.shatter = Glacius.shatter(t);
			if (s.shatter >= 1.0F) s.cocoon = 0.0F;
		}
		boolean after = t >= Glacius.SHATTER || t < 0.0F && s.phase >= 2;
		if (after && e.level().dimension().equals(DragonKind.GLACIUS.arena())) {
			s.aurora = t >= 0.0F ? Mth.clamp((t - Glacius.SHATTER) / 60.0F, 0.0F, 1.0F) : 1.0F;
			// arenas sit at (slot * 4096, 96, 0), the floor's middle
			double cx = Math.round(e.getX() / 4096.0) * 4096.0 + 0.5;
			s.skyX = (float) (cx - s.x);
			s.skyY = (float) (96.0 - s.y);
			s.skyZ = (float) (0.5 - s.z);
		}
	}

	/** During the phase change the tendrils and the nova reach far past her hitbox: always drawn. */
	@Override
	public boolean shouldRender(DragonBoss e, Frustum frustum, double x, double y, double z) {
		if (core != null && e.clientAction == Vorgrath.PHASE) return true;
		// his storm: the bolts and orbs he draws reach anywhere in the arena
		if (storm && e instanceof Mythrax m && (StormFx.inArena((net.minecraft.client.multiplayer.ClientLevel) e.level())
				|| StormFx.owner(m) && (Bolts.active() || Orbs.active() || e.breathState().x() > 0.0F || e.clientAction == Mythrax.SPOKES
						|| e.clientAction == Mythrax.SPOKES_CCW)))
			return true;
		// its singularities, rifts and stars reach anywhere in its arena
		if (voidK && e instanceof Ender d && VoidFx.owner(d) && (VoidFx.active() || e.level().dimension().equals(DragonKind.ENDER.arena()))) return true;
		// the cocoon's shards and the aurora reach far past her hitbox
		if (frost && (e.clientAction == Glacius.PHASE || e.phase() >= 2 && e.level().dimension().equals(DragonKind.GLACIUS.arena()))) return true;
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
		// one ribbon only: translucent quads are sorted one by one, so two overlapping layers drew in alternating order
		// segment by segment and the stream showed light and dark bands from afar
		if (frost) collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(jet), (p, vc) -> ribbon(vc, p, from, dir, cam, len, t, 0.36, 0.24, 0.95F, 1));
		else if (voidK) collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(jet), (p, vc) -> ribbon(vc, p, from, dir, cam, len, t, 0.5, 0.17, 1.0F, 2));
		else collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(jet), (p, vc) -> ribbon(vc, p, from, dir, cam, len, t, 0.32, 0.2, 1.0F, 0));
	}

	/** Across the jet at a point, square to the line of sight, half the given width long. */
	private static Vec3 side(Vec3 at, Vec3 dir, Vec3 cam, double width) {
		Vec3 f = dir.cross(cam.subtract(at));
		if (f.lengthSqr() < 1.0E-6) f = dir.cross(new Vec3(0, 1, 0));
		if (f.lengthSqr() < 1.0E-6) f = new Vec3(1, 0, 0);
		return f.normalize().scale(width);
	}

	/** One jet ribbon: half width w0 + w1 per block out, overall alpha, frost or fire colours. */
	private static void ribbon(VertexConsumer vc, PoseStack.Pose p, Vec3 from, Vec3 dir, Vec3 cam, float len, float t, double w0, double w1, float alpha,
			int mode) {
		for (int i = 0; i < JET_SEGMENTS; i++) {
			double d0 = len * i / JET_SEGMENTS, d1 = len * (i + 1) / JET_SEGMENTS;
			Vec3 a = from.add(dir.scale(d0)), b = from.add(dir.scale(d1));
			Vec3 sa = side(a, dir, cam, w0 + d0 * w1), sb = side(b, dir, cam, w0 + d1 * w1);
			// the texture scrolls along the jet; UVs stay within 0..1 (a segment crossing a tile edge is split), so it
			// doesn't depend on the texture wrapping
			double u = d0 / JET_TILE - t * JET_SPEED, du = (d1 - d0) / JET_TILE;
			double f0 = u - Math.floor(u);
			int c0 = colour(d0, len, alpha, mode), c1 = colour(d1, len, alpha, mode);
			if (f0 + du <= 1.0) {
				quad(vc, p, a, b, sa, sb, c0, c1, (float) f0, (float) (f0 + du));
			} else {
				double k = (1.0 - f0) / du, dm = d0 + (d1 - d0) * k;
				Vec3 m = a.lerp(b, k), sm = side(m, dir, cam, w0 + dm * w1);
				int cm = colour(dm, len, alpha, mode);
				quad(vc, p, a, m, sa, sm, c0, cm, (float) f0, 1.0F);
				quad(vc, p, m, b, sm, sb, cm, c1, 0.0F, (float) (f0 + du - 1.0));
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

	/**
	 * Fades in at the mouth and out at the tip. Fire reddens a little toward the end; frost goes from white to glacier
	 * blue and thins out over its last few blocks.
	 */
	private static int colour(double d, float len, float alpha, int mode) {
		boolean frost = mode == 1;
		double k = d / Math.max(0.01, len);
		double tail = mode == 0 ? 2.5 : 4.0;
		double a = Math.min(1.0, d / 0.9) * (d > len - tail ? Math.max(0.0, (len - d) / tail) : 1.0) * alpha;
		int al = (int) (Mth.clamp(a, 0.0, 1.0) * 255);
		if (mode == 2) {
			// the void beam: its colours are in the texture (a dark heart in violet light); a little paler at the mouth
			double w = Math.max(0.0, 1.0 - d / 2.0);
			int g = (int) (255 * Mth.lerp(w, 0.86, 1.0));
			return al << 24 | 255 << 16 | g << 8 | 255;
		}
		if (frost) {
			// white at the mouth, then icy cyan (a paler tint read as grey against the blue arena from afar)
			double w = Math.max(0.0, 1.0 - d / 2.5);
			int r = (int) (255 * Mth.lerp(w, 0.62 - 0.26 * k, 0.97)), g = (int) (255 * Mth.lerp(w, 0.9 - 0.12 * k, 1.0));
			return al << 24 | r << 16 | g << 8 | 255;
		}
		int g = (int) (255 * (1.0 - 0.22 * k)), bl = (int) (255 * (1.0 - 0.45 * k));
		return al << 24 | 255 << 16 | g << 8 | bl;
	}

	// ---- Glacius' long winter: the cocoon -------------------------------------------------------------------------

	/** One crystal of the cocoon: where it sits on the shell (unit direction: forward, up, side), its tilt, size, when it grows, how its shard flies. */
	private record Crystal(double df, double du, double ds, double tf, double tu, double ts, double len, double rad, double start, double fly,
			double sx, double sy, double sz, double spin, float shade) {}

	/** Spread evenly over the shell (a Fibonacci sphere); the ice creeps up from below, so the lower ones start first. */
	private static Crystal[] crystals(int n) {
		java.util.Random r = new java.util.Random(1709);
		Crystal[] out = new Crystal[n];
		double golden = Math.PI * (3.0 - Math.sqrt(5.0));
		for (int i = 0; i < n; i++) {
			double y = 1.0 - 2.0 * (i + 0.5) / n, rr = Math.sqrt(1.0 - y * y), a = i * golden;
			double start = (y + 1.0) * 0.5 * 0.62 + r.nextDouble() * 0.14;
			Vec3 spinAxis = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize();
			out[i] = new Crystal(rr * Math.sin(a), y, rr * Math.cos(a), r.nextGaussian() * 0.3, r.nextGaussian() * 0.3, r.nextGaussian() * 0.3,
					1.6 + r.nextDouble() * 2.4, 0.45 + r.nextDouble() * 0.55, start, 9.0 + r.nextDouble() * 12.0,
					spinAxis.x, spinAxis.y, spinAxis.z, 2.0 + r.nextDouble() * 6.0, 0.78F + r.nextFloat() * 0.22F);
		}
		return out;
	}

	/**
	 * The cocoon: a faceted shell of ice closing round her from below, studded with crystals growing outward, a cold
	 * glow at its heart beating slower and slower, blazing in the stillness; when it shatters, the crystals fly apart.
	 */
	private void submitCocoon(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		float yaw = s.bodyRot * Mth.DEG_TO_RAD;
		Vec3 f = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw)), u = new Vec3(0.0, 1.0, 0.0), r = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw));
		Vec3 c = new Vec3(0.0, COC_UP, 0.0);
		float g = s.cocoon, sh = s.shatter, t = s.winterT;
		float glow = heartGlow(t);
		if (sh < 0.0F && g > 0.02F) {
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(crystal), (p, vc) -> shell(vc, p, c, f, u, r, g, glow));
			org.joml.Vector3f cr = camera.orientation.transform(new org.joml.Vector3f(1.0F, 0.0F, 0.0F));
			org.joml.Vector3f cu = camera.orientation.transform(new org.joml.Vector3f(0.0F, 1.0F, 0.0F));
			Vec3 right = new Vec3(cr.x(), cr.y(), cr.z()), up = new Vec3(cu.x(), cu.y(), cu.z());
			float size = (1.5F + 3.0F * g) * (0.85F + 0.25F * glow);
			int a = (int) (Mth.clamp(0.25F + 0.6F * glow * g, 0.0F, 1.0F) * 255);
			float age = s.ageInTicks;
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(frostCore), (p, vc) -> {
				billboard(vc, p, c, right, up, size * 1.8F, age * 0.01F, (a / 2) << 24 | 0x9AD8FF);
				billboard(vc, p, c, right, up, size, -age * 0.02F, a << 24 | 0xEAF8FF);
			});
		}
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(crystal), (p, vc) -> {
			for (Crystal k : CRYSTALS) crystal(vc, p, k, c, f, u, r, g, sh, glow);
		});
	}

	/** The cold heart: beats slower and slower while she is sealed in, then blazes steady in the stillness. */
	private static float heartGlow(float t) {
		if (t < Glacius.WRAP) return 0.3F;
		if (t >= Glacius.STILL) return Mth.clamp(0.6F + (t - Glacius.STILL) / (Glacius.SHATTER - Glacius.STILL) * 0.8F, 0.0F, 1.4F);
		float k = (t - Glacius.WRAP) / (Glacius.STILL - Glacius.WRAP);
		double beat = t / Mth.lerp(k, 14.0F, 26.0F);
		double pulse = Math.pow(Math.max(0.0, Math.sin(beat * Math.PI * 2.0)), 8.0);
		return (float) (0.35 + 0.65 * pulse);
	}

	/** A point on the cocoon for a unit direction (forward, up, side), scaled. */
	private static Vec3 onShell(Vec3 c, Vec3 f, Vec3 u, Vec3 r, double df, double du, double ds, double scale) {
		return c.add(f.scale(df * COC_F * scale)).add(u.scale(du * COC_U * scale)).add(r.scale(ds * COC_S * scale));
	}

	/** The cocoon's outward normal at a unit direction (forward, up, side). */
	private static Vec3 shellNormal(Vec3 f, Vec3 u, Vec3 r, double df, double du, double ds) {
		return f.scale(df / (COC_F * COC_F)).add(u.scale(du / (COC_U * COC_U))).add(r.scale(ds / (COC_S * COC_S))).normalize();
	}

	/** The ice shell: bands of faceted ice closing over her from the bottom up as the cocoon grows. */
	private static void shell(VertexConsumer vc, PoseStack.Pose p, Vec3 c, Vec3 f, Vec3 u, Vec3 r, float g, float glow) {
		int bands = 14, around = 22;
		float reveal = Mth.clamp((g - 0.04F) / 0.8F, 0.0F, 1.0F) * bands;
		int a = (int) ((0.34F + 0.12F * glow) * 255);
		for (int j = 0; j < bands && j < reveal; j++) {
			double t0 = Math.PI - Math.PI * j / bands, t1 = Math.PI - Math.PI * Math.min(reveal, j + 1) / bands;
			int shade = j % 2 == 0 ? 0xA8DCFF : 0xC4E8FF;
			for (int i = 0; i < around; i++) {
				double a0 = Mth.TWO_PI * i / around, a1 = Mth.TWO_PI * (i + 1) / around;
				Vec3 p00 = shellPoint(c, f, u, r, t0, a0), p01 = shellPoint(c, f, u, r, t0, a1), p11 = shellPoint(c, f, u, r, t1, a1), p10 = shellPoint(c, f, u, r, t1, a0);
				int col = a << 24 | (i % 3 == 0 ? 0xD8F2FF : shade);
				vertex(vc, p, p00, col, 0.0F, 0.0F);
				vertex(vc, p, p01, col, 0.0F, 1.0F);
				vertex(vc, p, p11, col, 1.0F, 1.0F);
				vertex(vc, p, p10, col, 1.0F, 0.0F);
				vertex(vc, p, p10, col, 1.0F, 0.0F);
				vertex(vc, p, p11, col, 1.0F, 1.0F);
				vertex(vc, p, p01, col, 0.0F, 1.0F);
				vertex(vc, p, p00, col, 0.0F, 0.0F);
			}
		}
	}

	private static Vec3 shellPoint(Vec3 c, Vec3 f, Vec3 u, Vec3 r, double theta, double phi) {
		double st = Math.sin(theta);
		return onShell(c, f, u, r, st * Math.cos(phi), Math.cos(theta), st * Math.sin(phi), 1.0);
	}

	/** One crystal: a four-sided spike from the shell outward; once the cocoon shatters it flies off tumbling and fades. */
	private static void crystal(VertexConsumer vc, PoseStack.Pose p, Crystal k, Vec3 c, Vec3 f, Vec3 u, Vec3 r, float g, float sh, float glow) {
		double grow = sh >= 0.0F ? 1.0 : Mth.clamp((g - k.start) / 0.22, 0.0, 1.0);
		if (grow <= 0.0) return;
		Vec3 axis = shellNormal(f, u, r, k.df, k.du, k.ds).add(f.scale(k.tf)).add(u.scale(k.tu)).add(r.scale(k.ts)).normalize();
		Vec3 base = onShell(c, f, u, r, k.df, k.du, k.ds, 0.94);
		double len = k.len * Math.pow(grow, 0.7), rad = k.rad * (0.35 + 0.65 * grow);
		float alpha = 0.9F;
		if (sh >= 0.0F) {
			// flung outward, falling, tumbling
			base = base.add(axis.scale(sh * k.fly)).add(0.0, -sh * sh * 5.0, 0.0);
			axis = rotate(axis, new Vec3(k.sx, k.sy, k.sz), sh * k.spin);
			alpha = (1.0F - sh) * (1.0F - sh);
		}
		Vec3 b1 = axis.cross(new Vec3(0.0, 1.0, 0.0));
		if (b1.lengthSqr() < 1.0E-4) b1 = new Vec3(1.0, 0.0, 0.0);
		b1 = b1.normalize();
		Vec3 b2 = axis.cross(b1).normalize();
		Vec3 root = base.subtract(axis.scale(0.3)), tip = root.add(axis.scale(len));
		Vec3[] ring = { root.add(b1.scale(rad)), root.add(b2.scale(rad)), root.subtract(b1.scale(rad)), root.subtract(b2.scale(rad)) };
		float bright = Mth.clamp(k.shade * (0.85F + 0.2F * glow), 0.0F, 1.0F);
		for (int i = 0; i < 4; i++) {
			float facet = bright * (i % 2 == 0 ? 1.0F : 0.86F);
			int rgb = (int) (210 * facet) << 16 | (int) (238 * facet) << 8 | (int) (255 * Math.min(1.0F, facet + 0.1F));
			int col = (int) (alpha * 255) << 24 | rgb;
			Vec3 a = ring[i], b = ring[(i + 1) % 4];
			vertex(vc, p, a, col, 0.0F, 0.0F);
			vertex(vc, p, b, col, 0.0F, 1.0F);
			vertex(vc, p, tip, col, 1.0F, 0.5F);
			vertex(vc, p, tip, col, 1.0F, 0.5F);
			vertex(vc, p, tip, col, 1.0F, 0.5F);
			vertex(vc, p, tip, col, 1.0F, 0.5F);
			vertex(vc, p, b, col, 0.0F, 1.0F);
			vertex(vc, p, a, col, 0.0F, 0.0F);
		}
	}

	/** v turned by angle (radians) about a unit axis (Rodrigues). */
	private static Vec3 rotate(Vec3 v, Vec3 axis, double angle) {
		double cs = Math.cos(angle), sn = Math.sin(angle);
		return v.scale(cs).add(axis.cross(v).scale(sn)).add(axis.scale(axis.dot(v) * (1.0 - cs)));
	}

	// ---- the aurora ----------------------------------------------------------------------------------------------

	/** Curtains of light hung in the sky over her arena (round the floor's middle), rippling, shimmering. */
	private void submitAurora(DragonRenderState s, PoseStack pose, SubmitNodeCollector collector) {
		Vec3 c = new Vec3(s.skyX, s.skyY, s.skyZ);
		float a = s.aurora, age = s.ageInTicks;
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(auroraTex), (p, vc) -> {
			for (int k = 0; k < 4; k++) curtain(vc, p, c, k, a, age);
		});
	}

	private static void curtain(VertexConsumer vc, PoseStack.Pose p, Vec3 c, int k, float strength, float age) {
		int n = 48;
		double a0 = k * 1.62 + 0.4, span = 2.3 + 0.5 * (k % 2), baseR = 24.0 + k * 6.0, hem = 40.0 + k * 4.0, tall = 18.0 + 5.0 * (k % 3);
		Vec3 prevHem = null, prevTop = null;
		int prevCol = 0;
		for (int j = 0; j <= n; j++) {
			double t = j / (double) n, th = a0 + span * t + 0.05 * Math.sin(age * 0.004 + k);
			double rad = baseR + 6.0 * Math.sin(3.0 * th + age * 0.011 + k) + 2.5 * Math.sin(7.0 * th - age * 0.019);
			double y = hem + 3.0 * Math.sin(2.0 * th + age * 0.015 + k * 2.0);
			Vec3 h = c.add(Math.cos(th) * rad, y, Math.sin(th) * rad);
			Vec3 top = h.add(0.0, tall * (0.85 + 0.2 * Math.sin(5.0 * th + age * 0.02)), 0.0);
			double shimmer = 0.6 + 0.4 * Math.sin(age * 0.06 + j * 0.45 + k * 1.3) * Math.sin(age * 0.023 + j * 0.13);
			double ends = Math.sin(Math.PI * t);
			int col = (int) (Mth.clamp(strength * 1.1 * shimmer * Math.min(1.0, ends * 1.6), 0.0, 1.0) * 255) << 24 | 0xFFFFFF;
			if (prevHem != null) {
				float u0 = ((j - 1) % 8) / 8.0F, u1 = u0 + 0.125F;
				vertex(vc, p, prevHem, prevCol, u0, 1.0F);
				vertex(vc, p, h, col, u1, 1.0F);
				vertex(vc, p, top, col, u1, 0.0F);
				vertex(vc, p, prevTop, prevCol, u0, 0.0F);
				vertex(vc, p, prevTop, prevCol, u0, 0.0F);
				vertex(vc, p, top, col, u1, 0.0F);
				vertex(vc, p, h, col, u1, 1.0F);
				vertex(vc, p, prevHem, prevCol, u0, 1.0F);
			}
			prevHem = h;
			prevTop = top;
			prevCol = col;
		}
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
		float k = voidK ? SCALE * Ender.SIZE * s.voidScale : SCALE;
		pose.scale(k, k, k);
	}

	@Override
	protected AABB getBoundingBoxForCulling(DragonBoss e) {
		// a breathing dragon's jet reaches far beyond its body
		double r = e.breathState().x() > 0.0F ? 32.0 : 10.0;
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
