package net.season6.dragons.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.season6.dragons.arena.Fights;

/**
 * A player logging out leaves their fight ({@link Fights#onDisconnect}) on the server thread, before vanilla saves
 * them, so the downed state taken off here (glow, slowness) is gone from the save too. Fabric's DISCONNECT event,
 * used up to 1.5.0, fired on a network thread while the fight ticked on the server thread.
 */
@Mixin(PlayerList.class)
abstract class PlayerListMixin {
	@Inject(method = "remove", at = @At("HEAD"))
	private void dragons$leaveFight(ServerPlayer player, CallbackInfo ci) {
		Fights.onDisconnect(player);
	}
}
