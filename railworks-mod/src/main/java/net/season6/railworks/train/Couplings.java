package net.season6.railworks.train;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.season6.railworks.car.CargoCarEntity;
import net.season6.railworks.car.LocomotiveEntity;
import net.season6.railworks.car.Paint;

/**
 * Sneak + right-click on a minecart:
 *   with a chain   first the front car, then the car to hang behind it (uses the chain);
 *   with shears    uncouple this car from the one in front (gives the chain back);
 *   with a chest   (cargo car) one more row of slots, up to 6;
 *   empty hand     train status (cars, power / weight, speed, fuel).
 */
public final class Couplings {
	private static final double REACH = 4.0;
	private static final long PENDING_TICKS = 30 * 20;

	private record Pending(UUID cart, long since) {}

	private static final Map<UUID, Pending> PENDING = new HashMap<>();

	public static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(entity instanceof AbstractMinecart cart)) return InteractionResult.PASS;
			ItemStack stack = player.getItemInHand(hand);
			if (cart instanceof TrainCar && (stack.has(DataComponents.DYE) || stack.is(Items.WATER_BUCKET))) {
				if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) paint(server, sp, cart, stack);
				return InteractionResult.SUCCESS;
			}
			if (!player.isShiftKeyDown()) return InteractionResult.PASS;
			boolean handled = stack.is(Items.IRON_CHAIN) || stack.is(Items.SHEARS) || stack.isEmpty()
					|| (stack.is(Items.CHEST) && cart instanceof CargoCarEntity);
			if (!handled) return InteractionResult.PASS;
			if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
			if (stack.is(Items.IRON_CHAIN)) couple(server, sp, cart, stack);
			else if (stack.is(Items.SHEARS)) uncouple(server, sp, cart);
			else if (stack.is(Items.CHEST)) upgrade(server, sp, (CargoCarEntity) cart, stack);
			else sp.sendOverlayMessage(Trains.status(server, cart));
			return InteractionResult.SUCCESS;
		});
	}

	private static void couple(ServerLevel level, ServerPlayer player, AbstractMinecart cart, ItemStack chain) {
		Pending pending = PENDING.get(player.getUUID());
		if (pending == null || level.getGameTime() - pending.since > PENDING_TICKS
				|| !(level.getEntity(pending.cart) instanceof AbstractMinecart front) || front.isRemoved()) {
			PENDING.put(player.getUUID(), new Pending(cart.getUUID(), level.getGameTime()));
			say(player, "railworks.couple.first", ChatFormatting.AQUA);
			return;
		}
		PENDING.remove(player.getUUID());
		if (front == cart) {
			say(player, "railworks.couple.cancelled", ChatFormatting.GRAY);
			return;
		}
		if (front.distanceTo(cart) > REACH) {
			say(player, "railworks.couple.too_far", ChatFormatting.RED);
			return;
		}
		// Both cars must be the end of their train (or on their own), and not in the same train.
		if (!isEnd(front) || !isEnd(cart)) {
			say(player, "railworks.couple.middle", ChatFormatting.RED);
			return;
		}
		if (Trains.headOf(level, front) == Trains.headOf(level, cart)) {
			say(player, "railworks.couple.loop", ChatFormatting.RED);
			return;
		}
		// Order doesn't matter: link a tail to a head, flipping one train if both ends point the same way.
		AbstractMinecart a = front, b = cart;
		if (a.hasAttached(Trains.BACK) || b.hasAttached(Trains.FRONT)) {
			if (!b.hasAttached(Trains.BACK) && !a.hasAttached(Trains.FRONT)) {
				a = cart;
				b = front;
			} else if (!a.hasAttached(Trains.BACK)) {
				Trains.reverse(level, b);
			} else {
				Trains.reverse(level, a);
			}
		}
		a.setAttached(Trains.BACK, b.getUUID());
		b.setAttached(Trains.FRONT, a.getUUID());
		Trains.locomotiveFirst(level, b);
		if (!player.getAbilities().instabuild) chain.shrink(1);
		level.playSound(null, cart.getX(), cart.getY(), cart.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1.0F, 1.0F);
		int cars = 1;
		AbstractMinecart c = Trains.headOf(level, cart);
		while (c.hasAttached(Trains.BACK) && level.getEntity(c.getAttached(Trains.BACK)) instanceof AbstractMinecart next && cars < Trains.MAX_CARS) {
			cars++;
			c = next;
		}
		player.sendOverlayMessage(Component.translatable("railworks.couple.done", cars).withStyle(ChatFormatting.GREEN));
	}

	private static boolean isEnd(AbstractMinecart cart) {
		return !cart.hasAttached(Trains.FRONT) || !cart.hasAttached(Trains.BACK);
	}

	/** Dye: body colour (sneak: trim colour); water bucket: wash the paint off. */
	private static void paint(ServerLevel level, ServerPlayer player, AbstractMinecart cart, ItemStack stack) {
		if (stack.is(Items.WATER_BUCKET)) {
			if (Paint.get(cart, Paint.BODY) == Paint.NONE && Paint.get(cart, Paint.TRIM) == Paint.NONE) return;
			Paint.set(cart, Paint.BODY, Paint.NONE);
			Paint.set(cart, Paint.TRIM, Paint.NONE);
			level.playSound(null, cart.getX(), cart.getY(), cart.getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 0.8F, 1.2F);
			level.sendParticles(ParticleTypes.SPLASH, cart.getX(), cart.getY() + 0.8, cart.getZ(), 30, 0.5, 0.3, 0.5, 0.1);
			say(player, "railworks.paint.washed", ChatFormatting.AQUA);
			return;
		}
		DyeColor dye = stack.get(DataComponents.DYE);
		boolean trim = player.isShiftKeyDown();
		var part = trim ? Paint.TRIM : Paint.BODY;
		Paint paint = Paint.of(dye);
		if (Paint.get(cart, part) == paint) return;
		Paint.set(cart, part, paint);
		if (!player.getAbilities().instabuild) stack.shrink(1);
		level.playSound(null, cart.getX(), cart.getY(), cart.getZ(), SoundEvents.DYE_USE, SoundSource.NEUTRAL, 1.0F, 1.0F);
		player.sendOverlayMessage(Component.translatable(trim ? "railworks.paint.trim" : "railworks.paint.body",
				Component.translatable("color.minecraft." + dye.getName())).withStyle(ChatFormatting.AQUA));
	}

	private static void uncouple(ServerLevel level, ServerPlayer player, AbstractMinecart cart) {
		boolean front = cart.hasAttached(Trains.FRONT);
		if (!front && !cart.hasAttached(Trains.BACK)) {
			say(player, "railworks.couple.none", ChatFormatting.GRAY);
			return;
		}
		AttachmentType<UUID> mine = front ? Trains.FRONT : Trains.BACK, theirs = front ? Trains.BACK : Trains.FRONT;
		UUID otherId = cart.removeAttached(mine);
		if (otherId != null && level.getEntity(otherId) instanceof AbstractMinecart other && cart.getUUID().equals(other.getAttached(theirs))) {
			other.removeAttached(theirs);
		}
		if (!player.getAbilities().instabuild) cart.spawnAtLocation(level, new ItemStack(Items.IRON_CHAIN));
		level.playSound(null, cart.getX(), cart.getY(), cart.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 1.0F, 1.0F);
		say(player, "railworks.couple.removed", ChatFormatting.YELLOW);
	}

	private static void upgrade(ServerLevel level, ServerPlayer player, CargoCarEntity cart, ItemStack chest) {
		if (!cart.upgrade()) {
			say(player, "railworks.cargo.max", ChatFormatting.YELLOW);
			return;
		}
		if (!player.getAbilities().instabuild) chest.shrink(1);
		level.playSound(null, cart.getX(), cart.getY(), cart.getZ(), SoundEvents.WOOD_PLACE, SoundSource.NEUTRAL, 1.0F, 1.0F);
		player.sendOverlayMessage(Component.translatable("railworks.cargo.upgraded", cart.getContainerSize()).withStyle(ChatFormatting.GREEN));
	}

	private static void say(ServerPlayer player, String key, ChatFormatting color) {
		player.sendOverlayMessage(Component.translatable(key).withStyle(color));
	}

	private Couplings() {}
}
