package net.season6.hellhound.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.season6.hellhound.Hellhounds;

public class HellhoundClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(Hellhounds.HELLHOUND, HellhoundRenderer::new);
	}
}
