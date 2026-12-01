package net.season6.railworks.train;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gamerules.GameRules;
import net.season6.railworks.Railworks;
import net.season6.railworks.car.LocomotiveEntity;

/**
 * Trains: cars coupled with a chain. Links are saved on the cars (front / back UUID attachments);
 * the running {@link Train} objects are rebuilt from them. A car with no front link that has a car
 * behind it, or that is an engine, leads a train.
 */
public final class Trains {
	public static final AttachmentType<UUID> FRONT = AttachmentRegistry.create(Railworks.id("train_front"), b -> b.persistent(UUIDUtil.CODEC));
	public static final AttachmentType<UUID> BACK = AttachmentRegistry.create(Railworks.id("train_back"), b -> b.persistent(UUIDUtil.CODEC));
	/** Engine cars: the train has fuel (synced, for the idle smoke on clients). */
	public static final AttachmentType<Boolean> FUELED = AttachmentRegistry.create(Railworks.id("fueled"),
			b -> b.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));
	/** Distance between car centres. */
	public static final double SPACING = 1.6;
	/** Fuel per engine car per burn, furnace ticks (coal 1600 = 20 burns per engine). */
	public static final int BURN_FUEL = 80;
	public static final int MAX_CARS = 32;
	/** A linked car that stays missing this long (destroyed while unloaded) is cut off. */
	private static final int MISSING_LIMIT = 200;

	private static final Map<UUID, Train> TRAINS = new HashMap<>();
	private static final Map<UUID, Integer> WAITING = new HashMap<>();
	private static final Map<UUID, net.minecraft.world.phys.Vec3> HELD = new HashMap<>();

	/** Loads this class so the link attachment types are registered before any world loads. */
	public static void init() {}

	public static boolean isCoupled(AbstractMinecart cart) {
		return cart.hasAttached(FRONT) || cart.hasAttached(BACK);
	}

	public static boolean isFollower(AbstractMinecart cart) {
		return cart.hasAttached(FRONT);
	}

	/** The train this cart leads (as of its last tick), if any. */
	public static Train led(AbstractMinecart cart) {
		return TRAINS.get(cart.getUUID());
	}

	private static boolean isEngine(AbstractMinecart cart) {
		return TrainCar.powerOf(cart) > 0;
	}

	/** End of every cart's server tick: stations, then lay out the train it leads. */
	public static void afterTick(ServerLevel level, AbstractMinecart cart) {
		if (isFollower(cart)) return;
		Stations.check(level, cart);
		UUID id = cart.getUUID();
		if (!cart.hasAttached(BACK) && !isEngine(cart)) {
			TRAINS.remove(id);
			return;
		}
		List<AbstractMinecart> cars = collect(level, cart);
		if (cars == null) {
			// Wait for the rest of the train to load; keep the speed it had and give it back after.
			HELD.putIfAbsent(id, cart.getDeltaMovement());
			cart.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			return;
		}
		net.minecraft.world.phys.Vec3 held = HELD.remove(id);
		if (held != null) cart.setDeltaMovement(held);
		Train train = TRAINS.get(id);
		if ((train == null || !train.ids.equals(cars.stream().map(Entity::getUUID).toList())) && cars.size() > 1
				&& !(cars.getFirst() instanceof LocomotiveEntity) && cars.getLast() instanceof LocomotiveEntity) {
			cart.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			reverse(level, cart); // built back to front: the locomotive leads from next tick
			return;
		}
		if (train == null || !train.ids.equals(cars.stream().map(Entity::getUUID).toList())) {
			train = new Train(cars);
			TRAINS.put(id, train);
		}
		train.update(level);
	}

	/** Head first; null while a linked car isn't loaded yet. Repairs broken / one-sided links. */
	private static List<AbstractMinecart> collect(ServerLevel level, AbstractMinecart head) {
		List<AbstractMinecart> cars = new ArrayList<>();
		Set<UUID> seen = new HashSet<>();
		AbstractMinecart car = head;
		cars.add(car);
		seen.add(car.getUUID());
		while (car.hasAttached(BACK) && cars.size() < MAX_CARS) {
			UUID backId = car.getAttached(BACK);
			Entity next = level.getEntity(backId);
			if (next == null) {
				int waited = WAITING.merge(head.getUUID(), 1, Integer::sum);
				if (waited < MISSING_LIMIT) return null;
				car.removeAttached(BACK);
				break;
			}
			if (!(next instanceof AbstractMinecart back) || back.isRemoved() || seen.contains(backId)
					|| !car.getUUID().equals(back.getAttached(FRONT))) {
				car.removeAttached(BACK);
				break;
			}
			cars.add(back);
			seen.add(backId);
			car = back;
		}
		WAITING.remove(head.getUUID());
		return cars;
	}

	/** Flip a whole train: every car swaps its front and back link. */
	public static void reverse(ServerLevel level, AbstractMinecart anyCar) {
		List<AbstractMinecart> cars = new ArrayList<>();
		AbstractMinecart car = headOf(level, anyCar);
		while (car != null && cars.size() < MAX_CARS) {
			cars.add(car);
			car = car.hasAttached(BACK) && level.getEntity(car.getAttached(BACK)) instanceof AbstractMinecart b ? b : null;
		}
		for (AbstractMinecart c : cars) {
			UUID front = c.removeAttached(FRONT), back = c.removeAttached(BACK);
			if (back != null) c.setAttached(FRONT, back);
			if (front != null) c.setAttached(BACK, front);
			forget(c);
		}
	}

	/** A locomotive at the back of a train (none at the front) is turned to lead it. True if flipped. */
	public static boolean locomotiveFirst(ServerLevel level, AbstractMinecart anyCar) {
		AbstractMinecart head = headOf(level, anyCar), tail = head;
		int guard = 0;
		while (tail.hasAttached(BACK) && level.getEntity(tail.getAttached(BACK)) instanceof AbstractMinecart b && guard++ < MAX_CARS) tail = b;
		if (head instanceof LocomotiveEntity || !(tail instanceof LocomotiveEntity)) return false;
		reverse(level, head);
		return true;
	}

	/** Car gone for good (broken / killed): drop its links; chains drop where it was if it broke. */
	public static void onRemoved(ServerLevel level, AbstractMinecart cart, boolean dropChains) {
		int links = 0;
		UUID front = cart.getAttached(FRONT), back = cart.getAttached(BACK);
		if (front != null) {
			links++;
			if (level.getEntity(front) instanceof AbstractMinecart f && cart.getUUID().equals(f.getAttached(BACK))) f.removeAttached(BACK);
		}
		if (back != null) {
			if (level.getEntity(back) instanceof AbstractMinecart b && cart.getUUID().equals(b.getAttached(FRONT))) b.removeAttached(FRONT);
		}
		if (dropChains && links > 0 && level.getGameRules().get(GameRules.ENTITY_DROPS)) {
			cart.spawnAtLocation(level, new ItemStack(Items.IRON_CHAIN, links));
		}
		forget(cart);
	}

	/** Unloaded or removed: forget its running train (rebuilt from the links when it ticks again). */
	public static void forget(AbstractMinecart cart) {
		TRAINS.remove(cart.getUUID());
		WAITING.remove(cart.getUUID());
		HELD.remove(cart.getUUID());
		Stations.forget(cart);
	}

	/** Walk front links to the car leading this one's train. */
	public static AbstractMinecart headOf(ServerLevel level, AbstractMinecart cart) {
		Set<UUID> seen = new HashSet<>();
		AbstractMinecart car = cart;
		while (car.hasAttached(FRONT) && seen.add(car.getUUID())) {
			if (!(level.getEntity(car.getAttached(FRONT)) instanceof AbstractMinecart front)) break;
			car = front;
		}
		return car;
	}

	/** Speed / power / fuel line for riders and the status check. */
	static Component summary(ServerLevel level, Train train, double bps) {
		MutableComponent line = Component.translatable("railworks.hud.speed", String.format("%.0f", bps)).withStyle(ChatFormatting.WHITE);
		line.append(Component.literal("  ·  ").withStyle(ChatFormatting.DARK_GRAY));
		if (!train.hasLocomotive()) {
			line.append(Component.translatable("railworks.hud.no_locomotive").withStyle(ChatFormatting.GRAY));
		} else if (!train.fueled()) {
			line.append(Component.translatable("railworks.hud.no_fuel").withStyle(ChatFormatting.RED));
		} else {
			int pct = (int) Math.round(100.0 * train.level() / 4.0);
			line.append(Component.translatable("railworks.hud.power", pct).withStyle(pct >= 100 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
			line.append(Component.literal("  ·  ").withStyle(ChatFormatting.DARK_GRAY));
			line.append(Component.translatable("railworks.hud.fuel", String.format("%.1f", train.coal(level))).withStyle(ChatFormatting.GOLD));
		}
		return line;
	}

	/** Sneak + right-click with an empty hand: what this train is made of and how fast it can go. */
	public static Component status(ServerLevel level, AbstractMinecart cart) {
		AbstractMinecart head = headOf(level, cart);
		Train train = led(head);
		if (train == null) return Component.translatable("railworks.status.single").withStyle(ChatFormatting.GRAY);
		MutableComponent line = Component.translatable("railworks.status.train", train.carCount(),
				String.format("%.0f", train.power()), String.format("%.1f", train.weight())).withStyle(ChatFormatting.AQUA);
		line.append(Component.literal("  ·  ").withStyle(ChatFormatting.DARK_GRAY));
		line.append(summary(level, train, head.getDeltaMovement().horizontalDistance() * 20.0));
		return line;
	}

	private Trains() {}
}
