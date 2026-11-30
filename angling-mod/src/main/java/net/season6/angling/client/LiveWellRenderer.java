package net.season6.angling.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.season6.angling.Angling;
import net.season6.angling.well.LiveWellEntity;

/** Draws the Live Well block model, turned with the boat it rides in. */
public class LiveWellRenderer extends EntityRenderer<LiveWellEntity, LiveWellRenderer.State> {
	public static class State extends EntityRenderState {
		public final BlockModelRenderState model = new BlockModelRenderState();
		public float yaw;
	}

	private final BlockModelResolver blocks;

	public LiveWellRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.blocks = context.getBlockModelResolver();
		this.shadowRadius = 0.0F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(LiveWellEntity entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		Entity boat = entity.getVehicle();
		state.yaw = boat != null ? Mth.rotLerp(partialTick, boat.yRotO, boat.getYRot()) : entity.getYRot(partialTick);
		blocks.update(state.model, Angling.LIVE_WELL_BLOCK.defaultBlockState(), BlockDisplayContext.create());
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(state, pose, collector, camera);
		if (state.model.isEmpty()) return;
		pose.pushPose();
		pose.mulPose(Axis.YP.rotationDegrees(180.0F - state.yaw));
		pose.scale(0.75F, 0.75F, 0.75F);
		pose.translate(-0.5F, 0.0F, -0.5F);
		state.model.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		pose.popPose();
	}
}
