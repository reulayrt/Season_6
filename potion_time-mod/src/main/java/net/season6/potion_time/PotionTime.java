package net.season6.potion_time;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.season6.potion_time.mixin.MobEffectInstanceAccessor;
import org.jspecify.annotations.Nullable;

/**
 * A potion adds its time to the same effect at the same level instead of only topping it up to the potion's own
 * duration (vanilla), up to {@link #MAX_TICKS}. Only potions used by players add time:
 * <ul>
 * <li>drunk by a player ({@code PotionContents.onConsume});</li>
 * <li>splash potions thrown by a player or fired from a dispenser (no thrower), on every entity they hit
 * ({@code ThrownSplashPotion.onHitAsPotion}).</li>
 * </ul>
 * Effects from mobs (shulker levitation, guardian mining fatigue, witch splash potions), beacons, lingering clouds,
 * food and commands keep vanilla's rules. The potion items themselves are unchanged.
 */
public final class PotionTime {
	public static final String MOD_ID = "potion_time";

	/** Stacked potion time is capped at 2 hours (in ticks). Longer effects from elsewhere (commands) are never shortened. */
	public static final int MAX_TICKS = 2 * 60 * 60 * 20;

	/** The player whose drunk potion is being applied right now, else null. Server thread only. */
	private static @Nullable LivingEntity drinker;

	/** True while a player's (or dispenser's) splash potion applies its effects. Server thread only. */
	private static boolean splashing;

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

	/** Lets every entity hit add time until {@link #stopSplash}; returns the previous state to restore. */
	public static boolean startSplash(boolean adds) {
		boolean previous = splashing;
		splashing = adds;
		return previous;
	}

	public static void stopSplash(boolean previous) {
		splashing = previous;
	}

	/**
	 * Called at the head of {@code LivingEntity.addEffect}. While {@code entity} drinks a potion or is hit by a
	 * counted splash potion, adds the potion's duration to the effect it already has at the same amplifier:
	 * <ul>
	 * <li>the active effect: returns a copy of {@code incoming} with the summed duration, so vanilla's
	 * {@code MobEffectInstance.update} takes it (same level, longer) and sends the update to the client;</li>
	 * <li>a weaker level waiting under a stronger one (vanilla's hidden effect, e.g. Strength I under Strength II):
	 * adds to it directly (hidden effects aren't sent to clients).</li>
	 * </ul>
	 * A different level with nothing to add to, a new effect, infinite durations and instant effects keep vanilla's rules.
	 */
	public static MobEffectInstance stacked(LivingEntity entity, MobEffectInstance incoming) {
		if ((entity != drinker && !splashing) || incoming.isInfiniteDuration()
				|| incoming.getEffect().value().isInstantaneous()) {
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
