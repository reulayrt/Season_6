package net.season6.railworks.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MinecartRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.season6.railworks.Railworks;

/** Train cars draw as a vanilla minecart with their body model inside (like the furnace minecart). */
public class RailworksClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		cart(Railworks.LOCOMOTIVE);
		cart(Railworks.BOILER_CAR);
		cart(Railworks.TENDER);
		cart(Railworks.CARGO_CAR);
		cart(Railworks.PASSENGER_CAR);
	}

	private static <T extends AbstractMinecart> void cart(EntityType<T> type) {
		EntityRendererProvider<AbstractMinecart> provider = context -> new MinecartRenderer(context, ModelLayers.MINECART);
		EntityRendererRegistry.register(type, provider);
	}
}
