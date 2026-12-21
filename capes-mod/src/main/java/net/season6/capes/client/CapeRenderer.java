package net.season6.capes.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.season6.capes.CapeSlot;
import net.season6.capes.CapeType;
import net.season6.capes.Capes;

/**
 * Draws a worn cape in place of vanilla's cape layer ({@code mixin.client.CapeLayerMixin}): vanilla's cape model and
 * swing with our texture, and for the dragon capes animated layers on the outer face: glowing patterns that pulse or
 * flicker, and textures that scroll (mist rising off the ice cape, flames climbing the fire cape, static on the storm
 * cape, a drifting nebula and stars on the dark matter cape, which also shows the End's starfield through it). All of a
 * theme's layers come from one texture ({@code textures/entity/cape/<theme>_fx.png}), so they are one render type and
 * the per-polygon sort orders them by their small offsets from the cloth instead of at random.
 */
public final class CapeRenderer {
	private static final int FULL_BRIGHT = 0xF000F0;
	/** The outer face of vanilla's cape box (x -5..5, y 0..16, z -1..0 in pixels): z = -1 faces away from the back. */
	private static final float FACE_Z = -1.0F / 16.0F;
	private static final float LAYER_GAP = 0.0012F;
	/** Whether the dark matter cape shows the End portal's starfield under its nebula. */
	private static final boolean VOID_PORTAL = true;

	/** A rectangle of a texture (pixels). */
	private record Region(int x, int y, int w, int h, int texW, int texH) {
		float u(float f) {
			return (x + f * w) / texW;
		}

		float v(float f) {
			return (y + f * h) / texH;
		}
	}

	private static final Identifier FROST = fx("frost"), FIRE = fx("fire"), STORM = fx("storm"), VOID = fx("void");
	// frost_fx 256²: glow lines (face), mist (tile), frost sparkle (tile)
	private static final Region FROST_GLOW = new Region(0, 0, 80, 128, 256, 256), FROST_MIST = new Region(128, 0, 128, 128, 256, 256),
			FROST_SPARKLE = new Region(128, 128, 128, 128, 256, 256);
	// fire_fx 256²: ember cracks (face), rising flames (tile), heat shimmer of sparks (tile)
	private static final Region FIRE_GLOW = new Region(0, 0, 80, 128, 256, 256), FIRE_RISE = new Region(128, 0, 128, 128, 256, 256),
			FIRE_SPARKS = new Region(128, 128, 128, 128, 256, 256);
	// storm_fx 512×256: six lightning vein frames (face), static (tile)
	private static final Region[] STORM_VEINS = new Region[6];
	private static final Region STORM_STATIC = new Region(0, 128, 128, 128, 512, 256);
	// void_fx 256²: glowing rim (face), nebula (tile), stars (tile)
	private static final Region VOID_RIM = new Region(0, 0, 80, 128, 256, 256), VOID_NEBULA = new Region(128, 0, 128, 128, 256, 256),
			VOID_STARS = new Region(128, 128, 128, 128, 256, 256);

	static {
		for (int i = 0; i < STORM_VEINS.length; i++) STORM_VEINS[i] = new Region(i * 80, 0, 80, 128, 512, 256);
	}

	private CapeRenderer() {
	}

	private static Identifier fx(String theme) {
		return Capes.id("textures/entity/cape/" + theme + "_fx.png");
	}

	/** The cape the player of this render state wears, or null (then vanilla draws its own cape, if any). */
	public static CapeType capeOf(AvatarRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return null;
		Entity e = mc.level.getEntity(state.id);
		return e instanceof Player p ? CapeSlot.type(p) : null;
	}

	public static void submit(HumanoidModel<AvatarRenderState> model, AvatarRenderState state, PoseStack pose, SubmitNodeCollector c, int light, CapeType cape) {
		c.submitModel(model, state, pose, RenderTypes.entityCutout(cape.texture()), light, OverlayTexture.NO_OVERLAY, state.outlineColor, null);
		if (!cape.theme.animated()) return;
		// where the cape is this frame (the model is posed again when it draws, from the same state)
		model.setupAnim(state);
		pose.pushPose();
		model.root().translateAndRotate(pose);
		model.body.translateAndRotate(pose);
		model.body.getChild("cape").translateAndRotate(pose);
		float t = state.ageInTicks;
		switch (cape.theme) {
			case FROST -> frost(c, pose, t);
			case FIRE -> fire(c, pose, t);
			case STORM -> storm(c, pose, t);
			case VOID -> darkMatter(c, pose, t);
			default -> {
			}
		}
		pose.popPose();
	}

