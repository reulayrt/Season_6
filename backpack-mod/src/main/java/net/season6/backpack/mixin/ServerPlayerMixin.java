package net.season6.backpack.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.season6.backpack.Backpack;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
	/**
	 * Respawning (or returning from the End) creates a new player object. If the backpack wasn't dropped on
	 * death (keepInventory, or the End exit) its contents carry over; otherwise it's already empty.
	 */
	@Inject(method = "restoreFrom", at = @At("TAIL"))
	private void backpack$keepBackpack(final ServerPlayer oldPlayer, final boolean restoreAll, final CallbackInfo ci) {
		Backpack.copy(oldPlayer, (ServerPlayer) (Object) this);
	}
}
