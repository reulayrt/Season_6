package net.season6.wide_hotbar.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.WideHotbarNetworking;
import org.lwjgl.glfw.GLFW;

public class WideHotbarClient implements ClientModInitializer {
	/** Keys for hotbar slots 10-15. Defaults continue the number row (0, -, =); 13-15 start unbound. */
	public static final KeyMapping[] EXTRA_KEYS = new KeyMapping[WideHotbar.EXTRA_SIZE];

	private static final int[] DEFAULT_KEYS = {
		GLFW.GLFW_KEY_0, GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_EQUAL,
		InputConstants.UNKNOWN.getValue(), InputConstants.UNKNOWN.getValue(), InputConstants.UNKNOWN.getValue()
	};

	public static boolean enabled() {
		return WideHotbarNetworking.clientEnabled;
	}

	@Override
	public void onInitializeClient() {
		// 15 slots only when the server we join has the mod too (it sends a hello during login).
		ClientConfigurationConnectionEvents.INIT.register((handler, client) -> WideHotbarNetworking.clientEnabled = false);
		ClientConfigurationNetworking.registerGlobalReceiver(WideHotbarNetworking.Hello.TYPE, (payload, context) -> WideHotbarNetworking.clientEnabled = true);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WideHotbarNetworking.clientEnabled = false);

		for (int i = 0; i < EXTRA_KEYS.length; i++) {
			EXTRA_KEYS[i] = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.wide_hotbar.slot_" + (WideHotbar.VANILLA_SIZE + 1 + i), DEFAULT_KEYS[i], KeyMapping.Category.INVENTORY)
			);
		}
		ClientTickEvents.END_CLIENT_TICK.register(WideHotbarClient::selectWithKeys);

		HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, vanilla -> (graphics, deltaTracker) -> {
			if (enabled()) {
				WideHotbarHud.extract(graphics, deltaTracker);
			} else {
				vanilla.extractRenderState(graphics, deltaTracker);
			}
		});
	}

	private static void selectWithKeys(final Minecraft minecraft) {
		for (int i = 0; i < EXTRA_KEYS.length; i++) {
			while (EXTRA_KEYS[i].consumeClick()) {
				if (enabled() && minecraft.player != null && !minecraft.player.isSpectator()) {
					minecraft.player.getInventory().setSelectedSlot(WideHotbar.FIRST_EXTRA_INDEX + i);
				}
			}
		}
	}
}
