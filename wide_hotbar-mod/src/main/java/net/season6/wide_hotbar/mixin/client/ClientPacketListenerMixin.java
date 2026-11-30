package net.season6.wide_hotbar.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.season6.wide_hotbar.WideHotbar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	/** Items picked up into hotbar slots 10-15 and tool slots get vanilla's little "pop" on the hotbar too. */
	@ModifyExpressionValue(
		method = "handleContainerSetSlot",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/InventoryMenu;isHotbarSlot(I)Z")
	)
	private boolean wide_hotbar$popExtraSlots(final boolean original, final ClientboundContainerSetSlotPacket packet) {
		Minecraft minecraft = Minecraft.getInstance();
		return original || minecraft.player != null && WideHotbar.isAddedMenuSlot(minecraft.player.inventoryMenu, packet.getSlot());
	}
}
