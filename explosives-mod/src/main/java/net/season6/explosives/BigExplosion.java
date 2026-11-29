package net.season6.explosives;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ExplosionParticleInfo;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Explosions for the custom tiers, built to behave like a scaled-up vanilla TNT explosion.
 *
 * Entities: vanilla ServerExplosion.hurtEntities (exposure raycasts, knockback, blast protection via
 * the knockback-resistance attribute, projectile redirect) with ExplosiveTier's damage formula.
 *
 * Blocks: vanilla shoots 1352 rays that lose (resistance + 0.3) * 0.3 + 0.225 strength per 0.3-block
 * step, starting at power * (0.7..1.3). That leaves big gaps (star-shaped craters) past power ~12, so
 * instead every block within reach gets the cost of the straight line back to the center:
 * spent(block) = spent(block one step closer to the center) + per-block cost, with the same costs as
 * vanilla rays (air 0.75 per block, a solid block resistance + 1.05). A block breaks if what was spent
 * reaching it is less than the starting strength in its direction (power * 0.95..1.35, from smooth noise
 * so the crater edge is lumpy). Same physics as TNT, so crater size scales linearly with power in every
 * material, and obsidian/bedrock still stop it.
 *
 * Big tiers are spread over ticks: the scan has a time budget per tick, then blocks are removed in
 * distance order as an expanding shockwave (tier waveSpeed blocks per tick, also time-budgeted).
 */
public final class BigExplosion {
	/** Rays never reach further than this many times the power (air-only paths run out at ~1.35-1.7x). */
	private static final float REACH = 1.35F;
	private static final float MIN_STRENGTH = 0.95F;
	private static final float MAX_STRENGTH = 1.35F;
	private static final long SCAN_BUDGET_NANOS = 18_000_000L;
	private static final long DESTROY_BUDGET_NANOS = 22_000_000L;
	private static final int FAST_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	private static final float INF = Float.MAX_VALUE;
	private static final List<BigExplosion> ACTIVE = new ArrayList<>();

	private enum Phase { SCAN, DESTROY, UPDATE_EDGES, DONE }

	private final ServerLevel level;
	private final ExplosiveTier tier;
	private final BlockPos origin;
	private final ServerExplosion explosion;
	private final float power;
	private final int cap;
	private final long seed;
	private final LongArrayList[] shells;
	private final List<ItemStack> dropStacks = new ArrayList<>();
	private final List<BlockPos> dropPositions = new ArrayList<>();
	private Phase phase = Phase.SCAN;

	// Scan state (resumable): spent[] holds one octant, (a, b) the next row to compute.
	private float @Nullable [] spent;
	private int octant;
	private int rowA;
	private int rowB;
	private @Nullable LevelChunk cachedChunk;
	private long cachedChunkKey = Long.MIN_VALUE;

	// Destroy / edge-update state.
	private int shell;
	private int indexInShell;
	private float waveFront;
	private int destroyed;

	// Stats for the log line.
	private int ticks;
	private long scanNanos;
	private long destroyNanos;
	private long edgeNanos;

	private BigExplosion(ServerLevel level, @Nullable Entity source, DamageSource damageSource, Vec3 center, ExplosiveTier tier) {
		this.level = level;
		this.tier = tier;
		this.origin = BlockPos.containing(center);
		this.power = tier.radius();
		this.cap = Mth.ceil(power * REACH);
		this.seed = level.getRandom().nextLong();
		this.shells = new LongArrayList[cap + 2];
		Explosion.BlockInteraction interaction = level.getGameRules().get(GameRules.TNT_EXPLOSION_DROP_DECAY)
				? Explosion.BlockInteraction.DESTROY_WITH_DECAY : Explosion.BlockInteraction.DESTROY;
		// Never exploded itself: it is only the Explosion that blocks see in onExplosionHit (drops, TNT chains).
		this.explosion = new ServerExplosion(level, source, damageSource, null, center, power, false, interaction);
	}

	/** Detonate a tier at a point: hurt entities, send effects, then break blocks (now, or over the next ticks). */
	public static void detonate(ServerLevel level, @Nullable Entity source, Vec3 center, ExplosiveTier tier) {
		DamageSource damageSource = Explosion.getDefaultDamageSource(level, source);
		BigExplosion blast = new BigExplosion(level, source, damageSource, center, tier);
		level.gameEvent(source, GameEvent.EXPLODE, center);

		Map<ServerPlayer, Vec3> knockback = hurtEntities(level, source, blast.explosion, damageSource, center, tier);
		sendVanillaPackets(level, center, tier, knockback);
		sendEffects(level, center, tier);
		if (tier == ExplosiveTier.BOMB) {
			Fallout.add(level, center);
		}

		if (tier.waveSpeed() == 0) {
			// Small tiers: everything in this tick, like vanilla.
			long t0 = System.nanoTime();
			blast.runScan(Long.MAX_VALUE);
			long t1 = System.nanoTime();
			blast.phase = Phase.DESTROY;
			blast.waveFront = Float.MAX_VALUE;
			blast.runDestroy(Long.MAX_VALUE);
			blast.scanNanos = t1 - t0;
			blast.destroyNanos = System.nanoTime() - t1;
			blast.finish();
		} else {
			ACTIVE.add(blast);
		}
	}

