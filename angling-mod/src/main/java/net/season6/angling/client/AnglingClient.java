package net.season6.angling.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.season6.angling.Angling;
import net.season6.angling.AnglingRodItem;
import net.season6.angling.FightClientFlag;
import net.season6.angling.net.FightPayload;
import net.season6.angling.net.ReelClickPayload;

/**
 * Client side of reel fights: the HUD bar (FightHud) and the clicks. A click is a fresh press of the
 * use key (down this tick, up last tick) while holding a special rod, so holding the button does
 * nothing; the server counts at most one per tick.
 */
public class AnglingClient implements ClientModInitializer {
	private static boolean wasDown;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(FightPayload.TYPE, (payload, context) -> {
			FightHud.update(payload);
			FightClientFlag.active = payload.state() == FightPayload.FIGHTING;
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Angling.id("reel_fight"), FightHud::render);
		EntityRendererRegistry.register(Angling.LIVE_WELL_ENTITY, LiveWellRenderer::new);
		ClientTickEvents.END_CLIENT_TICK.register(AnglingClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			FightHud.clear();
			FightClientFlag.active = false;
		});
	}

	private static void tick(Minecraft minecraft) {
		FightHud.tick();
		boolean down = minecraft.options.keyUse.isDown();
		boolean fresh = down && !wasDown;
		wasDown = down;
		if (!fresh || !FightClientFlag.active || minecraft.player == null || minecraft.gui.screen() != null) return;
		if (!(minecraft.player.getMainHandItem().getItem() instanceof AnglingRodItem)
				&& !(minecraft.player.getOffhandItem().getItem() instanceof AnglingRodItem)) return;
		ClientPlayNetworking.send(ReelClickPayload.INSTANCE);
		FightHud.clicked();
	}
}
