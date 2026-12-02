package net.season6.potion_time;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.season6.potion_time.mixin.MobEffectInstanceAccessor;
import org.jspecify.annotations.Nullable;

/**
 * Drinking a potion adds its time to the same effect at the same level instead of only topping it up to the
 * potion's own duration (vanilla), up to {@link #MAX_TICKS}. Only drunk potions (players, {@code PotionContents.onConsume})
 * add time: effects from mobs (shulker levitation, guardian mining fatigue, witch potions), beacons, splash and
 * lingering potions, food and commands keep vanilla's rules. The potion items themselves are unchanged.
 */
public final class PotionTime {
	public static final String MOD_ID = "potion_time";

	/** Stacked potion time is capped at 2 hours (in ticks). Longer effects from elsewhere (commands) are never shortened. */
	public static final int MAX_TICKS = 2 * 60 * 60 * 20;

	/** The player whose drunk potion is being applied right now, else null. Server thread only. */
	private static @Nullable LivingEntity drinker;

	private PotionTime() {
	}

	/** Marks {@code entity} as drinking until {@link #stopDrinking}; returns the previous drinker to restore. */
	public static @Nullable LivingEntity startDrinking(@Nullable LivingEntity entity) {
		LivingEntity previous = drinker;
		drinker = entity;
		return previous;
	}

	public static void stopDrinking(@Nullable LivingEntity previous) {
		drinker = previous;
	}

	/**
	 * Called at the head of {@code LivingEntity.addEffect}. While {@code entity} drinks a potion, adds the potion's
	 * duration to the effect it already has at the same amplifier:
	 * <ul>
	 * <li>the active effect: returns a copy of {@code incoming} with the summed duration, so vanilla's
	 * {@code MobEffectInstance.update} takes it (same level, longer) and sends the update to the client;</li>
	 * <li>a weaker level waiting under a stronger one (vanilla's hidden effect, e.g. Strength I under Strength II):
	 * adds to it directly (hidden effects aren't sent to clients).</li>
	 * </ul>
	 * A different level with nothing to add to, a new effect, infinite durations and instant effects keep vanilla's rules.
	 */
	public static MobEffectInstance stacked(LivingEntity entity, MobEffectInstance incoming) {
		if (entity != drinker || incoming.isInfiniteDuration() || incoming.getEffect().value().isInstantaneous()) {
			return incoming;
		}
		MobEffectInstance active = entity.getEffect(incoming.getEffect());
		for (MobEffectInstance e = active; e != null; e = ((MobEffectInstanceAccessor) e).potion_time$hiddenEffect()) {
			if (e.getAmplifier() != incoming.getAmplifier()) continue;
			if (e.isInfiniteDuration()) return incoming;
			int total = add(e.getDuration(), incoming.getDuration());
			if (e == active) {
				MobEffectInstance copy = new MobEffectInstance(incoming);
				((MobEffectInstanceAccessor) copy).potion_time$setDuration(total);
				return copy;
			}
			if (total > e.getDuration()) ((MobEffectInstanceAccessor) e).potion_time$setDuration(total);
			return incoming;
		}
		return incoming;
	}

	/** {@code current + added}, at most {@link #MAX_TICKS}, but never less than the potion alone would give. */
	static int add(int current, int added) {
		long sum = (long) current + added;
		return (int) Math.max(added, Math.min(sum, MAX_TICKS));
	}
}
