package net.season6.wide_hotbar.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.WideHotbarNetworking;
import org.lwjgl.glfw.GLFW;

public class WideHotbarClient implements ClientModInitializer {
	private static final int UNBOUND = InputConstants.UNKNOWN.getValue();

	/**
	 * Default keys: 1 = tool slot 1, 2..9 and 0 = hotbar slots 1-9 (vanilla's mappings, defaults moved by
	 * {@code OptionsMixin}), - and = = hotbar slots 10-11. Everything else starts unbound.
	 */
	private static final int[] EXTRA_DEFAULTS = {GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_EQUAL, UNBOUND, UNBOUND, UNBOUND, UNBOUND};
	private static final int[] TOOL_DEFAULTS = {GLFW.GLFW_KEY_1, UNBOUND, UNBOUND, UNBOUND, UNBOUND, UNBOUND};

	/** Keys for hotbar slots 10-15. */
	public static final KeyMapping[] EXTRA_KEYS = new KeyMapping[WideHotbar.EXTRA_SIZE];
	/** Keys for tool slots 1-6. */
	public static final KeyMapping[] TOOL_KEYS = new KeyMapping[WideHotbar.TOOL_SIZE];

	public static boolean enabled() {
		return WideHotbarNetworking.clientEnabled;
	}

	/** Our keys in order: hotbar 10-15, then tools 1-6. */
	public static KeyMapping key(final int keyNumber) {
		return keyNumber < WideHotbar.EXTRA_SIZE ? EXTRA_KEYS[keyNumber] : TOOL_KEYS[keyNumber - WideHotbar.EXTRA_SIZE];
	}

	/** Inventory index selected / swapped by {@link #key}: 43..48 then 49..54. */
	public static int indexForKey(final int keyNumber) {
		return WideHotbar.FIRST_EXTRA_INDEX + keyNumber;
	}

	@Override
	public void onInitializeClient() {
		// 15 slots + tool slots only when the server we join has the mod too (it sends a hello during login).
		ClientConfigurationConnectionEvents.INIT.register((handler, client) -> WideHotbarNetworking.clientEnabled = false);
		ClientConfigurationNetworking.registerGlobalReceiver(WideHotbarNetworking.Hello.TYPE, (payload, context) -> WideHotbarNetworking.clientEnabled = true);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WideHotbarNetworking.clientEnabled = false);

		for (int i = 0; i < WideHotbar.EXTRA_SIZE; i++) {
			EXTRA_KEYS[i] = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.wide_hotbar.slot_" + (WideHotbar.VANILLA_SIZE + 1 + i), EXTRA_DEFAULTS[i], KeyMapping.Category.INVENTORY)
			);
		}
		for (int i = 0; i < WideHotbar.TOOL_SIZE; i++) {
			TOOL_KEYS[i] = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.wide_hotbar.tool_" + (i + 1), TOOL_DEFAULTS[i], KeyMapping.Category.INVENTORY)
			);
		}
		ClientLifecycleEvents.CLIENT_STARTED.register(KeyLayoutMigration::run);
		ClientTickEvents.END_CLIENT_TICK.register(WideHotbarClient::selectWithKeys);
		WideHotbarHud.register();
	}

	private static void selectWithKeys(final Minecraft minecraft) {
		for (int i = 0; i < WideHotbar.ADDED_SIZE; i++) {
			while (key(i).consumeClick()) {
				if (enabled() && minecraft.player != null && !minecraft.player.isSpectator()) {
					minecraft.player.getInventory().setSelectedSlot(indexForKey(i));
				}
			}
		}
	}
}
