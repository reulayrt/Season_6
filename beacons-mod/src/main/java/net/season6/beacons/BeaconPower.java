package net.season6.beacons;

import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Vanilla's beacon effect rules (duration, amplifier, secondary) with our range. */
public final class BeaconPower {
	public static void apply(Level level, BlockPos pos, int levels, Holder<MobEffect> primary, Holder<MobEffect> secondary, int range) {
		if (level.isClientSide() || primary == null || levels <= 0) return;
		int amplifier = levels >= 4 && Objects.equals(primary, secondary) ? 1 : 0;
		int duration = (9 + levels * 2) * 20;
		// vanilla box: range around the beacon, up to the top of the world
		AABB box = new AABB(pos).inflate(range).expandTowards(0, level.getHeight(), 0);
		for (var player : level.players()) {
			if (!(player instanceof ServerPlayer sp) || !box.contains(sp.position())) continue;
			sp.addEffect(new MobEffectInstance(primary, duration, amplifier, true, true));
			if (levels >= 4 && secondary != null && !Objects.equals(primary, secondary)) {
				sp.addEffect(new MobEffectInstance(secondary, duration, 0, true, true));
			}
		}
	}

	private BeaconPower() {}
}
