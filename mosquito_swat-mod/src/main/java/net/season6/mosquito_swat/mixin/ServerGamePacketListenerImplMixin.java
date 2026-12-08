package net.season6.mosquito_swat.mixin;

import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.season6.mosquito_swat.Swat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every arm swing a client reports (attack, punching air, mining, placing). Runs on the server thread, right
 * before vanilla's {@code player.swing}, which resets the attack cooldown: the swat's hit must come first or it
 * would always be a 0%-charged hit.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {
	@Shadow public ServerPlayer player;

	@Inject(method = "handleAnimate", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;swing(Lnet/minecraft/world/InteractionHand;)V"))
	private void mosquito_swat$swat(ServerboundSwingPacket packet, CallbackInfo ci) {
		Swat.swing(player);
	}
}
