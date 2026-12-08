package net.season6.hellhound.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.animal.wolf.WolfModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * Full-bright eyes and embers, like a spider's eyes ({@code EyesLayer}), but per texture: each hellhound
 * texture {@code x.png} has a {@code x_glow.png} (black except the glowing pixels; the eyes render type adds it).
 */
public class HellhoundGlowLayer extends RenderLayer<WolfRenderState, WolfModel> {
	private static final Map<Identifier, Identifier> GLOW = new HashMap<>();

	public HellhoundGlowLayer(RenderLayerParent<WolfRenderState, WolfModel> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, WolfRenderState state, float yRot, float xRot) {
		if (state.isInvisible || state.texture == null) return;
		Identifier glow = GLOW.computeIfAbsent(state.texture, t -> t.withPath(p -> p.replace(".png", "_glow.png")));
		collector.order(1).submitModel(getParentModel(), state, pose, RenderTypes.eyes(glow), light, OverlayTexture.NO_OVERLAY, state.outlineColor, null);
	}
}
