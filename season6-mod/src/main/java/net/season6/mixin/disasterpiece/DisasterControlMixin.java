package net.season6.mixin.disasterpiece;

import java.util.Map;

import com.disastermc.core.DisasterControl;
import com.disastermc.core.DisasterType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.season6.volcano.VolcanoSites;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every volcano (command, menu, random) goes through DisasterControl.spawn. Volcanoes only erupt at a
 * season6:volcano structure and only as the big plinian style: the spawn point is moved to the nearest
 * volcano's vent (within VolcanoSites.REACH), the variant forced to plinian, and refused if there's none.
 */
@Mixin(value = DisasterControl.class, remap = false)
public abstract class DisasterControlMixin {
	@Unique
	private static boolean season6$respawning;

	@Inject(method = "spawn", at = @At("HEAD"), cancellable = true)
	private static void season6$onlyAtVolcanoes(ServerLevel level, Vec3 origin, Vec3 facing, DisasterType type, String variant,
			Vec3 explicit, Map<String, Double> options, CallbackInfoReturnable<DisasterControl.Result> cir) {
		if (type != DisasterType.VOLCANO || season6$respawning) return;
		Vec3 near = explicit != null ? explicit : origin;
		BlockPos vent = near == null ? null : VolcanoSites.ventNear(level, BlockPos.containing(near));
		if (vent == null) {
			cir.setReturnValue(new DisasterControl.Result(false, Component.literal(
					"Volcanoes only erupt at a volcano. None within " + VolcanoSites.REACH
							+ " blocks; find one with /locate structure season6:volcano").withStyle(ChatFormatting.RED)));
			return;
		}
		season6$respawning = true;
		try {
			cir.setReturnValue(DisasterControl.spawn(level, origin, facing, type, "plinian", Vec3.atBottomCenterOf(vent), options));
		} finally {
			season6$respawning = false;
		}
	}
}
