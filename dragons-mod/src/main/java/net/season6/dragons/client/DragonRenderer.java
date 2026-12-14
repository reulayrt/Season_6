package net.season6.dragons.client;

import java.util.function.IntFunction;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.boss.DragonBoss;

/**
 * Draws a dragon boss: the generated box model at {@link #SCALE}, its glow texture full-bright on top (phase 2 has a
 * brighter one), and no vanilla death roll (the death animation does it).
 */
public class DragonRenderer extends MobRenderer<DragonBoss, DragonRenderState, DragonModel> {
	/** Model units are 1/16 block; the dragons are modelled at half size. */
	public static final float SCALE = 2.0F;

	private final Identifier texture, glow, glow2;
	private final IntFunction<String> actions;

	public DragonRenderer(EntityRendererProvider.Context ctx, DragonKind kind, IntFunction<String> actions) {
		super(ctx, new DragonModel(Geo.model(ctx.getResourceManager(), Dragons.id("geo/" + kind.id + ".json")),
				Geo.animations(ctx.getResourceManager(), Dragons.id("anim/" + kind.id + ".json"))), 3.5F);
		this.actions = actions;
		String base = "textures/entity/" + kind.id + "/" + kind.id;
		texture = Dragons.id(base + ".png");
		glow = Dragons.id(base + "_glow.png");
		glow2 = Dragons.id(base + "_glow2.png");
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
	}

	@Override
	public Identifier getTextureLocation(DragonRenderState s) {
		return texture;
	}

	@Override
	protected void setupRotations(DragonRenderState s, PoseStack pose, float bodyRot, float scale) {
		pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
	}

	@Override
	protected void scale(DragonRenderState s, PoseStack pose) {
		pose.scale(SCALE, SCALE, SCALE);
	}

	@Override
	protected AABB getBoundingBoxForCulling(DragonBoss e) {
		return e.getBoundingBox().inflate(10.0, 6.0, 10.0);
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
