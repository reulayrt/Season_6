package net.season6.capes;

import java.util.EnumSet;
import java.util.Set;

/**
 * What a cape does while worn. Numbers are in vanilla terms: Speed I = +20% speed, Strength I = +3 attack damage,
 * Haste I = +20% mining speed and +10% attack speed, Resistance I = 20% less damage, Regeneration I = 1 health every
 * 50 ticks. Applied by {@link CapeBuffs}: attribute modifiers where an attribute exists, the rest by hooks.
 *
 * @param speed movement speed, fraction added (×, like the Speed effect)
 * @param attack attack damage added
 * @param resistance fraction of incoming damage taken away (like Resistance; not damage that bypasses it)
 * @param mining block break speed, fraction added
 * @param attackSpeed attack speed, fraction added
 * @param regenTicks heals 1 health every this many ticks (0 = none)
 * @param health max health added
 * @param knockback knockback resistance added (1 = none)
 * @param swim water movement efficiency added (Depth Strider III = 1)
 * @param oxygen oxygen bonus (Respiration levels)
 * @param submergedMining submerged mining speed added (Aqua Affinity = 0.8)
 * @param safeFall safe fall distance added, blocks
 * @param luck luck added
 * @param perks special effects
 */
public record Buffs(float speed, float attack, float resistance, float mining, float attackSpeed, int regenTicks, float health,
		float knockback, float swim, float oxygen, float submergedMining, float safeFall, float luck, Set<Perk> perks) {

	public enum Perk {
		/** Melee hits set the target alight (4 s). */
		EMBER_STRIKES,
		/** Never freezes in powder snow, walks on it like leather boots. */
		FROSTBOUND,
		/** Melee attackers are slowed (Slowness I, 2 s). */
		FROST_ARMOR;

		public String key() {
			return "capes.perk." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	public static Builder of() {
		return new Builder();
	}

	public boolean has(Perk perk) {
		return perks.contains(perk);
	}

	public static final class Builder {
		private float speed, attack, resistance, mining, attackSpeed, health, knockback, swim, oxygen, submergedMining, safeFall, luck;
		private int regenTicks;
		private final EnumSet<Perk> perks = EnumSet.noneOf(Perk.class);

		public Builder speed(float v) { speed = v; return this; }
		public Builder attack(float v) { attack = v; return this; }
		public Builder resistance(float v) { resistance = v; return this; }
		public Builder mining(float v) { mining = v; return this; }
		public Builder attackSpeed(float v) { attackSpeed = v; return this; }
		public Builder regen(int ticks) { regenTicks = ticks; return this; }
		public Builder health(float v) { health = v; return this; }
		public Builder knockback(float v) { knockback = v; return this; }
		public Builder swim(float v) { swim = v; return this; }
		public Builder oxygen(float v) { oxygen = v; return this; }
		public Builder submergedMining(float v) { submergedMining = v; return this; }
		public Builder safeFall(float v) { safeFall = v; return this; }
		public Builder luck(float v) { luck = v; return this; }
		public Builder perk(Perk p) { perks.add(p); return this; }

		public Buffs build() {
			return new Buffs(speed, attack, resistance, mining, attackSpeed, regenTicks, health, knockback, swim, oxygen, submergedMining, safeFall,
					luck, Set.copyOf(perks));
		}
	}
}
