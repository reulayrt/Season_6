package net.season6.backpack.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.season6.backpack.BackpackNetworking;

public class BackpackClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// Backpack panel: only when the server we join has the mod too (it sends a hello during login).
		ClientConfigurationConnectionEvents.INIT.register((handler, client) -> BackpackNetworking.clientEnabled = false);
		ClientConfigurationNetworking.registerGlobalReceiver(BackpackNetworking.Hello.TYPE, (payload, context) -> BackpackNetworking.clientEnabled = true);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BackpackNetworking.clientEnabled = false);
	}
}
