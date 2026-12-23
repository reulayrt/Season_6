package net.season6.capes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.season6.capes.CapeItem;
import net.season6.capes.CapeSlot;

/**
 * Creative inventory: the client sends each changed InventoryMenu slot, and vanilla only accepts slots 1..45. Accept
 * the cape slot too (capes only). Same pattern as wide_hotbar's, which handles only its own slots.
 */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
	@Shadow
	public ServerPlayer player;

	@Inject(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
			shift = At.Shift.AFTER), cancellable = true)
	private void capes$creativeCapeSlot(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo ci) {
		int slot = packet.slotNum();
		if (!player.hasInfiniteMaterials() || slot < 0 || slot != CapeSlot.slotIndex(player.inventoryMenu)) return;
		ci.cancel();
		ItemStack stack = packet.itemStack();
		if (stack.isEmpty() || stack.getItem() instanceof CapeItem && stack.isItemEnabled(player.level().enabledFeatures())) {
			player.inventoryMenu.getSlot(slot).setByPlayer(stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
		}
		player.inventoryMenu.setRemoteSlot(slot, stack);
		player.inventoryMenu.broadcastChanges();
	}
}
