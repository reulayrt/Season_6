package net.season6.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.season6.Season6;
import net.season6.ash.VolcanoCloudPayload;
import net.season6.client.ash.AshFlakeParticle;
import net.season6.client.ash.AshLayers;
import net.season6.client.ash.AshPuffParticle;
import net.season6.client.ash.VolcanoCloud;

/** Client side of season6: volcanic ash clouds (puffs, dark sky, ashfall). */
public class Season6Client implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		AshLayers.init();
		ParticleProviderRegistry.getInstance().register(Season6.ASH_PUFF,
				sprites -> (type, level, x, y, z, xd, yd, zd, random) -> new AshPuffParticle(level, x, y, z, sprites));
		ParticleProviderRegistry.getInstance().register(Season6.ASH_FLAKE,
				sprites -> (type, level, x, y, z, xd, yd, zd, random) -> new AshFlakeParticle(level, x, y, z, sprites));
		ClientPlayNetworking.registerGlobalReceiver(VolcanoCloudPayload.TYPE, (payload, context) -> VolcanoCloud.onPayload(payload));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) VolcanoCloud.tickAll(minecraft);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> VolcanoCloud.clear());
	}
}