	public static void tickAll(MinecraftServer server) {
		if (ACTIVE.isEmpty()) return;
		long start = System.nanoTime();
		for (Iterator<BigExplosion> it = ACTIVE.iterator(); it.hasNext(); ) {
			BigExplosion blast = it.next();
			blast.tick(start);
			if (blast.phase == Phase.DONE) it.remove();
		}
	}

	public static void clear() {
		ACTIVE.clear();
	}

	private void tick(long tickStart) {
		ticks++;
		long t0 = System.nanoTime();
		switch (phase) {
			case SCAN -> {
				if (runScan(tickStart + SCAN_BUDGET_NANOS)) {
					phase = Phase.DESTROY;
					spent = null;
				}
				scanNanos += System.nanoTime() - t0;
			}
			case DESTROY -> {
				waveFront += tier.waveSpeed();
				if (runDestroy(tickStart + DESTROY_BUDGET_NANOS)) {
					phase = Phase.UPDATE_EDGES;
					shell = 0;
					indexInShell = 0;
				}
				destroyNanos += System.nanoTime() - t0;
			}
			case UPDATE_EDGES -> {
				boolean done = runEdgeUpdates(tickStart + DESTROY_BUDGET_NANOS);
				edgeNanos += System.nanoTime() - t0;
				if (done) finish();
			}
			case DONE -> {}
		}
	}

	// ------------------------------------------------------------------ entities

	/** Vanilla ServerExplosion.hurtEntities with the tier's damage. Returns the knockback per hit player. */
	private static Map<ServerPlayer, Vec3> hurtEntities(ServerLevel level, @Nullable Entity source, ServerExplosion explosion,
			DamageSource damageSource, Vec3 center, ExplosiveTier tier) {
		Map<ServerPlayer, Vec3> hitPlayers = new HashMap<>();
		double reach = tier.radius() * 2.0;
		AABB box = new AABB(center.x - reach - 1, center.y - reach - 1, center.z - reach - 1,
				center.x + reach + 1, center.y + reach + 1, center.z + reach + 1);
		for (Entity entity : level.getEntities(source, box)) {
			if (entity.ignoreExplosion(explosion)) continue;
			double dist = Math.sqrt(entity.distanceToSqr(center)) / reach;
			if (dist > 1.0) continue;
			Vec3 entityOrigin = entity instanceof PrimedTnt ? entity.position() : entity.getEyePosition();
			Vec3 direction = entityOrigin.subtract(center).normalize();
			float exposure = ServerExplosion.getSeenPercent(center, entity);
			entity.hurtServer(level, damageSource, tier.entityDamage(dist, exposure));
			double resistance = entity instanceof LivingEntity living ? living.getAttributeValue(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE) : 0.0;
			Vec3 push = direction.scale((1.0 - dist) * exposure * (1.0 - resistance));
			entity.push(push);
			if (entity.is(EntityTypeTags.REDIRECTABLE_PROJECTILE) && entity instanceof Projectile projectile) {
				projectile.setOwner(damageSource.getEntity());
			} else if (entity instanceof ServerPlayer player && !player.isSpectator() && (!player.isCreative() || !player.getAbilities().flying)) {
				hitPlayers.put(player, push);
			}
			entity.onExplosionHit(source);
		}
		return hitPlayers;
	}

