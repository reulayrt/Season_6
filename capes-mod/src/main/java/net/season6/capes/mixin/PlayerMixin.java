package net.season6.capes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;
import net.season6.capes.CapeSlot;

/** The cape drops on death like armor (kept with keepInventory). */
@Mixin(Player.class)
abstract class PlayerMixin {
	@Inject(method = "dropEquipment", at = @At("TAIL"))
	private void capes$dropCape(ServerLevel level, CallbackInfo ci) {
		if (level.getGameRules().get(GameRules.KEEP_INVENTORY)) return;
		Player self = (Player) (Object) this;
		ItemStack cape = CapeSlot.get(self);
		if (cape.isEmpty()) return;
		CapeSlot.set(self, ItemStack.EMPTY);
		self.drop(cape, true, false);
	}
}
