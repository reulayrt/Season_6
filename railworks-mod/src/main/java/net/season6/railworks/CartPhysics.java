package net.season6.railworks;

import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import net.season6.railworks.train.Train;
import net.season6.railworks.train.Trains;

/**
 * Cart speed model (vanilla improved minecart physics, all speeds in blocks/tick unless noted):
 *  - cap {@link #MAX_SPEED} = 60 b/s for every cart (half in water, like vanilla);
 *  - a powered rail adds vanilla's 0.06 b/t (1.2 b/s) x kick, at most once per tick (vanilla rule);
 *  - slowdown per tick: vanilla's linear friction (0.3%/tick ridden, 2.5% empty) x drag, plus air
 *    drag above 8 b/s: AIR_DRAG x (v^2 - 64) b/s per block travelled, x drag.
 * Below 8 b/s carts behave exactly like vanilla's improved minecarts.
 *
 * Powered-rail spacing that holds a ridden cart at ~60 b/s (measured):
 *   no enchant every 3 | I every 9 | II every 20 | III every 40 | IV every 85 blocks (IV every 150: ~55 b/s).
 * Sparser rails settle lower (no enchant: every 6 blocks ~50 b/s, every 12 ~34).
 */
public final class CartPhysics {
	public static final double MAX_SPEED = 60.0 / 20.0;
	/** b/s lost per block travelled, per (b/s)^2 above {@link #AIR_FREE_SPEED}. */
	static final double AIR_DRAG = 0.00009;
	static final double AIR_FREE_SPEED = 8.0;

	public static final ResourceKey<Enchantment> MOMENTUM = ResourceKey.create(Registries.ENCHANTMENT, Railworks.id("momentum"));
	private static final double[] KICK = { 1.0, 1.5, 2.0, 2.5, 3.0 };
	private static final double[] DRAG = { 1.0, 0.5, 0.3, 0.18, 0.11 };

	public static int momentum(AbstractMinecart cart) {
		Integer level = cart.getAttached(Railworks.MOMENTUM_LEVEL);
		return level == null ? 0 : Mth.clamp(level, 0, KICK.length - 1);
	}

	/** Multiplier on vanilla's powered-rail boost (a train's head: the train's level; uses its fuel). */
	public static double kick(AbstractMinecart cart) {
		Train train = Trains.led(cart);
		return train != null ? train.onBoostKick() : KICK[momentum(cart)];
	}

	/** Multiplier on all slowdown (friction + air drag). */
	public static double drag(AbstractMinecart cart) {
		Train train = Trains.led(cart);
		return train != null ? train.dragMul() : DRAG[momentum(cart)];
	}

	/** Kick at a level 0-4 (fractions blend between Momentum levels). */
	public static double kickAt(double level) {
		return lerpTable(KICK, level);
	}

	public static double dragAt(double level) {
		return lerpTable(DRAG, level);
	}

	private static double lerpTable(double[] table, double level) {
		double l = Mth.clamp(level, 0.0, table.length - 1);
		int i = (int) Math.floor(l);
		if (i >= table.length - 1) return table[table.length - 1];
		return Mth.lerp(l - i, table[i], table[i + 1]);
	}

	/** Replaces vanilla's v x (f, 0, f) natural slowdown (water slowdown is applied after, by the caller). */
	public static Vec3 slowdown(AbstractMinecart cart, Vec3 velocity, double vanillaFactor) {
		double speed = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
		if (speed < 1.0E-7) return Vec3.ZERO;
		double drag = drag(cart);
		double loss = (1.0 - vanillaFactor) * drag * speed;
		double bps = speed * 20.0;
		if (bps > AIR_FREE_SPEED) loss += drag * AIR_DRAG * (bps * bps - AIR_FREE_SPEED * AIR_FREE_SPEED) * speed / 20.0;
		double scale = Math.max(0.0, speed - loss) / speed;
		return new Vec3(velocity.x * scale, 0.0, velocity.z * scale);
	}

	// --- Momentum on items ------------------------------------------------------------------

	private static Optional<Holder.Reference<Enchantment>> holder(RegistryAccess access) {
		return access.lookupOrThrow(Registries.ENCHANTMENT).get(MOMENTUM);
	}

	/** A cart placed from an item (player or dispenser) keeps the item's Momentum level. */
	public static void fromItem(RegistryAccess access, ItemStack stack, AbstractMinecart cart) {
		int level = holder(access).map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, stack)).orElse(0);
		if (level > 0) cart.setAttached(Railworks.MOMENTUM_LEVEL, level);
	}

	/** A broken cart drops its item with the Momentum level back on it. */
	public static ItemStack toItem(RegistryAccess access, AbstractMinecart cart, ItemStack stack) {
		int level = momentum(cart);
		if (level > 0) holder(access).ifPresent(h -> stack.enchant(h, level));
		return stack;
	}

	private CartPhysics() {}
}
