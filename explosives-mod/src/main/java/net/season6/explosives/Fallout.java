package net.season6.explosives;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side record of standing mushroom clouds. The sky darkening is drawn on each client; this
 * lets the server treat the ground under a cloud as night too (monsters spawn, undead don't burn),
 * and re-sends clouds to players who join or arrive while one is up. Server thread only.
 */
public final class Fallout {
	private record Cloud(ResourceKey<Level> dimension, Vec3 center, long startTick, long seed) {
		int age(long now) {
			return (int) (now - startTick);
		}
	}

	private static final List<Cloud> CLOUDS = new ArrayList<>();

	public static void add(ServerLevel level, Vec3 center) {
		Cloud cloud = new Cloud(level.dimension(), center, now(level), level.getRandom().nextLong());
		CLOUDS.add(cloud);
		MushroomCloudPayload payload = new MushroomCloudPayload(center, 0, cloud.seed);
		for (ServerPlayer player : PlayerLookup.level(level)) {
			send(player, payload);
		}
	}

	/** Re-send the clouds standing in the player's current dimension (join, dimension change). */
	public static void syncTo(ServerPlayer player) {
		if (CLOUDS.isEmpty()) return;
		ServerLevel level = player.level();
		long now = now(level);
		CLOUDS.removeIf(c -> c.age(now) >= CloudTimeline.LIFETIME);
		for (Cloud cloud : CLOUDS) {
			if (cloud.dimension == level.dimension()) {
				send(player, new MushroomCloudPayload(cloud.center, cloud.age(now), cloud.seed));
			}
		}
	}

	/** True if a mushroom cloud makes it night at this spot. */
	public static boolean covers(ServerLevel level, BlockPos pos) {
		if (CLOUDS.isEmpty()) return false;
		long now = now(level);
		CLOUDS.removeIf(c -> c.age(now) >= CloudTimeline.LIFETIME);
		for (Cloud cloud : CLOUDS) {
			if (cloud.dimension != level.dimension()) continue;
			double dx = pos.getX() + 0.5 - cloud.center.x;
			double dz = pos.getZ() + 0.5 - cloud.center.z;
			if (CloudTimeline.darknessAt(cloud.age(now), Math.sqrt(dx * dx + dz * dz)) >= CloudTimeline.NIGHT_THRESHOLD) {
				return true;
			}
		}
		return false;
	}

	public static void clear() {
		CLOUDS.clear();
	}

	private static void send(ServerPlayer player, MushroomCloudPayload payload) {
		if (ServerPlayNetworking.canSend(player, MushroomCloudPayload.TYPE)) {
			ServerPlayNetworking.send(player, payload);
		}
	}

	private static long now(ServerLevel level) {
		return level.getServer().getTickCount();
	}

	private Fallout() {}
}
