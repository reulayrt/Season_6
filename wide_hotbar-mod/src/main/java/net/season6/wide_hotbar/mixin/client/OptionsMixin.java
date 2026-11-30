package net.season6.wide_hotbar.mixin.client;

import net.minecraft.client.Options;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(Options.class)
abstract class OptionsMixin {
	/** Default keys move up one: key 1 is tool slot 1 (wide_hotbar), so "Hotbar Slot 1".."9" default to 2..9 and 0. */
	@ModifyArgs(
		method = "<init>",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;<init>(Ljava/lang/String;ILnet/minecraft/client/KeyMapping$Category;)V")
	)
	private void wide_hotbar$shiftHotbarKeys(final Args args) {
		String name = args.get(0);
		if (name.startsWith("key.hotbar.")) {
			int slot = Integer.parseInt(name.substring("key.hotbar.".length()));
			args.set(1, slot < 9 ? GLFW.GLFW_KEY_1 + slot : GLFW.GLFW_KEY_0);
		}
	}
}
