package net.season6.wide_hotbar.mixin;

import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.season6.wide_hotbar.WideHotbar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
	@Shadow
	public ServerPlayer player;

	/** Vanilla rejects a selected slot >= 9 ("tried to set an invalid carried item"); accept the extra slots. */
	@Inject(
		method = "handleSetCarriedItem",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
			shift = At.Shift.AFTER
		),
		cancellable = true
	)
	private void wide_hotbar$selectExtraSlot(final ServerboundSetCarriedItemPacket packet, final CallbackInfo ci) {
		int slot = packet.getSlot();
		if (!WideHotbar.isExtra(slot) || !WideHotbar.enabled(this.player)) {
			return;
		}
		if (this.player.getInventory().getSelectedSlot() != slot && this.player.getUsedItemHand() == InteractionHand.MAIN_HAND) {
			this.player.stopUsingItem();
		}
		this.player.getInventory().setSelectedSlot(slot);
		this.player.resetLastActionTime();
		ci.cancel();
	}

	/** Creative inventory: vanilla only accepts InventoryMenu slots 1..45; accept the extra hotbar slots too. */
	@Inject(
		method = "handleSetCreativeModeSlot",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
			shift = At.Shift.AFTER
		),
		cancellable = true
	)
	private void wide_hotbar$creativeExtraSlot(final ServerboundSetCreativeModeSlotPacket packet, final CallbackInfo ci) {
		int slot = packet.slotNum();
		if (!this.player.hasInfiniteMaterials() || !WideHotbar.isExtraMenuSlot(this.player.inventoryMenu, slot)) {
			return;
		}
		ci.cancel();
		ItemStack itemStack = packet.itemStack();
		if (!itemStack.isItemEnabled(this.player.level().enabledFeatures())) {
			return;
		}
		if (itemStack.isEmpty() || itemStack.getCount() <= itemStack.getMaxStackSize()) {
			this.player.inventoryMenu.getSlot(slot).setByPlayer(itemStack);
			this.player.inventoryMenu.setRemoteSlot(slot, itemStack);
			this.player.inventoryMenu.broadcastChanges();
		}
	}
}
