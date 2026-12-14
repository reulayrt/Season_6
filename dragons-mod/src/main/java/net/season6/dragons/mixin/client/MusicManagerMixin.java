package net.season6.dragons.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.sounds.MusicManager;
import net.season6.dragons.client.BossMusic;

/** No vanilla music while a boss track plays. */
@Mixin(MusicManager.class)
public class MusicManagerMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void dragons$holdForBoss(CallbackInfo ci) {
		if (BossMusic.active()) ci.cancel();
	}
}
