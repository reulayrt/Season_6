package net.season6.beacons.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.season6.beacons.BeaconPower;
import net.season6.beacons.FarBeacons;
import net.season6.beacons.Pyramid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Bigger pyramids: the beacon's 4-second base check measures up to 8 layers ({@link Pyramid}); the
 * beacon still reports at most 4 levels (vanilla effect tiers, screen, advancements), and its effects use
 * the pyramid's range.
 */
@Mixin(BeaconBlockEntity.class)
public abstract class BeaconBlockEntityMixin {
	@Unique
	private Pyramid beacons$pyramid = Pyramid.NONE;

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/entity/BeaconBlockEntity;updateBase(Lnet/minecraft/world/level/Level;III)I"))
	private static int beacons$scan(Level level, int x, int y, int z, Operation<Integer> original, @Local(argsOnly = true) BeaconBlockEntity beacon) {
		Pyramid p = Pyramid.scan(level, new BlockPos(x, y, z));
		((BeaconBlockEntityMixin) (Object) beacon).beacons$pyramid = p;
		return Math.min(4, p.layers());
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/entity/BeaconBlockEntity;applyEffects(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;ILnet/minecraft/core/Holder;Lnet/minecraft/core/Holder;)V"))
	private static void beacons$apply(Level level, BlockPos pos, int levels, Holder<MobEffect> primary, Holder<MobEffect> secondary, Operation<Void> original,
			@Local(argsOnly = true) BeaconBlockEntity beacon) {
		Pyramid p = ((BeaconBlockEntityMixin) (Object) beacon).beacons$pyramid;
		int range = p.layers() > 0 ? p.range() : levels * 10 + 10;
		BeaconPower.apply(level, pos, levels, primary, secondary, range);
		if (level instanceof ServerLevel server) FarBeacons.record(server, pos, levels, primary, secondary, range);
	}
}
