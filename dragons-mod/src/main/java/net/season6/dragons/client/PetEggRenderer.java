package net.season6.dragons.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;
import net.season6.dragons.pet.EggData;
import net.season6.dragons.pet.PetEggBlockEntity;
import net.season6.dragons.pet.PetKind;

/**
 * A placed dragon egg: the egg model ({@code geo/pet_egg.json}), a drake egg's shell in its body colour with blotches
 * in its marking colour, or a legendary's own shell with a glow; cracks spreading over it as it warms toward
 * hatching, and a wobble in the last stretch while it's kept warm.
 */
public class PetEggRenderer implements BlockEntityRenderer<PetEggBlockEntity, PetEggRenderer.State> {
	private static final Identifier SHELL = Dragons.id("textures/entity/egg/drake_shell.png"), SPOTS = Dragons.id("textures/entity/egg/drake_spots.png");
	private static final Identifier[] CRACKS = { Dragons.id("textures/entity/egg/cracks_1.png"), Dragons.id("textures/entity/egg/cracks_2.png"),
			Dragons.id("textures/entity/egg/cracks_3.png") };

	public static class State extends BlockEntityRenderState {
		PetKind kind = PetKind.DRAKE;
		int primary, secondary;
		float progress, time;
		boolean warm;
	}

	private final ModelPart model;

	public PetEggRenderer(BlockEntityRendererProvider.Context ctx) {
		this.model = Geo.model(Minecraft.getInstance().getResourceManager(), Dragons.id("geo/pet_egg.json"));
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(PetEggBlockEntity egg, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay crumbling) {
		BlockEntityRenderState.extractBase(egg, s, crumbling);
		EggData d = egg.data();
		s.kind = egg.kind();
		s.primary = d.genes().primary();
		s.secondary = d.genes().secondary();
		s.progress = egg.progress();
		s.warm = egg.isWarm();
		s.time = egg.getLevel() == null ? 0.0F : (egg.getLevel().getGameTime() % 24000L) + partial;
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		pose.pushPose();
		pose.translate(0.5, 0.0, 0.5);
		if (s.warm && s.progress > 0.5F) {
			// a wobble now and then, more often and harder as it gets close
			float k = (s.progress - 0.5F) * 2.0F;
			float cycle = 100.0F - 70.0F * k, t = (s.time + s.blockPos.hashCode() % 97) % cycle;
			if (t < 12.0F) {
				float a = Mth.sin(t / 12.0F * Mth.PI * 3.0F) * (1.0F - t / 12.0F) * (4.0F + 6.0F * k);
				pose.mulPose(Axis.ZP.rotationDegrees(a));
				pose.mulPose(Axis.XP.rotationDegrees(a * 0.4F));
			}
		}
		pose.translate(0.0, 1.5, 0.0);
		pose.scale(-1.0F, -1.0F, 1.0F);
		int light = s.lightCoords, overlay = OverlayTexture.NO_OVERLAY;
		if (s.kind.legendary()) {
			String base = "textures/entity/egg/" + s.kind.boss.id;
			collector.submitModelPart(model, pose, RenderTypes.entityCutout(Dragons.id(base + ".png")), light, overlay, null, -1, s.breakProgress, 0);
			float pulse = 0.7F + 0.3F * Mth.sin(s.time * 0.08F);
			int v = (int) (pulse * 255);
			collector.order(1).submitModelPart(model, pose, RenderTypes.eyes(Dragons.id(base + "_glow.png")), light, overlay, null,
					0xFF000000 | v << 16 | v << 8 | v, null, 0);
		} else {
			collector.submitModelPart(model, pose, RenderTypes.entityCutout(SHELL), light, overlay, null, 0xFF000000 | s.primary, s.breakProgress, 0);
			collector.order(1).submitModelPart(model, pose, RenderTypes.entityCutout(SPOTS), light, overlay, null, 0xFF000000 | s.secondary, null, 0);
		}
		int stage = s.progress >= 0.85F ? 3 : s.progress >= 0.65F ? 2 : s.progress >= 0.4F ? 1 : 0;
		if (stage > 0) collector.order(2).submitModelPart(model, pose, RenderTypes.entityCutout(CRACKS[stage - 1]), light, overlay, null, -1, null, 0);
		pose.popPose();
	}
}
