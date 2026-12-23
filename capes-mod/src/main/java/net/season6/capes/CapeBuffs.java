package net.season6.capes;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.season6.capes.Buffs.Perk;

/**
 * Applies the worn cape's buffs. Attribute buffs are transient modifiers ({@code capes:<buff>}) set whenever the cape
 * changes and checked again every second (a respawned or freshly loaded player gets them back); the rest are hooks:
 * damage taken ({@code mixin.LivingEntityMixin}), regeneration (here, every tick), the perks (here and in mixins).
 */
public final class CapeBuffs {
	private static final Identifier SPEED = Capes.id("speed"), ATTACK = Capes.id("attack"), MINING = Capes.id("mining"),
			ATTACK_SPEED = Capes.id("attack_speed"), HEALTH = Capes.id("health"), KNOCKBACK = Capes.id("knockback"), SWIM = Capes.id("swim"),
			OXYGEN = Capes.id("oxygen"), SUBMERGED = Capes.id("submerged_mining"), SAFE_FALL = Capes.id("safe_fall"), LUCK = Capes.id("luck");

	private CapeBuffs() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (p.tickCount % 20 == 0) apply(p);
				Buffs b = buffs(p);
				if (b != null && b.regenTicks() > 0 && p.tickCount % b.regenTicks() == 0 && p.isAlive() && p.getHealth() < p.getMaxHealth()) {
					p.heal(1.0F);
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken <= 0.0F || blocked) return;
			// melee only: the attacker itself dealt the hit (not an arrow or a spell)
			if (source.getEntity() instanceof Player attacker && source.getDirectEntity() == attacker && attacker != entity
					&& has(attacker, Perk.EMBER_STRIKES) && !entity.fireImmune()) {
				entity.igniteForSeconds(4.0F);
			}
			if (entity instanceof Player wearer && has(wearer, Perk.FROST_ARMOR) && source.getDirectEntity() instanceof LivingEntity attacker
					&& source.getEntity() == attacker && attacker != wearer) {
				attacker.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 0), wearer);
			}
		});
	}

	/** The worn cape's buffs, or null. */
	public static Buffs buffs(Player p) {
		CapeType t = CapeSlot.type(p);
		return t == null ? null : t.buffs;
	}

	public static boolean has(Player p, Perk perk) {
		Buffs b = buffs(p);
		return b != null && b.has(perk);
	}

	public static float resistance(Player p) {
		Buffs b = buffs(p);
		return b == null ? 0.0F : b.resistance();
	}

	/** Sets (or clears) every attribute modifier for the cape p wears now. */
	public static void apply(Player p) {
		Buffs b = buffs(p);
		set(p, Attributes.MOVEMENT_SPEED, SPEED, b == null ? 0 : b.speed(), Operation.ADD_MULTIPLIED_TOTAL);
		set(p, Attributes.ATTACK_DAMAGE, ATTACK, b == null ? 0 : b.attack(), Operation.ADD_VALUE);
		set(p, Attributes.BLOCK_BREAK_SPEED, MINING, b == null ? 0 : b.mining(), Operation.ADD_MULTIPLIED_BASE);
		set(p, Attributes.ATTACK_SPEED, ATTACK_SPEED, b == null ? 0 : b.attackSpeed(), Operation.ADD_MULTIPLIED_TOTAL);
		set(p, Attributes.MAX_HEALTH, HEALTH, b == null ? 0 : b.health(), Operation.ADD_VALUE);
		set(p, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, b == null ? 0 : b.knockback(), Operation.ADD_VALUE);
		set(p, Attributes.WATER_MOVEMENT_EFFICIENCY, SWIM, b == null ? 0 : b.swim(), Operation.ADD_VALUE);
		set(p, Attributes.OXYGEN_BONUS, OXYGEN, b == null ? 0 : b.oxygen(), Operation.ADD_VALUE);
		set(p, Attributes.SUBMERGED_MINING_SPEED, SUBMERGED, b == null ? 0 : b.submergedMining(), Operation.ADD_VALUE);
		set(p, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL, b == null ? 0 : b.safeFall(), Operation.ADD_VALUE);
		set(p, Attributes.LUCK, LUCK, b == null ? 0 : b.luck(), Operation.ADD_VALUE);
	}

	private static void set(Player p, Holder<Attribute> attribute, Identifier id, double amount, Operation op) {
		AttributeInstance inst = p.getAttribute(attribute);
		if (inst == null) return;
		AttributeModifier old = inst.getModifier(id);
		if (amount == 0.0) {
			if (old != null) inst.removeModifier(id);
		} else if (old == null || old.amount() != amount || old.operation() != op) {
			inst.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
		}
	}
}