	private static void frost(SubmitNodeCollector c, PoseStack pose, float t) {
		float pulse = 0.6F + 0.25F * Mth.sin(t * 0.07F);
		c.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(FROST), (p, vc) -> {
			face(vc, p, 1, FROST_GLOW, y -> pulse);
			// mist rising off the cloth: two layers, different scales and speeds
			tiled(vc, p, 2, FROST_MIST, 0.0F, t * 0.010F, 1.0F, 1.6F, y -> 0.30F + 0.30F * (1.0F - y));
			tiled(vc, p, 3, FROST_MIST, 0.37F + 0.05F * Mth.sin(t * 0.013F), t * 0.017F + 0.5F, 0.8F, 1.2F, y -> 0.18F + 0.22F * (1.0F - y));
			tiled(vc, p, 4, FROST_SPARKLE, 0.0F, t * 0.004F, 1.0F, 1.6F, y -> 0.55F + 0.45F * Mth.sin(t * 0.11F));
		});
	}

	private static void fire(SubmitNodeCollector c, PoseStack pose, float t) {
		float flicker = 0.62F + 0.38F * noise(t * 0.35F);
		c.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(FIRE), (p, vc) -> {
			face(vc, p, 1, FIRE_GLOW, y -> flicker);
			// flames climbing from the hem, dying out two thirds of the way up
			tiled(vc, p, 2, FIRE_RISE, 0.0F, t * 0.045F, 1.0F, 1.0F, y -> Mth.clamp((y - 0.25F) * 1.6F, 0.0F, 1.0F));
			tiled(vc, p, 3, FIRE_RISE, 0.5F, t * 0.065F + 0.3F, 1.3F, 1.4F, y -> 0.75F * Mth.clamp((y - 0.4F) * 1.9F, 0.0F, 1.0F));
			tiled(vc, p, 4, FIRE_SPARKS, 0.2F, t * 0.03F, 1.0F, 1.6F, y -> 0.7F * Mth.clamp(y * 1.2F, 0.0F, 1.0F));
		});
	}

	private static void storm(SubmitNodeCollector c, PoseStack pose, float t) {
		// the veins crawl (a new frame every ~2.5 ticks) and every second or two a strike lights them up
		int step = (int) (t / 2.5F);
		Region veins = STORM_VEINS[Math.floorMod(hash(step), STORM_VEINS.length)];
		Region under = STORM_VEINS[Math.floorMod(hash(step + 7919), STORM_VEINS.length)];
		int window = (int) (t / 30.0F);
		float since = t - window * 30.0F - Math.floorMod(hash(window), 22);
		float strike = since >= 0.0F && since < 5.0F ? 1.0F - since / 5.0F : 0.0F;
		float a = Math.min(1.0F, 0.42F + 0.15F * noise(t * 0.8F) + strike);
		c.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(STORM), (p, vc) -> {
			face(vc, p, 1, under, y -> 0.25F + 0.5F * strike);
			face(vc, p, 2, veins, y -> a);
			tiled(vc, p, 3, STORM_STATIC, t * 0.02F, t * 0.033F, 1.0F, 1.6F, y -> 0.22F + 0.3F * strike);
		});
	}

	private static void darkMatter(SubmitNodeCollector c, PoseStack pose, float t) {
		if (VOID_PORTAL && !SoftLayer.shaderPack()) {
			// the End's starfield (screen-space, so the cape looks like a window into space)
			c.submitCustomGeometry(pose, RenderTypes.endPortal(), (p, vc) -> {
				float z = FACE_Z - LAYER_GAP * 0.5F;
				// end_portal culls back faces: vanilla's north-face winding
				vc.addVertex(p, -5.0F / 16, 0.0F, z);
				vc.addVertex(p, -5.0F / 16, 1.0F, z);
				vc.addVertex(p, 5.0F / 16, 1.0F, z);
				vc.addVertex(p, 5.0F / 16, 0.0F, z);
			});
		}
		float nebula = VOID_PORTAL ? 0.62F : 0.9F;
		float twinkle = 0.55F + 0.45F * Mth.sin(t * 0.13F), twinkle2 = 0.55F + 0.45F * Mth.sin(t * 0.13F + 2.1F);
		float rim = 0.7F + 0.3F * Mth.sin(t * 0.05F);
		c.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(VOID), (p, vc) -> {
			tiled(vc, p, 1, VOID_NEBULA, t * 0.0025F, -t * 0.004F, 1.0F, 1.6F, y -> nebula);
			tiled(vc, p, 2, VOID_NEBULA, 0.3F - t * 0.0035F, t * 0.0025F + 0.2F, 0.6F, 1.0F, y -> nebula * 0.55F);
			tiled(vc, p, 3, VOID_STARS, t * 0.001F, -t * 0.0015F, 1.0F, 1.6F, y -> twinkle);
			tiled(vc, p, 4, VOID_STARS, 0.5F + t * 0.0018F, 0.25F, 0.7F, 1.1F, y -> twinkle2);
			face(vc, p, 5, VOID_RIM, y -> rim);
		});
	}

	/** Alpha by height on the cape, 0 at the top to 1 at the hem. */
	private interface Fade {
		float at(float y);
	}

	/** A layer mapped once onto the whole outer face. */
	private static void face(VertexConsumer vc, PoseStack.Pose p, int layer, Region r, Fade fade) {
		tiled(vc, p, layer, r, 0.0F, 0.0F, 1.0F, 1.0F, fade);
	}

	/**
	 * A layer tiled over the outer face, uTiles × vTiles copies of the region, shifted by (u0, v0) tiles (growing v0
	 * moves the picture up the cape). Textures clamp, so the face is cut into pieces at tile edges, and into rows so
	 * the fade can bend.
	 */
	private static void tiled(VertexConsumer vc, PoseStack.Pose p, int layer, Region r, float u0, float v0, float uTiles, float vTiles, Fade fade) {
		float z = FACE_Z - LAYER_GAP * layer;
		u0 = u0 - Mth.floor(u0);
		v0 = v0 - Mth.floor(v0);
		float uEnd = u0 + uTiles, vEnd = v0 + vTiles;
		float rowStep = vTiles / 4.0F;
		for (float va = v0; va < vEnd - 1.0E-4F;) {
			float vb = Math.min(Math.min(vEnd, Mth.floor(va) + 1.0F), va + rowStep);
			for (float ua = u0; ua < uEnd - 1.0E-4F;) {
				float ub = Math.min(uEnd, Mth.floor(ua) + 1.0F);
				float tu = Mth.floor(ua), tv = Mth.floor(va);
				// face position (0..1 across, 0..1 down) of this piece
				float x0 = (ua - u0) / uTiles, x1 = (ub - u0) / uTiles, y0 = (va - v0) / vTiles, y1 = (vb - v0) / vTiles;
				float su0 = r.u(ua - tu), su1 = r.u(ub - tu), sv0 = r.v(va - tv), sv1 = r.v(vb - tv);
				int c0 = alpha(fade.at(y0)), c1 = alpha(fade.at(y1));
				// vanilla's north-face winding (front side away from the wearer)
				vertex(vc, p, x0, y0, z, su0, sv0, c0);
				vertex(vc, p, x0, y1, z, su0, sv1, c1);
				vertex(vc, p, x1, y1, z, su1, sv1, c1);
				vertex(vc, p, x1, y0, z, su1, sv0, c0);
				ua = ub;
			}
			va = vb;
		}
	}

	private static int alpha(float a) {
		return (Mth.clamp((int) (a * 255.0F), 0, 255) << 24) | 0xFFFFFF;
	}

	/**
	 * x across the face 0..1 (texture left to right), y down it 0..1. Vanilla's cube gives the north face's texture
	 * left edge to the box's min x (-5 pixels), so the overlays line up with the cape's own pattern.
	 */
	private static void vertex(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float u, float v, int argb) {
		vc.addVertex(p, (10.0F * x - 5.0F) / 16.0F, y, z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(p, 0.0F, 0.0F, -1.0F);
	}

	private static int hash(int i) {
		int h = i * 0x9E3779B1;
		h ^= h >>> 15;
		h *= 0x85EBCA6B;
		return h ^ (h >>> 13);
	}

	/** Smooth value noise 0..1. */
	private static float noise(float t) {
		int i = Mth.floor(t);
		float f = t - i, s = f * f * (3.0F - 2.0F * f);
		return Mth.lerp(s, (hash(i) & 1023) / 1023.0F, (hash(i + 1) & 1023) / 1023.0F);
	}
}
