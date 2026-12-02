package net.season6.lumen.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.season6.lumen.Lumen;
import net.season6.lumen.block.Facings;
import net.season6.lumen.block.LightBlock;
import net.season6.lumen.block.LightBlockEntity;
import net.season6.lumen.block.LightKind;
import net.season6.lumen.block.StripBlock;
import net.season6.lumen.light.LightSettings;
import net.season6.lumen.light.Motion;
import net.season6.lumen.light.StringSpans;

/**
 * Draws the coloured parts of every light (housings are block models): glowing faces, tiles, bulbs,
 * string-light spans, moving-head beams, laser fans, strobes. Colours come from the light's pattern at
 * the shared game time, so lights stay in sync without any network traffic.
 */
public class LightRenderer implements BlockEntityRenderer<LightBlockEntity, LightRenderer.State> {
	public static final Identifier WHITE = Lumen.id("textures/misc/white.png");
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final float PX = 1f / 16f;
	private static final int FRAME = 0xFF202226;

	public static class State extends BlockEntityRenderState {
		LightKind kind = LightKind.LED_PANEL;
		Direction facing = Direction.UP;
		boolean rotated;
		LightSettings settings = LightSettings.DEFAULT;
		double seconds;
		int parity;
		long seed;
		double offset;
		final List<Vec3[]> spans = new ArrayList<>();
		final BlockModelRenderState yoke = new BlockModelRenderState();
		final BlockModelRenderState head = new BlockModelRenderState();
	}

	private final BlockModelResolver blocks;

	public LightRenderer(BlockEntityRendererProvider.Context context) {
		this.blocks = context.blockModelResolver();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(LightBlockEntity light, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay crumbling) {
		BlockEntityRenderState.extractBase(light, state, crumbling);
		BlockState block = light.getBlockState();
		Level level = light.getLevel();
		BlockPos pos = light.getBlockPos();
		state.kind = light.kind();
		state.facing = block.hasProperty(LightBlock.FACING) ? block.getValue(LightBlock.FACING) : Direction.UP;
		state.rotated = block.hasProperty(StripBlock.ROTATED) && block.getValue(StripBlock.ROTATED);
		state.settings = light.settings();
		// counted from the settings' epoch (a console show's start), so synced patterns run on its beat
		state.seconds = level == null ? 0 : (Math.floorMod(level.getGameTime() - state.settings.epoch(), 1_728_000L) + partialTick) / 20.0;
		state.parity = (pos.getX() + pos.getY() + pos.getZ()) & 1;
		state.seed = pos.asLong();
		state.offset = pos.getX() + pos.getY() + pos.getZ();
		state.spans.clear();
		if (state.kind == LightKind.HOOK && level != null) {
			Vec3 from = StringSpans.anchor(state.facing);
			for (BlockPos to : light.spans()) {
				BlockState other = level.getBlockState(to);
				if (!(other.getBlock() instanceof LightBlock hook) || hook.kind != LightKind.HOOK) continue;
				Vec3 end = Vec3.atLowerCornerOf(to.subtract(pos)).add(StringSpans.anchor(other.getValue(LightBlock.FACING)));
				state.spans.add(new Vec3[] { from, end });
			}
		}
		if (state.kind == LightKind.MOVING_HEAD) {
			blocks.update(state.yoke, Lumen.MOVING_HEAD_YOKE.defaultBlockState(), BlockDisplayContext.create());
			blocks.update(state.head, Lumen.MOVING_HEAD_HEAD.defaultBlockState(), BlockDisplayContext.create());
		}
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.kind == LightKind.FOG_MACHINE) return;
		if (state.kind == LightKind.HOOK) {
			submitSpans(state, pose, collector);
			return;
		}
		int color = state.settings.pattern().color(state.settings, state.seconds, state.offset, state.seed);
		pose.pushPose();
		face(pose, state.facing);
		switch (state.kind) {
			case LED_PANEL -> glow(pose, collector, color, 0.5f, 1.02f, 0.5f, 15.5f, 1.02f, 15.5f);
			case LED_STRIP -> {
				if (state.rotated) glow(pose, collector, color, 0, 1.02f, 7f, 16, 1.02f, 9f);
				else glow(pose, collector, color, 7f, 1.02f, 0, 9f, 1.02f, 16);
			}
			case SQUARE_TILE -> tile(pose, collector, color, square(7f), square(6.2f));
			case HEX_TILE -> tile(pose, collector, color, polygon(6, 7.2f, 0), polygon(6, 6.3f, 0));
			case TRIANGLE_TILE -> {
				float rot = state.parity == 0 ? 0 : 180;
				tile(pose, collector, color, polygon(3, 8.6f, rot), polygon(3, 7.4f, rot));
			}
			case BULB -> bulb(pose, collector, color);
			case STROBE -> glow(pose, collector, color, 2.5f, 3.02f, 2.5f, 13.5f, 3.02f, 13.5f);
			case MOVING_HEAD -> movingHead(state, pose, collector, color);
			case LASER -> laser(state, pose, collector);
			default -> {}
		}
		pose.popPose();
	}

