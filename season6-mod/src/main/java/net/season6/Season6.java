package net.season6;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import net.season6.explosives.Explosives;
import net.season6.volcano.VolcanoRegistry;

public class Season6 implements ModInitializer {
	public static final String MOD_ID = "season6";

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		VolcanoRegistry.init();
		Explosives.init();
	}
}
