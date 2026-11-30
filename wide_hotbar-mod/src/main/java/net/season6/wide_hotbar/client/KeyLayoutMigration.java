package net.season6.wide_hotbar.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Key layout 2 (wide_hotbar 1.1.0): 1 = tool slot 1, 2..9 and 0 = hotbar slots 1-9, - and = = hotbar slots 10-11.
 *
 * <p>New defaults only reach players without saved key bindings, so once per game folder this moves every hotbar key
 * that is still on its old default (1..9, and wide_hotbar 1.0.0's 0 / - / =) to the new one. Keys a player changed
 * themselves are left alone. Done when {@code config/wide_hotbar-keys.txt} says 2.
 */
final class KeyLayoutMigration {
	private static final Logger LOGGER = LoggerFactory.getLogger("wide_hotbar");
	private static final int LAYOUT = 2;
	private static final int UNBOUND = InputConstants.UNKNOWN.getValue();

	private KeyLayoutMigration() {
	}

	static void run(final Minecraft minecraft) {
		Path marker = FabricLoader.getInstance().getConfigDir().resolve("wide_hotbar-keys.txt");
		try {
			if (Files.exists(marker) && Integer.parseInt(Files.readString(marker).trim()) >= LAYOUT) {
				return;
			}
		} catch (IOException | NumberFormatException e) {
			// redo it
		}
		int moved = 0;
		KeyMapping[] hotbar = minecraft.options.keyHotbarSlots;
		for (int i = 0; i < hotbar.length; i++) {
			int newKey = i < 8 ? GLFW.GLFW_KEY_2 + i : GLFW.GLFW_KEY_0;
			moved += rebind(hotbar[i], GLFW.GLFW_KEY_1 + i, newKey);
		}
		moved += rebind(WideHotbarClient.EXTRA_KEYS[0], GLFW.GLFW_KEY_0, GLFW.GLFW_KEY_MINUS);
		moved += rebind(WideHotbarClient.EXTRA_KEYS[1], GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_EQUAL);
		moved += rebind(WideHotbarClient.EXTRA_KEYS[2], GLFW.GLFW_KEY_EQUAL, UNBOUND);
		if (moved > 0) {
			KeyMapping.resetMapping();
			minecraft.options.save();
		}
		LOGGER.info("Hotbar key layout {}: moved {} key(s) off their old defaults", LAYOUT, moved);
		try {
			Files.createDirectories(marker.getParent());
			Files.writeString(marker, LAYOUT + "\n");
		} catch (IOException e) {
			LOGGER.warn("Couldn't write {}", marker, e);
		}
	}

	private static int rebind(final KeyMapping mapping, final int oldKey, final int newKey) {
		if (!mapping.saveString().equals(InputConstants.Type.KEYSYM.getOrCreate(oldKey).getName())) {
			return 0;
		}
		mapping.setKey(newKey == UNBOUND ? InputConstants.UNKNOWN : InputConstants.Type.KEYSYM.getOrCreate(newKey));
		return 1;
	}
}
