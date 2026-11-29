package net.season6.ash;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Server-side record of volcanic ash clouds. Disasterpiece drives them (VolcanoMixin starts one at
 * the opening blast, SkyMixin keeps it erupting and ends the eruption); the client draws them
 * (VolcanoCloud). The server uses the shared timeline to make it night under the canopy (monsters
 * spawn, undead don't burn) and re-sends clouds to players who join or arrive. Server thread only.
 * Not saved: a server restart clears standing clouds.
 */
public final class VolcanoClouds {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** Disasterpiece's darken() positions follow the plume; anything this close belongs to the same cloud. */
	private static final double MERGE_DISTANCE = 300.0;
	/** No darken() call for this long while erupting = the eruption stopped some other way. */
	private static final int SILENCE_TIMEOUT = 400;
	/** Shortest canopy after the eruption, even if it ends right before sunrise. */
	private static final int MIN_AFTERMATH = 6000;

	private static final class Cloud {
		final ResourceKey<Level> dimension;
		final Vec3 vent;
		final long start;
		final long seed;
		long lastFeed;
		long eruptionEnd = -1;
		long end = -1;

		Cloud(ResourceKey<Level> dimension, Vec3 vent, long start, long seed) {
			this.dimension = dimension;
			this.vent = vent;
			this.start = start;
			this.seed = seed;
			this.lastFeed = start;
		}

		int age(long now) {
			return (int) (now - start);
		}

		VolcanoCloudPayload payload(long now) {
			return new VolcanoCloudPayload(vent, age(now), seed,
					eruptionEnd < 0 ? -1 : (int) (eruptionEnd - start), end < 0 ? -1 : (int) (end - start));
		}
	}

	private static final List<Cloud> CLOUDS = new ArrayList<>();
	private static MinecraftServer server;

	public static void onServerStarted(MinecraftServer started) {
		server = started;
	}

	/** Disasterpiece's Sky.clear() has no server argument. */
	public static void stopAllOnServer() {
		if (server != null) stopAll(server);
	}

	/** A volcano just blew: start a cloud over the vent (or keep the one already there). */
	public static void start(ServerLevel level, Vec3 vent) {
		if (find(level, vent) == null) create(level, vent);
	}

	/**
	 * Disasterpiece's Sky.darken(): called every tick while erupting (short cover) and at the end of
	 * the eruption (long cover, >= 1000 ticks) for the aftermath.
	 */
	public static void feed(ServerLevel level, Vec3 pos, int ticks) {
		Cloud cloud = find(level, pos);
		if (cloud == null) {
			// A late call after this eruption already ended (darken follows the plume, e.g. y 279):
			// the standing cloud covers it. Only start one here if there's no cloud at all.
			if (nearAny(level, pos)) return;
			cloud = create(level, pos);
		}
		long now = now(level);
		cloud.lastFeed = now;
		if (ticks >= 1000 && cloud.eruptionEnd < 0) endEruption(level, cloud, now);
	}

	/** /disaster stop: every cloud fades out now. */
	public static void stopAll(MinecraftServer server) {
		for (Cloud cloud : CLOUDS) {
			ServerLevel level = server.getLevel(cloud.dimension);
			if (level == null) continue;
			long now = now(level);
			if (cloud.eruptionEnd < 0) cloud.eruptionEnd = now;
			cloud.end = Math.min(cloud.end < 0 ? now : cloud.end, now);
			broadcast(level, cloud, now);
		}
	}

	public static void tick(MinecraftServer server) {
		if (CLOUDS.isEmpty() || server.getTickCount() % 20 != 0) return;
		long now = server.getTickCount();
		CLOUDS.removeIf(c -> !AshCloudTimeline.alive(c.age(now), c.end < 0 ? -1 : (int) (c.end - c.start)));
		for (Cloud cloud : CLOUDS) {
			if (cloud.eruptionEnd < 0 && now - cloud.lastFeed > SILENCE_TIMEOUT) {
				ServerLevel level = server.getLevel(cloud.dimension);
				if (level != null) endEruption(level, cloud, cloud.lastFeed);
			}
		}
	}

	/** True if an ash cloud makes it night at this spot. */
	public static boolean covers(ServerLevel level, BlockPos pos) {
		if (CLOUDS.isEmpty()) return false;
		long now = now(level);
		for (Cloud cloud : CLOUDS) {
			if (cloud.dimension != level.dimension()) continue;
			double dx = pos.getX() + 0.5 - cloud.vent.x;
			double dz = pos.getZ() + 0.5 - cloud.vent.z;
			int end = cloud.end < 0 ? -1 : (int) (cloud.end - cloud.start);
			if (AshCloudTimeline.darknessAt(cloud.age(now), end, Math.sqrt(dx * dx + dz * dz)) >= AshCloudTimeline.NIGHT_THRESHOLD) {
				return true;
			}
		}
		return false;
	}

	/** Re-send the clouds in the player's current dimension (join, dimension change). */
	public static void syncTo(ServerPlayer player) {
		if (CLOUDS.isEmpty()) return;
		ServerLevel level = player.level();
		long now = now(level);
		for (Cloud cloud : CLOUDS) {
			if (cloud.dimension == level.dimension()) send(player, cloud.payload(now));
		}
	}

	public static void clear() {
		CLOUDS.clear();
		server = null;
	}

	/** Ticks until 7:00 the next morning (clock 1000): ash runs through the night and clears in daylight. */
	public static int ticksUntilMorning(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return (int) Math.max(25000L - t, MIN_AFTERMATH);
	}

	// ------------------------------------------------------------------

	private static Cloud create(ServerLevel level, Vec3 vent) {
		Cloud cloud = new Cloud(level.dimension(), vent, now(level), level.getRandom().nextLong());
		CLOUDS.add(cloud);
		LOGGER.info("Volcanic ash cloud started at {} {} {}", (int) vent.x, (int) vent.y, (int) vent.z);
		broadcast(level, cloud, cloud.start);
		return cloud;
	}

	private static void endEruption(ServerLevel level, Cloud cloud, long at) {
		cloud.eruptionEnd = at;
		cloud.end = at + ticksUntilMorning(level);
		LOGGER.info("Volcanic eruption ended at {} {}; ash stays for {} ticks (until morning)", (int) cloud.vent.x, (int) cloud.vent.z, cloud.end - at);
		broadcast(level, cloud, now(level));
	}

	private static Cloud find(ServerLevel level, Vec3 pos) {
		Cloud best = null;
		double bestDist = MERGE_DISTANCE * MERGE_DISTANCE;
		for (Cloud cloud : CLOUDS) {
			if (cloud.dimension != level.dimension() || cloud.end >= 0) continue;
			double dx = pos.x - cloud.vent.x, dz = pos.z - cloud.vent.z;
			double d = dx * dx + dz * dz;
			if (d <= bestDist) {
				best = cloud;
				bestDist = d;
			}
		}
		return best;
	}

	/** Any cloud (erupting or already in its aftermath) within MERGE_DISTANCE. */
	private static boolean nearAny(ServerLevel level, Vec3 pos) {
		for (Cloud cloud : CLOUDS) {
			if (cloud.dimension != level.dimension()) continue;
			double dx = pos.x - cloud.vent.x, dz = pos.z - cloud.vent.z;
			if (dx * dx + dz * dz <= MERGE_DISTANCE * MERGE_DISTANCE) return true;
		}
		return false;
	}

	private static void broadcast(ServerLevel level, Cloud cloud, long now) {
		VolcanoCloudPayload payload = cloud.payload(now);
		for (ServerPlayer player : PlayerLookup.level(level)) send(player, payload);
	}

	private static void send(ServerPlayer player, VolcanoCloudPayload payload) {
		if (ServerPlayNetworking.canSend(player, VolcanoCloudPayload.TYPE)) ServerPlayNetworking.send(player, payload);
	}

	private static long now(ServerLevel level) {
		return level.getServer().getTickCount();
	}

	private VolcanoClouds() {}
}
