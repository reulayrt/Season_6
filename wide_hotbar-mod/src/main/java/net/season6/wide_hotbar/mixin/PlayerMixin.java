package net.season6.wide_hotbar.mixin;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.season6.wide_hotbar.WideHotbar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
abstract class PlayerMixin {
	@Shadow
	public abstract Inventory getInventory();

	@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
	private void wide_hotbar$saveExtras(final ValueOutput output, final CallbackInfo ci) {
		WideHotbar.save(this.getInventory(), output);
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void wide_hotbar$loadExtras(final ValueInput input, final CallbackInfo ci) {
		WideHotbar.load(this.getInventory(), input);
	}

	/** A player who last played with the mod but joins without it (or with an old version) starts on hotbar slot 1. */
	@ModifyArg(
		method = "readAdditionalSaveData",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V")
	)
	private int wide_hotbar$loadSelectedSlot(final int slot) {
		return WideHotbar.isAdded(slot) && !WideHotbar.enabled((Player) (Object) this) ? 0 : slot;
	}
}
