package net.season6.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.season6.Season6;
import net.season6.explosives.ExplosionFxPayload;
import net.season6.explosives.Explosives;
import net.season6.explosives.MushroomCloudPayload;

/** Client side of the season6 mod: explosion effects, mushroom clouds, grenade rendering. */
public class Season6Client implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		FxLayers.init();

		ParticleProviderRegistry particles = ParticleProviderRegistry.getInstance();
		particles.register(Explosives.FIREBALL, sprites -> (type, level, x, y, z, xd, yd, zd, random) -> new FireballParticle(level, x, y, z, xd, yd, zd, sprites));
		particles.register(Explosives.BILLOW, sprites -> (type, level, x, y, z, xd, yd, zd, random) -> new BillowParticle(level, x, y, z, xd, yd, zd, sprites));
		particles.register(Explosives.SHOCKWAVE, sprites -> (type, level, x, y, z, xd, yd, zd, random) -> new ShockwaveParticle(level, x, y, z, xd, yd, zd, sprites));
		particles.register(Explosives.CLOUD_PUFF, sprites -> (type, level, x, y, z, xd, yd, zd, random) -> new CloudPuffParticle(level, x, y, z, xd, yd, zd, sprites));

		EntityRendererRegistry.register(Explosives.GRENADE_ENTITY, ThrownItemRenderer::new);

		ClientPlayNetworking.registerGlobalReceiver(ExplosionFxPayload.TYPE, (payload, context) -> ExplosionEffects.onPayload(payload));
		ClientPlayNetworking.registerGlobalReceiver(MushroomCloudPayload.TYPE, (payload, context) -> MushroomCloud.onPayload(payload));

		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			ExplosionEffects.tick(minecraft);
			if (!minecraft.isPaused()) MushroomCloud.tickAll(minecraft);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			ExplosionEffects.clear();
			MushroomCloud.clear();
		});
		HudElementRegistry.addLast(Season6.id("explosion_flash"), ExplosionEffects::renderFlash);
	}
}
