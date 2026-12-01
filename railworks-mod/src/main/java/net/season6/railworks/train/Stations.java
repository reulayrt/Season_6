package net.season6.railworks.train;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.season6.railworks.Railworks;
import net.season6.railworks.block.StationRailBlock;

/**
 * Station rails: a lone cart or a train's head that rolls over one stops, waits the rail's delay (or
 * while it is redstone powered) and is sent off the way it was going.
 */
final class Stations {
	/** Departure speed, blocks/tick (10 b/s); powered rails after the station do the rest. */
	private static final double LAUNCH = 0.5;

	private static final class Stop {
		final BlockPos rail;
		final Vec3 heading;
		long leaveAt;
		boolean departing;

		Stop(BlockPos rail, Vec3 heading, long leaveAt) {
			this.rail = rail;
			this.heading = heading;
			this.leaveAt = leaveAt;
		}
	}

	private static final Map<UUID, Stop> STOPS = new HashMap<>();
	/** Where each cart ended its last tick (vanilla's xo/zo are reset at every block step under the improved physics). */
	private static final Map<UUID, Vec3> LAST = new HashMap<>();

	static void forget(AbstractMinecart cart) {
		STOPS.remove(cart.getUUID());
		LAST.remove(cart.getUUID());
	}

	static void check(ServerLevel level, AbstractMinecart cart) {
		UUID id = cart.getUUID();
		Vec3 to = cart.position();
		Vec3 from = LAST.put(id, to);
		Stop stop = STOPS.get(id);
		if (stop != null && stop.departing) {
			if (cart.blockPosition().distManhattan(stop.rail) > 3) STOPS.remove(id);
			return;
		}
		if (stop != null) {
			BlockState state = level.getBlockState(stop.rail);
			if (!state.is(Railworks.STATION_RAIL)) {
				STOPS.remove(id);
				return;
			}
			cart.setDeltaMovement(Vec3.ZERO);
			if (!state.getValue(StationRailBlock.POWERED) && level.getGameTime() >= stop.leaveAt) {
				stop.departing = true;
				cart.setDeltaMovement(stop.heading.scale(LAUNCH));
				level.playSound(null, cart.getX(), cart.getY(), cart.getZ(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.2F, 0.8F);
			}
			return;
		}
		// Arriving: did the cart cross a station rail this tick? (at full speed it moves 3 blocks a tick)
		if (from == null || from.distanceToSqr(to) > 100.0) return; // first tick here, or teleported
		Vec3 travel = to.subtract(from);
		if (travel.horizontalDistanceSqr() < 1.0E-6) return;
		int n = Math.max(1, (int) Math.ceil(travel.length() / 0.25));
		for (int k = 0; k <= n; k++) {
			BlockPos pos = BlockPos.containing(from.lerp(to, (double) k / n));
			for (BlockPos check : new BlockPos[] { pos, pos.below() }) {
				BlockState state = level.getBlockState(check);
				if (!state.is(Railworks.STATION_RAIL)) continue;
				Vec3 heading = new Vec3(travel.x, 0.0, travel.z).normalize();
				int seconds = StationRailBlock.seconds(state);
				STOPS.put(id, new Stop(check.immutable(), heading, level.getGameTime() + seconds * 20L));
				cart.setDeltaMovement(Vec3.ZERO);
				level.playSound(null, cart.getX(), cart.getY(), cart.getZ(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.0F, 1.2F);
				Component msg = state.getValue(StationRailBlock.POWERED)
						? Component.translatable("railworks.station.held").withStyle(ChatFormatting.AQUA)
						: Component.translatable("railworks.station.stop", seconds).withStyle(ChatFormatting.AQUA);
				tellRiders(level, cart, msg);
				return;
			}
		}
	}

	private static void tellRiders(ServerLevel level, AbstractMinecart head, Component msg) {
		Train train = Trains.led(head);
		Iterable<AbstractMinecart> cars = train != null ? train.cars : java.util.List.of(head);
		for (AbstractMinecart car : cars) {
			for (Entity passenger : car.getPassengers()) {
				if (passenger instanceof ServerPlayer player) player.sendSystemMessage(msg);
			}
		}
	}

	private Stations() {}
}
