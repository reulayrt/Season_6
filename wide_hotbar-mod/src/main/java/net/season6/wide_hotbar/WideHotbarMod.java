package net.season6.wide_hotbar;

import net.fabricmc.api.ModInitializer;

public class WideHotbarMod implements ModInitializer {
	@Override
	public void onInitialize() {
		WideHotbarNetworking.init();
	}
}
