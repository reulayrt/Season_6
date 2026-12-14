package net.season6.dragons.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.season6.dragons.DragonKind;
import net.season6.dragons.arena.PlayerState;

/** Downed players crawl (both sides, from the synced attachment); nobody but creative players breaks blocks in an arena. */
@Mixin(Player.class)
abstract class PlayerMixin {
	@Inject(method = "getDesiredPose", at = @At("HEAD"), cancellable = true)
	private void dragons$downedCrawl(CallbackInfoReturnable<Pose> cir) {
		if (PlayerState.isDowned((Player) (Object) this)) cir.setReturnValue(Pose.SWIMMING);
	}

	@Inject(method = "blockActionRestricted", at = @At("HEAD"), cancellable = true)
	private void dragons$arenaRestricted(Level level, BlockPos pos, GameType type, CallbackInfoReturnable<Boolean> cir) {
		if (type != GameType.CREATIVE && type != GameType.SPECTATOR && DragonKind.isArena(level)) cir.setReturnValue(true);
	}
}