	/** Turn the light's model space (facing UP) to its FACING, like its blockstate model. */
	private static void face(PoseStack pose, Direction facing) {
		int[] r = Facings.xy(facing);
		pose.translate(0.5f, 0.5f, 0.5f);
		pose.mulPose(Axis.YP.rotationDegrees(-r[1]));
		pose.mulPose(Axis.XP.rotationDegrees(-r[0]));
		pose.translate(-0.5f, -0.5f, -0.5f);
	}

	// --- flat lights -------------------------------------------------------------------------

	/** A glowing horizontal rectangle (pixels), facing up. */
	private static void glow(PoseStack pose, SubmitNodeCollector collector, int rgb, float x0, float y, float z0, float x1, float y1, float z1) {
		int argb = 0xFF000000 | rgb;
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE), (p, vc) -> {
			vertex(vc, p, x0 * PX, y * PX, z0 * PX, argb, FULL_BRIGHT, 0, 1, 0);
			vertex(vc, p, x0 * PX, y * PX, z1 * PX, argb, FULL_BRIGHT, 0, 1, 0);
			vertex(vc, p, x1 * PX, y1 * PX, z1 * PX, argb, FULL_BRIGHT, 0, 1, 0);
			vertex(vc, p, x1 * PX, y1 * PX, z0 * PX, argb, FULL_BRIGHT, 0, 1, 0);
		});
	}

	/**
	 * Tile: a dark frame ring (from the frame outline in to the glowing face), its sides and back, drawn
	 * opaque; the glowing face fills the inside. The two never overlap (overlapping translucent faces are
	 * depth-sorted per polygon and the frame would cover half the glow). Outlines have matching vertices.
	 */
	private static void tile(PoseStack pose, SubmitNodeCollector collector, int rgb, float[][] frame, float[][] lit) {
		int argb = 0xFF000000 | rgb;
		collector.submitCustomGeometry(pose, RenderTypes.entitySolid(WHITE), (p, vc) -> {
			for (int i = 0; i < frame.length; i++) {
				int j = (i + 1) % frame.length;
				float[] a = frame[i], b = frame[j], c = lit[j], d = lit[i];
				// ring (top)
				vertex(vc, p, a[0] * PX, 1.5f * PX, a[1] * PX, FRAME, FULL_BRIGHT, 0, 1, 0);
				vertex(vc, p, d[0] * PX, 1.5f * PX, d[1] * PX, FRAME, FULL_BRIGHT, 0, 1, 0);
				vertex(vc, p, c[0] * PX, 1.5f * PX, c[1] * PX, FRAME, FULL_BRIGHT, 0, 1, 0);
				vertex(vc, p, b[0] * PX, 1.5f * PX, b[1] * PX, FRAME, FULL_BRIGHT, 0, 1, 0);
				// side (outward)
				vertex(vc, p, a[0] * PX, 0.5f * PX, a[1] * PX, FRAME, FULL_BRIGHT, 0, 0, 1);
				vertex(vc, p, a[0] * PX, 1.5f * PX, a[1] * PX, FRAME, FULL_BRIGHT, 0, 0, 1);
				vertex(vc, p, b[0] * PX, 1.5f * PX, b[1] * PX, FRAME, FULL_BRIGHT, 0, 0, 1);
				vertex(vc, p, b[0] * PX, 0.5f * PX, b[1] * PX, FRAME, FULL_BRIGHT, 0, 0, 1);
				// back (facing down)
				vertex(vc, p, 8 * PX, 0.5f * PX, 8 * PX, FRAME, FULL_BRIGHT, 0, -1, 0);
				vertex(vc, p, a[0] * PX, 0.5f * PX, a[1] * PX, FRAME, FULL_BRIGHT, 0, -1, 0);
				vertex(vc, p, b[0] * PX, 0.5f * PX, b[1] * PX, FRAME, FULL_BRIGHT, 0, -1, 0);
				vertex(vc, p, b[0] * PX, 0.5f * PX, b[1] * PX, FRAME, FULL_BRIGHT, 0, -1, 0);
			}
		});
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE), (p, vc) -> fan(vc, p, lit, 1.5f, argb, FULL_BRIGHT));
	}

	/** Convex polygon as a fan of quads (each triangle sent as a quad with a doubled vertex), facing up. */
	private static void fan(VertexConsumer vc, PoseStack.Pose p, float[][] poly, float y, int argb, int light) {
		for (int i = 0; i < poly.length; i++) {
			float[] a = poly[i], b = poly[(i + 1) % poly.length];
			vertex(vc, p, 8 * PX, y * PX, 8 * PX, argb, light, 0, 1, 0);
			vertex(vc, p, b[0] * PX, y * PX, b[1] * PX, argb, light, 0, 1, 0);
			vertex(vc, p, a[0] * PX, y * PX, a[1] * PX, argb, light, 0, 1, 0);
			vertex(vc, p, a[0] * PX, y * PX, a[1] * PX, argb, light, 0, 1, 0);
		}
	}

	private static float[][] polygon(int sides, float radius, float rotDeg) {
		float[][] pts = new float[sides][];
		for (int i = 0; i < sides; i++) {
			double a = Math.toRadians(rotDeg + 90 + i * 360.0 / sides);
			pts[i] = new float[] { 8 + (float) (radius * Math.cos(a)), 8 + (float) (radius * Math.sin(a)) };
		}
		return pts;
	}

	private static float[][] square(float half) {
		return new float[][] { { 8 - half, 8 - half }, { 8 + half, 8 - half }, { 8 + half, 8 + half }, { 8 - half, 8 + half } };
	}

	private static void bulb(PoseStack pose, SubmitNodeCollector collector, int rgb) {
		int argb = 0xFF000000 | rgb;
		collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE), (p, vc) -> box(vc, p, 5.5f, 3f, 5.5f, 10.5f, 9f, 10.5f, argb, FULL_BRIGHT));
		int halo = (ShaderPacks.active() ? 0x22000000 : 0x30000000) | rgb;
		collector.submitCustomGeometry(pose, glowType(), (p, vc) -> haloBox(vc, p, 4.5f, 2f, 4.5f, 11.5f, 10f, 11.5f, halo));
	}

	// --- string lights -----------------------------------------------------------------------

	private static void submitSpans(State state, PoseStack pose, SubmitNodeCollector collector) {
		for (Vec3[] span : state.spans) {
			Vec3 a = span[0], b = span[1];
			double length = a.distanceTo(b);
			double sag = StringSpans.sag(length);
			int segments = Math.max(4, (int) Math.ceil(length * 3));
			// wire
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE), (p, vc) -> {
				Vec3 prev = catenary(a, b, 0, sag);
				for (int i = 1; i <= segments; i++) {
					Vec3 next = catenary(a, b, (double) i / segments, sag);
					wire(vc, p, prev, next, 0.012f, 0xFF15161A, state.lightCoords);
					prev = next;
				}
			});
			// bulbs every ~0.6 blocks
			int bulbs = Math.max(2, (int) Math.round(length / 0.6));
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(WHITE), (p, vc) -> {
				for (int i = 0; i < bulbs; i++) {
					Vec3 c = catenary(a, b, (i + 0.5) / bulbs, sag).add(0, -0.06, 0);
					int argb = 0xFF000000 | state.settings.pattern().color(state.settings, state.seconds, i, state.seed + i);
					float s = 0.045f;
					box(vc, p, (float) (c.x - s) * 16, (float) (c.y - s * 1.4) * 16, (float) (c.z - s) * 16,
							(float) (c.x + s) * 16, (float) (c.y + s * 1.4) * 16, (float) (c.z + s) * 16, argb, FULL_BRIGHT);
				}
			});
		}
	}

	private static Vec3 catenary(Vec3 a, Vec3 b, double t, double sag) {
		return StringSpans.point(a, b, t, sag);
	}

	/** A thin wire segment: two crossed strips. */
	private static void wire(VertexConsumer vc, PoseStack.Pose p, Vec3 a, Vec3 b, float w, int argb, int light) {
		float ax = (float) a.x, ay = (float) a.y, az = (float) a.z, bx = (float) b.x, by = (float) b.y, bz = (float) b.z;
		vertex(vc, p, ax, ay - w, az, argb, light, 0, 1, 0);
		vertex(vc, p, bx, by - w, bz, argb, light, 0, 1, 0);
		vertex(vc, p, bx, by + w, bz, argb, light, 0, 1, 0);
		vertex(vc, p, ax, ay + w, az, argb, light, 0, 1, 0);
		vertex(vc, p, ax - w, ay, az - w, argb, light, 0, 1, 0);
		vertex(vc, p, bx - w, by, bz - w, argb, light, 0, 1, 0);
		vertex(vc, p, bx + w, by, bz + w, argb, light, 0, 1, 0);
		vertex(vc, p, ax + w, ay, az + w, argb, light, 0, 1, 0);
	}

	// --- stage ---------------------------------------------------------------------------------

	private static void movingHead(State state, PoseStack pose, SubmitNodeCollector collector, int rgb) {
		float[] aim = state.settings.motion().aim(state.settings, state.seconds, state.parity, state.seed);
		pose.translate(0.5f, 5 * PX, 0.5f);
		pose.mulPose(Axis.YP.rotationDegrees(aim[0]));
		pose.pushPose();
		pose.translate(-0.5f, 0, -0.5f);
		state.yoke.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
		pose.popPose();
		pose.translate(0, 6 * PX, 0); // tilt axis between the yoke arms
		pose.mulPose(Axis.XP.rotationDegrees(aim[1]));
		pose.pushPose();
		pose.translate(-0.5f, -6 * PX, -0.5f);
		state.head.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
		glow(pose, collector, rgb, 5.5f, 11.05f, 6f, 10.5f, 11.05f, 10f);
		pose.popPose();
		if ((rgb & 0xFFFFFF) == 0) return;
		pose.translate(0, 5 * PX, 0); // lens
		pose.translate(-0.5f, 0, -0.5f);
		BeaconRenderer.submitBeaconBeam(pose, collector, BeaconRenderer.BEAM_LOCATION, 1.0f, (float) (state.seconds * 20.0), 0, 32,
				0xFF000000 | rgb, 0.09f, 0.18f);
	}

	private static void laser(State state, PoseStack pose, SubmitNodeCollector collector) {
		LightSettings s = state.settings;
		float[] aim = s.motion().aim(s, state.seconds, state.parity, state.seed);
		float pan = aim[0], tilt = s.motion() == Motion.STILL ? 0 : aim[1] * 0.6f;
		glow(pose, collector, s.pattern().color(s, state.seconds, 0, state.seed), 6.5f, 6.05f, 6.5f, 9.5f, 6.05f, 9.5f);
		pose.translate(0.5f, 6 * PX, 0.5f);
		pose.mulPose(Axis.YP.rotationDegrees(pan));
		pose.mulPose(Axis.XP.rotationDegrees(tilt));
		int beams = 7;
		for (int i = 0; i < beams; i++) {
			int rgb = s.pattern().color(s, state.seconds, i, state.seed + i);
			if ((rgb & 0xFFFFFF) == 0) continue;
			float angle = -s.spread() + 2 * s.spread() * i / (beams - 1);
			pose.pushPose();
			pose.mulPose(Axis.ZP.rotationDegrees(angle));
			int core = 0xE0000000 | rgb, glow = (ShaderPacks.active() ? 0x40000000 : 0x28000000) | rgb;
			collector.submitCustomGeometry(pose, glowType(), (p, vc) -> {
				beam(vc, p, 48f, 0.018f, core);
				beam(vc, p, 48f, 0.07f, glow);
			});
			pose.popPose();
		}
	}

	/** Beam along +Y from the origin: two crossed double-sided strips. */
	private static void beam(VertexConsumer vc, PoseStack.Pose p, float len, float w, int argb) {
		float[][] q = { { -w, 0, 0 }, { w, 0, 0 }, { w, len, 0 }, { -w, len, 0 }, { 0, 0, -w }, { 0, 0, w }, { 0, len, w }, { 0, len, -w } };
		for (int s = 0; s < 2; s++) {
			for (int k = 0; k < 4; k++) colorVertex(vc, p, q[s * 4 + k], argb);
			for (int k = 3; k >= 0; k--) colorVertex(vc, p, q[s * 4 + k], argb);
		}
	}

	// --- vertices ----------------------------------------------------------------------------

	private static void vertex(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, int argb, int light, float nx, float ny, float nz) {
		vc.addVertex(p, x, y, z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
	}

	/** Glow vertex: full entity attributes, so it fits both {@link #glowType} formats (a format skips what it lacks). */
	private static void colorVertex(VertexConsumer vc, PoseStack.Pose p, float[] v, int argb) {
		vc.addVertex(p, v[0], v[1], v[2]).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(p, 0, 1, 0);
	}

	/**
	 * Additive glows (bulb halos, laser beams): {@code lightning} without shaders; with an Iris shader pack,
	 * which draws that type in its own fixed colour, emissive translucent (coloured by our vertices).
	 */
	private static RenderType glowType() {
		return ShaderPacks.active() ? RenderTypes.entityTranslucentEmissive(WHITE) : RenderTypes.lightning();
	}

	/** Axis-aligned box in pixels (6 faces). */
	private static void box(VertexConsumer vc, PoseStack.Pose p, float x0, float y0, float z0, float x1, float y1, float z1, int argb, int light) {
		x0 *= PX; y0 *= PX; z0 *= PX; x1 *= PX; y1 *= PX; z1 *= PX;
		// up, down, north, south, west, east
		vertex(vc, p, x0, y1, z0, argb, light, 0, 1, 0); vertex(vc, p, x0, y1, z1, argb, light, 0, 1, 0); vertex(vc, p, x1, y1, z1, argb, light, 0, 1, 0); vertex(vc, p, x1, y1, z0, argb, light, 0, 1, 0);
		vertex(vc, p, x0, y0, z0, argb, light, 0, -1, 0); vertex(vc, p, x1, y0, z0, argb, light, 0, -1, 0); vertex(vc, p, x1, y0, z1, argb, light, 0, -1, 0); vertex(vc, p, x0, y0, z1, argb, light, 0, -1, 0);
		vertex(vc, p, x0, y0, z0, argb, light, 0, 0, -1); vertex(vc, p, x0, y1, z0, argb, light, 0, 0, -1); vertex(vc, p, x1, y1, z0, argb, light, 0, 0, -1); vertex(vc, p, x1, y0, z0, argb, light, 0, 0, -1);
		vertex(vc, p, x0, y0, z1, argb, light, 0, 0, 1); vertex(vc, p, x1, y0, z1, argb, light, 0, 0, 1); vertex(vc, p, x1, y1, z1, argb, light, 0, 0, 1); vertex(vc, p, x0, y1, z1, argb, light, 0, 0, 1);
		vertex(vc, p, x0, y0, z0, argb, light, -1, 0, 0); vertex(vc, p, x0, y0, z1, argb, light, -1, 0, 0); vertex(vc, p, x0, y1, z1, argb, light, -1, 0, 0); vertex(vc, p, x0, y1, z0, argb, light, -1, 0, 0);
		vertex(vc, p, x1, y0, z0, argb, light, 1, 0, 0); vertex(vc, p, x1, y1, z0, argb, light, 1, 0, 0); vertex(vc, p, x1, y1, z1, argb, light, 1, 0, 0); vertex(vc, p, x1, y0, z1, argb, light, 1, 0, 0);
	}

	/** Glow box, both windings so it shows from inside too. */
	private static void haloBox(VertexConsumer vc, PoseStack.Pose p, float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
		float[][] c = new float[8][];
		for (int i = 0; i < 8; i++) c[i] = new float[] { ((i & 1) == 0 ? x0 : x1) * PX, ((i & 2) == 0 ? y0 : y1) * PX, ((i & 4) == 0 ? z0 : z1) * PX };
		int[][] faces = { { 2, 3, 7, 6 }, { 0, 4, 5, 1 }, { 0, 1, 3, 2 }, { 4, 6, 7, 5 }, { 0, 2, 6, 4 }, { 1, 5, 7, 3 } };
		for (int[] f : faces) {
			for (int k = 0; k < 4; k++) colorVertex(vc, p, c[f[k]], argb);
			for (int k = 3; k >= 0; k--) colorVertex(vc, p, c[f[k]], argb);
		}
	}

	@Override
	public boolean shouldRenderOffScreen() {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 128;
	}
}
