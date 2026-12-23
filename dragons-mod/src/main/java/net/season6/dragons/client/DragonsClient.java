package net.season6.dragons.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.boss.Ender;
import net.season6.dragons.boss.Glacius;
import net.season6.dragons.boss.Mythrax;
import net.season6.dragons.boss.Vorgrath;
import net.season6.dragons.net.BoltPayload;
import net.season6.dragons.net.ChannelPayload;
import net.season6.dragons.net.FireRingPayload;
import net.season6.dragons.net.MusicPayload;
import net.season6.dragons.net.OrbPayload;
import net.season6.dragons.net.PetScreenPayload;
import net.season6.dragons.net.ShotPayload;
import net.season6.dragons.net.VoidPayload;
import net.season6.dragons.pet.PetKind;
import net.season6.dragons.pet.Pets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

public final class DragonsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(Dragons.GLACIUS, ctx -> new DragonRenderer(ctx, DragonKind.GLACIUS, Glacius::animation));
		EntityRendererRegistry.register(Dragons.VORGRATH, ctx -> new DragonRenderer(ctx, DragonKind.VORGRATH, Vorgrath::animation));
		EntityRendererRegistry.register(Dragons.MYTHRAX, ctx -> new DragonRenderer(ctx, DragonKind.MYTHRAX, Mythrax::animation));
		EntityRendererRegistry.register(Dragons.ENDER, ctx -> new DragonRenderer(ctx, DragonKind.ENDER, Ender::animation));
		EntityRendererRegistry.register(Dragons.VOID_CRYSTAL, VoidCrystalRenderer::new);
		for (PetKind k : PetKind.values()) EntityRendererRegistry.register(k.type(), ctx -> new PetRenderer(ctx, k));
		BlockEntityRenderers.register(Pets.EGG_BE, PetEggRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(PetScreenPayload.TYPE, (payload, context) -> PetScreen.receive(payload));
		FrostParticles.register();
		StormParticles.register();
		VoidParticles.register();
		FireParticles.register();
		SoftLayer.init();
		ClientPlayNetworking.registerGlobalReceiver(FireRingPayload.TYPE, (payload, context) -> FireRings.add(payload));
		ClientTickEvents.END_CLIENT_TICK.register(FireRings::tick);
		ClientPlayNetworking.registerGlobalReceiver(ShotPayload.TYPE, (payload, context) -> Shots.add(payload));
		ClientTickEvents.END_CLIENT_TICK.register(Shots::tick);
		ClientPlayNetworking.registerGlobalReceiver(MusicPayload.TYPE, (payload, context) -> BossMusic.set(payload.kind(), payload.phase()));
		ClientTickEvents.END_CLIENT_TICK.register(BossMusic::tick);
		ClientPlayNetworking.registerGlobalReceiver(ChannelPayload.TYPE, (payload, context) -> PhaseFx.receive(payload));
		Vorgrath.phaseFx = PhaseFx::tick;
		Glacius.clientFx = WinterFx::tick;
		ClientPlayNetworking.registerGlobalReceiver(BoltPayload.TYPE, (payload, context) -> Bolts.add(payload));
		ClientPlayNetworking.registerGlobalReceiver(OrbPayload.TYPE, (payload, context) -> Orbs.add(payload));
		ClientTickEvents.END_CLIENT_TICK.register(Bolts::tick);
		ClientTickEvents.END_CLIENT_TICK.register(Orbs::tick);
		ClientTickEvents.END_CLIENT_TICK.register(StormFx::tick);
		Mythrax.clientFx = StormFx::boss;
		ClientPlayNetworking.registerGlobalReceiver(VoidPayload.TYPE, (payload, context) -> VoidFx.add(payload));
		ClientTickEvents.END_CLIENT_TICK.register(VoidFx::tick);
		Ender.clientFx = VoidFx::boss;
		ClientTickEvents.END_CLIENT_TICK.register(CameraShake::tick);
		HudElementRegistry.addLast(Dragons.id("burst_flash"), CameraShake::renderFlash);
	}
}
