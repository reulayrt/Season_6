package net.season6.lumen.client;

import java.lang.reflect.Method;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Whether an Iris shader pack is in use (by reflection, so Iris stays optional). Shader packs draw
 * the {@code lightning} render type in their own fixed colour (Photon: white), so lumen's additive
 * glows switch to emissive translucent geometry, which shader packs colour from the vertices.
 */
final class ShaderPacks {
	private static Object api;
	private static Method inUse;
	private static boolean failed = !FabricLoader.getInstance().isModLoaded("iris");

	static boolean active() {
		if (failed) return false;
		try {
			if (inUse == null) {
				Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				api = c.getMethod("getInstance").invoke(null);
				inUse = c.getMethod("isShaderPackInUse");
			}
			return (Boolean) inUse.invoke(api);
		} catch (ReflectiveOperationException | RuntimeException e) {
			failed = true;
			return false;
		}
	}

	private ShaderPacks() {}
}
