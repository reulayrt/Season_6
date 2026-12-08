package net.season6.mosquito_swat;

import com.github.alexthe666.alexsmobs.AlexsMobs;
import com.github.alexthe666.alexsmobs.entity.EntityCrimsonMosquito;
import com.github.alexthe666.alexsmobs.message.MessageMosquitoDismount;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.season6.mosquito_swat.mixin.alexsmobs.CrimsonMosquitoAccessor;

import java.util.List;

/**
 * A Crimson Mosquito drinking from a player rides them, sits low and to one side, takes only 1/3 damage from
 * the player it rides and never lets go when hit, so it can only be waited out (~4 s, 1 heart a second).
 * <ul>
 * <li>Any arm swing hits it with a normal attack from the held item (vanilla {@code Player.attack}: same damage,
 * cooldown, crits, enchantments), and every hit on it while attached, aimed or swung, first knocks it off
 * ({@link #knockOff}, the way it leaves on its own; {@code PlayerMixin}), so it takes full damage.</li>
 * <li>Mosquitoes fly with almost no air drag, so vanilla's base 0.4 knockback carried one ~4 blocks, out of
 * reach. Only {@value #KEEP_BASE_KNOCKBACK} of that base push is kept; extra knockback (Knockback enchantment,
 * sprint hits) is untouched.</li>
 * </ul>
 * After a swat it can't latch on again for {@value #STUN_TICKS} ticks (its fly-to-target goal is off, see
 * FlyTowardsTargetMixin). It keeps what it already drank and comes back for another bite.
 */
public final class Swat {
	/** No latching on again for 3 s after a swat. */
	public static final int STUN_TICKS = 60;
	/** Vanilla's knockback for every hit ({@code LivingEntity.knockback(0.4, ...)}). */
	private static final double BASE_KNOCKBACK = 0.4;
	public static final double KEEP_BASE_KNOCKBACK = 0.3;

	/** Implemented by EntityCrimsonMosquito through CrimsonMosquitoMixin. */
	public interface Swattable {
		long mosquito_swat$stunnedUntil();
		void mosquito_swat$setStunnedUntil(long gameTime);
	}

	public static boolean stunned(EntityCrimsonMosquito mosquito) {
		return mosquito.level().getGameTime() < ((Swattable) mosquito).mosquito_swat$stunnedUntil();
	}

	private Swat() {}

	/** An arm swing reported by the client, before vanilla resets the attack cooldown. */
	public static void swing(ServerPlayer player) {
		if (!player.isVehicle()) return;
		List<Entity> riders = List.copyOf(player.getPassengers());
		for (Entity rider : riders) {
			if (!(rider instanceof EntityCrimsonMosquito mosquito)) continue;
			// same gate as the server's attack packet handler (items with a minimum charge)
			if (player.cannotAttackWithItem(player.getMainHandItem(), 5)) knockOff(player, mosquito);
			else player.attack(mosquito); // PlayerMixin knocks it off first
		}
	}

	public static void knockOff(ServerPlayer player, EntityCrimsonMosquito mosquito) {
		mosquito.removeVehicle();
		AlexsMobs.sendMSGToAll(new MessageMosquitoDismount(mosquito.getId(), player.getId()));
		mosquito.setFlying(true);
		((CrimsonMosquitoAccessor) mosquito).mosquito_swat$setFlightTicks(-15);
		((Swattable) mosquito).mosquito_swat$setStunnedUntil(mosquito.level().getGameTime() + STUN_TICKS);
	}

	/** After the hit: take most of the base knockback back off its horizontal speed. */
	public static void dampenKnockback(EntityCrimsonMosquito mosquito) {
		Vec3 v = mosquito.getDeltaMovement();
		double len = Math.sqrt(v.x * v.x + v.z * v.z);
		if (len < 1.0E-4) return;
		double cut = Math.min(len, BASE_KNOCKBACK * (1.0 - KEEP_BASE_KNOCKBACK));
		double scale = (len - cut) / len;
		mosquito.setDeltaMovement(v.x * scale, v.y, v.z * scale);
		mosquito.hurtMarked = true;
	}
}
