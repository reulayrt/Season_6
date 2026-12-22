package net.season6.dragons.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.crystal.EndCrystalModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EndCrystalRenderer;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EndCrystalRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.boss.VoidCrystal;

/**
 * A trial crystal (1.19.0): the vanilla end crystal's model and texture, tinted in its trial's colour and glowing, with
 * the vanilla healing beam to the dragon while it feeds it. Cracked (its trial runs away from the fight) it flickers and
 * feeds nothing; shattering it swells and spins faster and faster until it bursts.
 */
public class VoidCrystalRenderer extends EntityRenderer<VoidCrystal, VoidCrystalRenderer.State> {
	private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/entity/end_crystal/end_crystal.png");
	private static final int FULL_BRIGHT = 0xF000F0;
	private final EndCrystalModel model;

	public static class State extends EndCrystalRenderState {
		public int rgb = 0xFFFFFF;
		public int phase;
		public float phaseAge;
	}

	public VoidCrystalRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		this.shadowRadius = 0.5F;
		this.model = new EndCrystalModel(ctx.bakeLayer(ModelLayers.END_CRYSTAL));
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(VoidCrystal c, State s, float partial) {
		super.extractRenderState(c, s, partial);
		s.rgb = c.trial().rgb;
		s.phase = c.state();
		s.phaseAge = c.time - c.stateAt + partial;
		s.showsBottom = false;
		float age = c.time + partial;
		if (s.phase == VoidCrystal.SHATTERING) age += s.phaseAge * s.phaseAge * 0.35F; // spinning faster and faster
		s.ageInTicks = age;
		s.beamOffset = null;
		if (s.phase == VoidCrystal.HEALS && c.dragonId() >= 0) {
			Entity d = c.level().getEntity(c.dragonId());
			if (d != null && d.isAlive()) {
				Vec3 target = d.getPosition(partial).add(0, 3.4, 0);
				s.beamOffset = target.subtract(c.getPosition(partial));
			}
		}
	}

	@Override
	public boolean shouldRender(VoidCrystal c, Frustum frustum, double x, double y, double z) {
		return c.shouldRender(x, y, z);
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		float glow = 1.0F;
		float scale = 2.0F;
		if (s.phase == VoidCrystal.CRACKED) {
			// flickering, dimmed: it feeds nothing while its trial runs
			glow = 0.35F + 0.35F * Math.abs(Mth.sin(s.ageInTicks * 0.7F)) + (((int) s.ageInTicks * 7919) % 13 == 0 ? 0.3F : 0.0F);
		} else if (s.phase == VoidCrystal.SHATTERING) {
			float k = Mth.clamp(s.phaseAge / VoidCrystal.SHATTER_TICKS, 0.0F, 1.0F);
			scale = 2.0F * (1.0F + 0.6F * k * k);
			glow = 1.0F + k;
		}
		pose.pushPose();
		pose.translate(0.0F, 1.2F, 0.0F);
		pose.scale(scale, scale, scale);
		pose.translate(0.0F, -2.2F / scale, 0.0F); // as vanilla (scale 2, then 1 block down), swelling round its middle
		int body = mix(s.rgb, 0xFFFFFF, 0.45F);
		collector.submitModel(model, s, pose, model.renderType(TEXTURE), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFF000000 | body, null, s.outlineColor, null);
		int g = scaleRgb(s.rgb, Math.min(1.0F, 0.55F * glow));
		collector.submitModel(model, s, pose, RenderTypes.eyes(TEXTURE), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFF000000 | g, null, 0, null);
		pose.popPose();
		if (s.beamOffset != null) {
			float y = EndCrystalRenderer.getY(s.ageInTicks);
			float bx = (float) s.beamOffset.x, by = (float) s.beamOffset.y, bz = (float) s.beamOffset.z;
			pose.pushPose();
			pose.translate(s.beamOffset);
			EnderDragonRenderer.submitCrystalBeams(-bx, -by + y, -bz, s.ageInTicks, pose, collector, FULL_BRIGHT);
			pose.popPose();
		}
		super.submit(s, pose, collector, camera);
	}

	private static int mix(int a, int b, float t) {
		int r = (int) Mth.lerp(t, a >> 16 & 255, b >> 16 & 255), g = (int) Mth.lerp(t, a >> 8 & 255, b >> 8 & 255), bl = (int) Mth.lerp(t, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	private static int scaleRgb(int c, float k) {
		int r = (int) ((c >> 16 & 255) * k), g = (int) ((c >> 8 & 255) * k), b = (int) ((c & 255) * k);
		return Mth.clamp(r, 0, 255) << 16 | Mth.clamp(g, 0, 255) << 8 | Mth.clamp(b, 0, 255);
	}
}
