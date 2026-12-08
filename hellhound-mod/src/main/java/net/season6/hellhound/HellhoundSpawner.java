package net.season6.hellhound;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Wild packs near players. Not vanilla biome spawning: in the Nether the mob caps are full of striders
 * (creature) or zombified piglins / endermen (monster), so a biome spawn entry either never gets a turn
 * or floods a biome with few monsters (warped forest). Instead, every second each player has a
 * 1 in {@value #ATTEMPT_SECONDS} chance to get a pack of {@value Hellhounds#PACK_MIN}-{@value Hellhounds#PACK_MAX}
 * on the ground {@value #MIN_DISTANCE}-{@value #MAX_DISTANCE} blocks away, in a {@code #hellhound:spawns_in}
 * biome, while no wild hellhound is within {@value #PACK_RADIUS} blocks of them (one pack at a time).
 * Wild hellhounds despawn like monsters ({@link HellhoundEntity#removeWhenFarAway}), so packs come and go.
 * Needs the {@code spawn_mobs} and {@code spawn_monsters} game rules, not peaceful.
 */
public final class HellhoundSpawner {
	/** On average one pack attempt per player every this many seconds. */
	public static final int ATTEMPT_SECONDS = 60;
	/** No new pack while a wild hellhound is this close to the player. */
	public static final int PACK_RADIUS = 128;
	public static final int MIN_DISTANCE = 32, MAX_DISTANCE = 72;
	/** Ground is searched this far above and below the player's height. */
	private static final int SCAN = 20;

	private HellhoundSpawner() {}

	static void tick(ServerLevel level) {
		if (level.getGameTime() % 20 != 0 || level.getDifficulty() == Difficulty.PEACEFUL) return;
		GameRules rules = level.getGameRules();
		if (!rules.get(GameRules.SPAWN_MOBS) || !rules.get(GameRules.SPAWN_MONSTERS)) return;
		RandomSource random = level.getRandom();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || random.nextInt(ATTEMPT_SECONDS) != 0) continue;
			BlockPos spot = findSpot(level, player, random);
			if (spot == null) continue;
			if (!level.getEntitiesOfClass(HellhoundEntity.class, player.getBoundingBox().inflate(PACK_RADIUS), h -> !h.isTame()).isEmpty()) continue;
			int spawned = spawnPack(level, spot, random);
			Hellhounds.LOG.info("Hellhounds: pack of {} at {} near {}", spawned, spot, player.getName().getString());
		}
	}

	private static BlockPos findSpot(ServerLevel level, ServerPlayer player, RandomSource random) {
		for (int i = 0; i < 12; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int distance = MIN_DISTANCE + random.nextInt(MAX_DISTANCE - MIN_DISTANCE + 1);
			int x = player.getBlockX() + Mth.floor(Math.cos(angle) * distance), z = player.getBlockZ() + Mth.floor(Math.sin(angle) * distance);
			BlockPos column = new BlockPos(x, player.getBlockY(), z);
			if (!level.isPositionEntityTicking(column) || !level.getBiome(column).is(Hellhounds.SPAWNS_IN)) continue;
			// highest standing room near the player's height (caves and ledges included)
			for (int dy = SCAN; dy >= -SCAN; dy--) {
				BlockPos pos = column.above(dy);
				if (level.isOutsideBuildHeight(pos) || !canStand(level, pos, random)) continue;
				if (!level.getBiome(pos).is(Hellhounds.SPAWNS_IN) || level.hasNearbyAlivePlayer(x + 0.5, pos.getY(), z + 0.5, MIN_DISTANCE - 8)) break;
				return pos;
			}
		}
		return null;
	}

	private static boolean canStand(ServerLevel level, BlockPos pos, RandomSource random) {
		return SpawnPlacements.isSpawnPositionOk(Hellhounds.HELLHOUND, level, pos)
				&& HellhoundEntity.checkSpawnRules(Hellhounds.HELLHOUND, level, EntitySpawnReason.NATURAL, pos, random)
				&& level.noCollision(Hellhounds.HELLHOUND.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
	}

	private static int spawnPack(ServerLevel level, BlockPos spot, RandomSource random) {
		int size = Hellhounds.PACK_MIN + random.nextInt(Hellhounds.PACK_MAX - Hellhounds.PACK_MIN + 1), spawned = 0;
		SpawnGroupData group = null;
		for (int tries = 0; spawned < size && tries < size * 6; tries++) {
			BlockPos pos = tries == 0 ? spot : ground(level, spot.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3), random);
			if (pos == null) continue;
			HellhoundEntity hound = Hellhounds.HELLHOUND.create(level, EntitySpawnReason.NATURAL);
			if (hound == null) break;
			hound.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			group = hound.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.NATURAL, group);
			level.addFreshEntityWithPassengers(hound);
			spawned++;
		}
		return spawned;
	}

	/** Standing room within 2 blocks up or down of {@code pos}. */
	private static BlockPos ground(ServerLevel level, BlockPos pos, RandomSource random) {
		for (int dy : new int[] {0, 1, -1, 2, -2}) {
			BlockPos p = pos.above(dy);
			if (canStand(level, p, random)) return p;
		}
		return null;
	}
}
