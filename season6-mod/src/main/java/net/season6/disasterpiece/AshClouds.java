package net.season6.disasterpiece;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side record of active volcanic ash clouds. Disasterpiece only darkens the sky on each
 * client; this lets the server treat the area under a cloud as dark too (monsters spawn, undead
 * don't burn). Only touched from the server thread.
 */
public final class AshClouds {
	/** How close two cloud centers must be to count as the same cloud (darken is called every tick). */
	private static final double MERGE_DISTANCE = 48;
	/** Shortest post-eruption ashfall, even if the eruption ends right before sunrise. */
	private static final int MIN_AFTERMATH = 6000;

	private record Cloud(ResourceKey<Level> dim, double x, double z, double radius, long endTick) {}

	private static final List<Cloud> CLOUDS = new ArrayList<>();

	public static void add(ServerLevel level, Vec3 center, double radius, int ticks) {
		long end = now(level) + ticks;
		for (int i = 0; i < CLOUDS.size(); i++) {
			Cloud c = CLOUDS.get(i);
			if (c.dim == level.dimension() && sq(c.x - center.x) + sq(c.z - center.z) <= sq(MERGE_DISTANCE)) {
				CLOUDS.set(i, new Cloud(c.dim, c.x, c.z, Math.max(c.radius, radius), Math.max(c.endTick, end)));
				return;
			}
		}
		CLOUDS.add(new Cloud(level.dimension(), center.x, center.z, radius, end));
	}

	public static boolean covers(ServerLevel level, BlockPos pos) {
		if (CLOUDS.isEmpty()) return false;
		long now = now(level);
		CLOUDS.removeIf(c -> c.endTick < now);
		for (Cloud c : CLOUDS) {
			if (c.dim == level.dimension() && sq(c.x - pos.getX()) + sq(c.z - pos.getZ()) <= sq(c.radius)) return true;
		}
		return false;
	}

	/** Ticks until 7:00 the next morning (clock 1000), so ashfall runs through the night and clears in daylight. */
	public static int ticksUntilMorning(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return (int) Math.max(25000L - t, MIN_AFTERMATH);
	}

	private static long now(ServerLevel level) {
		return level.getServer().getTickCount();
	}

	private static double sq(double v) {
		return v * v;
	}

	private AshClouds() {}
}