	/**
	 * The vanilla explosion packet: plays the bang and applies knockback client-side. Super TNT keeps
	 * vanilla's look; bigger tiers send it silent (their own effects bring the sound).
	 */
	private static void sendVanillaPackets(ServerLevel level, Vec3 center, ExplosiveTier tier, Map<ServerPlayer, Vec3> knockback) {
		boolean vanillaLook = tier == ExplosiveTier.SUPER_TNT;
		WeightedList<ExplosionParticleInfo> blockParticles = vanillaLook
				? WeightedList.<ExplosionParticleInfo>builder()
						.add(new ExplosionParticleInfo(ParticleTypes.POOF, 0.5F, 1.0F))
						.add(new ExplosionParticleInfo(ParticleTypes.SMOKE, 1.0F, 1.0F))
						.build()
				: WeightedList.of();
		var sound = vanillaLook ? SoundEvents.GENERIC_EXPLODE : BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.EMPTY);
		for (ServerPlayer player : level.players()) {
			Vec3 push = knockback.get(player);
			if (push != null || player.distanceToSqr(center) < 64.0 * 64.0) {
				player.connection.send(new ClientboundExplodePacket(center, tier.radius(), vanillaLook ? 400 : 0,
						Optional.ofNullable(push), ParticleTypes.EXPLOSION_EMITTER, sound, blockParticles));
			}
		}
	}

	private static void sendEffects(ServerLevel level, Vec3 center, ExplosiveTier tier) {
		ExplosionFxPayload payload = new ExplosionFxPayload(tier.ordinal(), center);
		var players = tier.fxRange() < 0 ? PlayerLookup.level(level) : PlayerLookup.around(level, center, tier.fxRange());
		for (ServerPlayer player : players) {
			if (ServerPlayNetworking.canSend(player, ExplosionFxPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	// ------------------------------------------------------------------ block scan

	private int side() {
		return cap + 1;
	}

	/** Compute which blocks break, row by row. Returns true when all 8 octants are done. */
	private boolean runScan(long deadline) {
		if (spent == null) spent = new float[side() * side() * side()];
		final int minY = level.getMinY();
		final int maxY = level.getMaxY();
		final float maxStrength = power * MAX_STRENGTH;
		final float minStrength = power * MIN_STRENGTH;
		final int capSq = cap * cap;
		int rows = 0;
		while (octant < 8) {
			int sx = (octant & 1) == 0 ? 1 : -1;
			int sy = (octant & 2) == 0 ? 1 : -1;
			int sz = (octant & 4) == 0 ? 1 : -1;
			int a = rowA;
			int b = rowB;
			int abSq = a * a + b * b;
			if (abSq <= capSq) {
				for (int c = 0; c <= cap; c++) {
					int distSq = abSq + c * c;
					if (distSq > capSq) break;
					int idx = (a * side() + b) * side() + c;
					int x = origin.getX() + sx * a;
					int y = origin.getY() + sy * b;
					int z = origin.getZ() + sz * c;
					if (y < minY || y > maxY) {
						spent[idx] = INF;
						continue;
					}
					float parentSpent;
					float step;
					if (distSq == 0) {
						parentSpent = 0.0F;
						step = 0.5F;
					} else {
						float len = (float) Math.sqrt(distSq);
						int pa = (int) Math.floor(a - a / len + 0.5F);
						int pb = (int) Math.floor(b - b / len + 0.5F);
						int pc = (int) Math.floor(c - c / len + 0.5F);
						parentSpent = spent[(pa * side() + pb) * side() + pc];
						if (parentSpent >= maxStrength) {
							spent[idx] = INF;
							continue;
						}
						step = len - (float) Math.sqrt(pa * pa + pb * pb + pc * pc);
					}
					BlockState state = blockAt(x, y, z);
					if (state == null) {
						spent[idx] = INF; // chunk not loaded: leave it alone
						continue;
					}
					float cost;
					boolean solid = !state.isAir();
					if (solid) {
						FluidState fluid = state.getFluidState();
						float resistance = Math.max(state.getBlock().getExplosionResistance(), fluid.getExplosionResistance());
						cost = (resistance + 1.05F) * step;
					} else {
						cost = 0.75F * step;
					}
					float total = parentSpent + cost;
					spent[idx] = total;
					if (!solid || total >= maxStrength) continue;
					if (total >= minStrength && total >= strength(sx * a, sy * b, sz * c)) continue;
					// Axis planes are shared by two octants: only the + side records them.
					if ((a == 0 && sx < 0) || (b == 0 && sy < 0) || (c == 0 && sz < 0)) continue;
					int shellIndex = Math.min((int) Math.sqrt(distSq), shells.length - 1);
					LongArrayList list = shells[shellIndex];
					if (list == null) shells[shellIndex] = list = new LongArrayList();
					list.add(BlockPos.asLong(x, y, z));
				}
			}
			// Advance to the next row.
			if (++rowB > cap) {
				rowB = 0;
				if (++rowA > cap) {
					rowA = 0;
					octant++;
				}
			}
			if ((++rows & 31) == 0 && System.nanoTime() > deadline) return octant >= 8;
		}
		return true;
	}

	/**
	 * Starting ray strength toward an offset: power * (0.95..1.35), smooth over directions plus a little
	 * grain. Vanilla rolls 0.7..1.3 per ray, but every block near the center is crossed by many rays and
	 * breaks if any of them is strong enough, so its craters behave like ~1.2x; this matches that.
	 */
	private float strength(int dx, int dy, int dz) {
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double ux = dx / len, uy = dy / len, uz = dz / len;
		double n = 0.65 * Noise.value(seed, ux * 2.3, uy * 2.3, uz * 2.3)
				+ 0.25 * Noise.value(seed + 7, ux * 6.1, uy * 6.1, uz * 6.1)
				+ 0.10 * Noise.hash01(seed + 13, dx, dy, dz);
		return power * (MIN_STRENGTH + (MAX_STRENGTH - MIN_STRENGTH) * (float) n);
	}

	private @Nullable BlockState blockAt(int x, int y, int z) {
		int cx = x >> 4;
		int cz = z >> 4;
		long key = (((long) cx) << 32) ^ (cz & 0xFFFFFFFFL);
		if (key != cachedChunkKey) {
			cachedChunk = level.getChunkSource().getChunkNow(cx, cz);
			cachedChunkKey = key;
		}
		if (cachedChunk == null) return null;
		LevelChunkSection section = cachedChunk.getSection(level.getSectionIndex(y));
		if (section.hasOnlyAir()) return Blocks.AIR.defaultBlockState();
		return section.getBlockState(x & 15, y & 15, z & 15);
	}

	// ------------------------------------------------------------------ destruction

	/** Break blocks shell by shell out to the wave front. Returns true when every shell is done. */
	private boolean runDestroy(long deadline) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int sinceCheck = 0;
		while (shell < shells.length) {
			if (shell > waveFront) return false;
			LongArrayList list = shells[shell];
			if (list != null) {
				while (indexInShell < list.size()) {
					pos.set(list.getLong(indexInShell++));
					destroy(pos);
					if (++sinceCheck >= 256) {
						sinceCheck = 0;
						if (System.nanoTime() > deadline) return false;
					}
				}
			}
			shell++;
			indexInShell = 0;
		}
		return true;
	}

	private void destroy(BlockPos.MutableBlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) return;
		destroyed++;
		if (tier.vanillaDrops()) {
			// Exactly what a vanilla explosion does to each block (drops, containers, TNT chains, updates).
			BlockPos immutable = pos.immutable();
			state.onExplosionHit(level, immutable, explosion, this::collectDrop);
		} else if (state.getBlock() instanceof TntBlock) {
			// Vaporizing, but explosives still go off in a chain.
			state.onExplosionHit(level, pos.immutable(), explosion, (stack, at) -> {});
		} else {
			// Vaporize: no drops, no per-block neighbour updates (done once for the crater's edge later).
			// Containers still spill their contents.
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), FAST_FLAGS);
		}
	}

	/** Vanilla ServerExplosion.addOrAppendStack, merging up to a full stack. */
	private void collectDrop(ItemStack stack, BlockPos pos) {
		for (int i = 0; i < dropStacks.size() && !stack.isEmpty(); i++) {
			ItemStack existing = dropStacks.get(i);
			if (ItemEntity.areMergable(existing, stack)) {
				dropStacks.set(i, ItemEntity.merge(existing, stack, existing.getMaxStackSize()));
			}
		}
		if (!stack.isEmpty()) {
			dropStacks.add(stack);
			dropPositions.add(pos);
		}
	}

	/**
	 * Vaporized blocks skipped neighbour updates; tell the blocks around the crater (water flows in,
	 * sand falls, torches pop off). Returns true when done.
	 */
	private boolean runEdgeUpdates(long deadline) {
		if (tier.vanillaDrops()) return true;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
		BlockState air = Blocks.AIR.defaultBlockState();
		int sinceCheck = 0;
		while (shell < shells.length) {
			LongArrayList list = shells[shell];
			if (list != null) {
				while (indexInShell < list.size()) {
					pos.set(list.getLong(indexInShell++));
					if (!level.getBlockState(pos).isAir()) continue;
					boolean edge = false;
					for (Direction direction : Direction.values()) {
						neighbour.setWithOffset(pos, direction);
						if (!level.getBlockState(neighbour).isAir()) {
							edge = true;
							break;
						}
					}
					if (edge) {
						BlockPos at = pos.immutable();
						air.updateNeighbourShapes(level, at, Block.UPDATE_ALL);
						level.updateNeighborsAt(at, Blocks.AIR, null);
					}
					if (++sinceCheck >= 128) {
						sinceCheck = 0;
						if (System.nanoTime() > deadline) return false;
					}
				}
			}
			shell++;
			indexInShell = 0;
		}
		return true;
	}

	private void finish() {
		for (int i = 0; i < dropStacks.size(); i++) {
			Block.popResource(level, dropPositions.get(i), dropStacks.get(i));
		}
		dropStacks.clear();
		dropPositions.clear();
		phase = Phase.DONE;
		if (tier.radius() >= 32) {
			Explosives.LOGGER.info("{} at {} destroyed {} blocks over {} ticks (scan {} ms, destroy {} ms, crater edges {} ms)",
					tier, origin.toShortString(), destroyed, ticks, scanNanos / 1_000_000, destroyNanos / 1_000_000, edgeNanos / 1_000_000);
		}
	}
}
