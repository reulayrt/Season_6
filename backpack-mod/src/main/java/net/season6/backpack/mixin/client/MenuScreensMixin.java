package net.season6.backpack.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.MenuType;
import net.season6.backpack.Backpack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MenuScreens.class)
abstract class MenuScreensMixin {
	/** Tell the menu being built whether this is the /backpack window (titled with our translation key). */
	@Inject(method = "create", at = @At("HEAD"))
	private static void backpack$markOwnBackpack(final MenuType<?> type, final Minecraft minecraft, final int containerId, final Component title, final CallbackInfo ci) {
		Backpack.openingOwnBackpackScreen = title.getContents() instanceof TranslatableContents translatable
			&& translatable.getKey().equals("container.backpack.backpack");
	}

	@Inject(method = "create", at = @At("RETURN"))
	private static void backpack$clearOwnBackpack(final MenuType<?> type, final Minecraft minecraft, final int containerId, final Component title, final CallbackInfo ci) {
		Backpack.openingOwnBackpackScreen = false;
	}
}
