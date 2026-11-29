package net.season6;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.season6.ash.VolcanoCloudPayload;
import net.season6.ash.VolcanoClouds;
import net.season6.volcano.VolcanoRegistry;

public class Season6 implements ModInitializer {
	public static final String MOD_ID = "season6";

	/** One puff of a volcanic ash cloud (client: AshPuffParticle, driven by VolcanoCloud). */
	public static SimpleParticleType ASH_PUFF;
	/** One flake of the ash snow under an ash cloud (client: AshFlakeParticle). */
	public static SimpleParticleType ASH_FLAKE;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		VolcanoRegistry.init();

		ASH_PUFF = Registry.register(BuiltInRegistries.PARTICLE_TYPE, id("ash_puff"), FabricParticleTypes.simple(true));
		ASH_FLAKE = Registry.register(BuiltInRegistries.PARTICLE_TYPE, id("ash_flake"), FabricParticleTypes.simple(true));
		PayloadTypeRegistry.clientboundPlay().register(VolcanoCloudPayload.TYPE, VolcanoCloudPayload.CODEC);

		ServerLifecycleEvents.SERVER_STARTED.register(VolcanoClouds::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> VolcanoClouds.clear());
		ServerTickEvents.END_SERVER_TICK.register(VolcanoClouds::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> VolcanoClouds.syncTo(handler.getPlayer()));
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> VolcanoClouds.syncTo(player));
	}
}
