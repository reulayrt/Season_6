package net.season6.hellhound.client;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.WolfRenderer;

/**
 * The wolf renderer (model, baby model, collar, body armor) with the hellhound's textures (from
 * {@code HellhoundEntity.getTexture}) and a glowing layer for its eyes and embers.
 */
public class HellhoundRenderer extends WolfRenderer {
	public HellhoundRenderer(EntityRendererProvider.Context context) {
		super(context);
		addLayer(new HellhoundGlowLayer(this));
	}
}
