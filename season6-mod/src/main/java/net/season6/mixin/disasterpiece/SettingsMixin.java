package net.season6.mixin.disasterpiece;

import com.disastermc.core.DisasterType;
import com.disastermc.core.Settings;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.season6.volcano.VolcanoSites;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Random disasters only pick players for whom allowedAt is true (before warning signs start). A random
 * volcano is only allowed for a player near a season6:volcano, replacing the biome rule in the config.
 */
@Mixin(value = Settings.class, remap = false)
public abstract class SettingsMixin {
	@Inject(method = "allowedAt", at = @At("HEAD"), cancellable = true)
	private static void season6$volcanoOnlyNearVolcano(DisasterType type, ServerLevel level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		if (type == DisasterType.VOLCANO) cir.setReturnValue(VolcanoSites.ventNear(level, pos) != null);
	}
}
