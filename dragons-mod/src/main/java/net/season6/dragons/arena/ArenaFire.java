package net.season6.dragons.arena;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;

/**
 * Fire Resistance in the fire dragon's fight (Logan, 1.6.0: an 8-minute potion made her fire too cheap): it halves
 * fire damage instead of cancelling it, and you still catch fire. In Vorgrath's arena that goes for every fire
 * ({@code #minecraft:is_fire}: her fire, burning, lava in the cracks, fire blocks, magma), anywhere for her own fire
 * ({@code dragons:dragon_fire}, only a test boss breathes it outside the arena). Everywhere else Fire Resistance is
 * vanilla. Applied by {@code mixin.LivingEntityMixin} in {@code LivingEntity.hurtServer}; the damage keeps its own type,
 * so Fire Protection and death messages stay as they are.
 */
public final class ArenaFire {
	/** Share of the fire damage Fire Resistance lets through. */
	public static final float SHARE = 0.5F;

	/**
	 * Fire damage e takes at {@link #SHARE} instead of not at all. Goes by e's own level, not the one passed to
	 * {@code hurtServer}: {@code /damage} passes the command source's level (the console's is the overworld).
	 */
	public static boolean halves(LivingEntity e, DamageSource src) {
		if (!src.is(DamageTypeTags.IS_FIRE) || !e.hasEffect(MobEffects.FIRE_RESISTANCE)) return false;
		return src.is(Dragons.DRAGON_FIRE) || fireArena(e.level());
	}

	/** The fire dragon's arena dimension. */
	public static boolean fireArena(Level level) {
		return level != null && level.dimension().equals(DragonKind.VORGRATH.arena());
	}

	private ArenaFire() {}
}
