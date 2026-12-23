package net.season6.dragons.boss;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.arena.Trial;
import net.season6.dragons.arena.TrialCourses;
import net.season6.dragons.arena.VoidArena;
import net.season6.dragons.net.VoidPayload;

/**
 * The crystal trials of the Ender Dragon Ascendant's arena (1.19.0), owned by the dragon.
 * <p>
 * Six crystals stand on the arena's pillars ({@link VoidArena.Pillar}), one per {@link Trial}, for the whole fight; the
 * ones still standing heal the dragon ({@link #HEAL} each, every half second, while it fights). Striking one (up close:
 * shots glance off it) starts its trial; while a trial runs the dragon can't be hurt and no other crystal breaks.
 * <ul>
 * <li>Mob trials: the crystal shatters at once; the trial's mobs come out of rifts all over the island, without end,
 * until the group has slain enough of them (any killer counts, the dragon's attacks too); then the rest vanish. The
 * dragon fights on meanwhile.</li>
 * <li>The Leap and the Archer: the crystal cracks and everyone standing on the island is taken to its course out in the
 * void while the dragon waits over the island, untouchable and harmless. One player at the finish, or the group's hits on
 * the targets, wins it in time: back down to the island floor with Regeneration II for 6 s, and the crystal shatters.
 * Out of time (or nobody left): back down with a debuff (Slowness for the Leap, Weakness for the Archer) and the crystal
 * mends, to be climbed to and struck again.</li>
 * </ul>
 * Numbers scale with the players on the island when a trial starts (at most {@code Fight.MAX_SCALE}).
 */
public final class EnderTrials {
	/** Health given back by each standing crystal every half second while the dragon fights (0.3 a second, shown health). */
	public static final float HEAL = 0.15F;
	/** Mob trials: kills needed grow by this share of the base per extra player. */
	public static final float KILLS_PER_PLAYER = 0.5F;
	/**
	 * Isolated trials: the countdown before everyone is taken away, the time to finish (after arriving). The Leap's is
	 * worked out from its course (1.22.0: its par, by kind of jump, times {@link TrialCourses#PAR_SLACK}; 75 s up to 1.21.0).
	 */
	public static final int TAKE = 20, LEAP_TICKS = TrialCourses.leapSeconds() * 20, ARCHER_TICKS = 55 * 20;
	/** The Archer: targets for one player, +3 a player, at most this many; this many more lit than needed. */
	public static final int ARCHER_MAX = 22, ARCHER_SPARE = 3;
	/** The debuff after a failed run (ticks). */
	public static final int DEBUFF_TICKS = 600;
	/** After a trial, everyone back on the island keeps this much Regeneration II. */
	public static final int REGEN_TICKS = 120;
	private static final String TAG = "dragons_trial";

	/** Every target spot lit by a running Archer trial, by position (the arena slots are 4096 blocks apart). */
	private static final Map<Long, EnderTrials> TARGETS = new HashMap<>();
	/** Players on a course right now: no pearls, chorus fruit, rockets or wind charges. */
	private static final Set<UUID> AWAY = new HashSet<>();

	final Ender dragon;
	private final Map<Trial, VoidCrystal> crystals = new EnumMap<>(Trial.class);
	private final Set<Trial> broken = new HashSet<>();
	private boolean spawned;
	/** Crystals shattering, and the game tick each one bursts. */
	private final Map<VoidCrystal, Long> shattering = new LinkedHashMap<>();
	/** On the dragon's death: crystals still to set off, one after another. */
	private final List<VoidCrystal> cascade = new ArrayList<>();

	// the running trial
	private Trial active;
	private VoidCrystal crystal;
	private long startedAt;
	private int needed, done, players;
	private ServerBossEvent bar;
	private final List<Mob> mobs = new ArrayList<>();
	private long nextSpawn;
	private final Set<UUID> runners = new LinkedHashSet<>();
	private final Set<BlockPos> lit = new HashSet<>();
	private boolean away;
	private final Map<UUID, Long> told = new HashMap<>();
	/** The Leap: each runner's last checkpoint (none: back to the start). */
	private final Map<UUID, Integer> checkpoint = new HashMap<>();

	EnderTrials(Ender dragon) {
		this.dragon = dragon;
	}

	// --- queries ------------------------------------------------------------------------------------------------

	/** A trial is running: the dragon can't be hurt. */
	public boolean locked() {
		return active != null;
	}

	/** Players are out on a course: the dragon waits over the island. */
	public boolean waiting() {
		return active != null && active.isolated();
	}

	public Trial active() {
		return active;
	}

	/** Where the players out on a course are, on average (null: none there yet). The dragon's show circles them. */
	public Vec3 runnersAt(ServerLevel level) {
		if (!away) return null;
		double x = 0, y = 0, z = 0;
		int n = 0;
		for (UUID id : runners) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			if (p == null || p.level() != level) continue;
			x += p.getX();
			y += p.getY();
			z += p.getZ();
			n++;
		}
		return n == 0 ? null : new Vec3(x / n, y / n, z / n);
	}

	/** The trial's mobs that are still alive (the dragon's attacks hurt them too). */
	public List<Mob> liveMobs() {
		List<Mob> out = new ArrayList<>(mobs.size());
		for (Mob m : mobs) if (m.isAlive() && !m.isRemoved()) out.add(m);
		return out;
	}

	public int crystalsLeft() {
		return crystals.size();
	}

	// --- per tick -----------------------------------------------------------------------------------------------

	/** Every server tick while the dragon lives. */
	void tick(ServerLevel level) {
		VoidArena arena = dragon.voidArena();
		if (arena == null || dragon.fight == null) return;
		if (!spawned) spawn(level, arena);
		tickShatters(level);
		long now = level.getGameTime();
		// standing crystals feed it while it fights (not while it sleeps, waits out a trial or gathers its power)
		if (now % 10 == 0 && dragon.phase() >= 1 && !waiting() && (dragon.current == null || !dragon.current.invulnerable())) {
			int feeding = 0;
			for (VoidCrystal c : crystals.values()) if (c.state() == VoidCrystal.HEALS) feeding++;
			if (feeding > 0 && dragon.getHealth() < dragon.getMaxHealth()) dragon.heal(HEAL * feeding);
		}
		if (active != null) tickTrial(level, arena, now);
	}

	private void spawn(ServerLevel level, VoidArena arena) {
		spawned = true;
		BlockPos o = dragon.fight.origin();
		for (VoidArena.Pillar p : arena.pillars()) {
			VoidCrystal c = Dragons.VOID_CRYSTAL.create(level, EntitySpawnReason.EVENT);
			if (c == null) continue;
			Vec3 at = VoidArena.crystalPos(o, p);
			c.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			c.owner = dragon;
			c.setTrial(p.trial());
			level.addFreshEntity(c);
			crystals.put(p.trial(), c);
		}
	}

	// --- striking a crystal -----------------------------------------------------------------------------------------

	/** A crystal was hit. Starts its trial if it may. */
	boolean hit(ServerLevel level, VoidCrystal c, DamageSource src) {
		if (c.state() != VoidCrystal.HEALS) return false;
		Entity direct = src.getDirectEntity();
		if (!(direct instanceof ServerPlayer p)) {
			if (src.getEntity() instanceof ServerPlayer shooter && direct instanceof Projectile) {
				tell(shooter, Component.translatable("dragons.trial.ward").withStyle(ChatFormatting.LIGHT_PURPLE));
				level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 1.5F, 0.6F);
			}
			return false;
		}
		if (dragon.phase() == 0 || dragon.isDeadOrDying() || dragon.current != null && dragon.current.invulnerable()) {
			tell(p, Component.translatable("dragons.trial.sealed").withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (active != null) {
			tell(p, Component.translatable("dragons.trial.busy", active.title()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		start(level, c);
		return true;
	}

	/** Starts {@code c}'s trial (also {@code /dragons trial}). */
	public void start(ServerLevel level, VoidCrystal c) {
		VoidArena arena = dragon.voidArena();
		if (arena == null || active != null || c == null || c.state() != VoidCrystal.HEALS) return;
		Trial t = c.trial();
		active = t;
		crystal = c;
		startedAt = level.getGameTime();
		done = 0;
		away = false;
		lit.clear();
		runners.clear();
		mobs.clear();
		checkpoint.clear();
		List<ServerPlayer> here = island(level);
		players = Mth.clamp(here.size(), 1, net.season6.dragons.arena.Fight.MAX_SCALE);
		needed = switch (t.kind) {
			case MOBS -> Math.round(t.base * (1.0F + KILLS_PER_PLAYER * (players - 1)));
			case ARCHER -> Math.min(ARCHER_MAX, t.base + 3 * (players - 1));
			case LEAP -> 1;
		};
		bar = new ServerBossEvent(UUID.randomUUID(), t.title(), t.bar, t.isolated() ? BossEvent.BossBarOverlay.PROGRESS : BossEvent.BossBarOverlay.NOTCHED_10);
		for (ServerPlayer p : dragon.fight.online()) if (p.level() == level) bar.addPlayer(p);
		Component goal = switch (t.kind) {
			case MOBS -> Component.translatable("dragons.trial.goal.mobs", needed);
			case LEAP -> Component.translatable("dragons.trial.goal.leap", LEAP_TICKS / 20);
			case ARCHER -> Component.translatable("dragons.trial.goal.archer", needed, ARCHER_TICKS / 20);
		};
		for (ServerPlayer p : dragon.fight.online()) title(p, t.title(), goal.copy().withStyle(ChatFormatting.GRAY), 5, 50, 15);
		Component help = Component.translatable("dragons.trial.help." + t.kind.name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GRAY);
		for (ServerPlayer p : dragon.fight.online()) p.sendSystemMessage(Component.empty().append(t.title()).append(Component.literal(": ").withStyle(ChatFormatting.GRAY)).append(help));
		Vec3 at = c.position();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIAL_SPAWNER_OMINOUS_ACTIVATE, SoundSource.HOSTILE, 4.0F, 0.8F);
		Dragons.LOG.info("Dragons: trial {} started in slot {} ({} player(s), needs {})", t.id, dragon.fight.slot(), players, needed);
		if (t.kind == Trial.Kind.LEAP) Dragons.LOG.info("Dragons: the Leap: {} jumps, {} checkpoints, par {} s, {} s on the clock", TrialCourses.leapJumps(),
				TrialCourses.checkpoints(), String.format(java.util.Locale.ROOT, "%.1f", TrialCourses.leapPar()), LEAP_TICKS / 20);
		if (t.isolated()) {
			c.setState(VoidCrystal.CRACKED);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 3.0F, 0.5F);
			dragon.p(level, new DustParticleOptions(t.rgb, 2.0F), at.add(0, 1, 0), 30, 0.8, 0.2);
			for (ServerPlayer p : here) runners.add(p.getUUID());
			dragon.clearHazards();
			dragon.beginTrialWait(level);
		} else {
			beginShatter(level, c);
			nextSpawn = startedAt + VoidCrystal.SHATTER_TICKS + 10;
		}
		updateBar(level.getGameTime());
	}

	// --- running ------------------------------------------------------------------------------------------------

	private void tickTrial(ServerLevel level, VoidArena arena, long now) {
		long t = now - startedAt;
		if (t % 20 == 0 && bar != null) {
			for (ServerPlayer p : dragon.fight.online()) if (p.level() == level && !bar.getPlayers().contains(p)) bar.addPlayer(p);
			for (ServerPlayer p : new ArrayList<>(bar.getPlayers())) if (p.level() != level || p.isRemoved()) bar.removePlayer(p);
		}
		switch (active.kind) {
			case MOBS -> tickMobs(level, arena, now);
			case LEAP, ARCHER -> tickAway(level, now, t);
		}
		if (active != null) updateBar(now);
	}

	private void tickMobs(ServerLevel level, VoidArena arena, long now) {
		Vec3 h = dragon.home();
		double floor = dragon.floorY();
		for (Iterator<Mob> it = mobs.iterator(); it.hasNext(); ) {
			Mob m = it.next();
			if (m.isDeadOrDying() || m.isRemoved() && m.getRemovalReason() == Entity.RemovalReason.KILLED) {
				it.remove();
				done++;
				continue;
			}
			if (m.isRemoved()) {
				it.remove();
				continue;
			}
			// fallen into the void (a tear, the edge): counted, gone
			if (m.getY() < floor - 6) {
				it.remove();
				m.discard();
				done++;
				continue;
			}
			// flown out over the void (blazes): back onto the island
			double dx = m.getX() - h.x, dz = m.getZ() - h.z;
			if (dx * dx + dz * dz > (VoidArena.R + 3) * (VoidArena.R + 3)) {
				Vec3 s = spot(level, arena);
				if (s != null) m.teleportTo(s.x, s.y, s.z);
			}
			if ((now + m.getId()) % 20 == 0) aim(level, m);
		}
		if (done >= needed) {
			win(level);
			return;
		}
		int cap = 4 + 2 * players;
		if (now >= nextSpawn && mobs.size() < cap) {
			int wave = mobs.isEmpty() ? Math.min(cap, 2 + players) : 1;
			for (int i = 0; i < wave; i++) spawnMob(level, arena);
			nextSpawn = now + Math.max(12, 30 - 4 * (players - 1));
		}
	}

	/** Sends a trial mob after the nearest player standing on the island (not a downed one). */
	private void aim(ServerLevel level, Mob m) {
		LivingEntity cur = m.getTarget();
		List<ServerPlayer> here = island(level);
		if (cur instanceof ServerPlayer p && here.contains(p)) return;
		ServerPlayer best = null;
		double bd = Double.MAX_VALUE;
		for (ServerPlayer p : here) {
			if (p.isCreative()) continue;
			double d = p.distanceToSqr(m);
			if (d < bd) {
				bd = d;
				best = p;
			}
		}
		m.setTarget(best);
	}

	private void spawnMob(ServerLevel level, VoidArena arena) {
		Vec3 s = spot(level, arena);
		if (s == null) return;
		Trial.Spawn pick = pick(level);
		Entity e = pick.type().create(level, EntitySpawnReason.EVENT);
		if (!(e instanceof Mob m)) {
			if (e != null) e.discard();
			return;
		}
		m.snapTo(s.x, s.y, s.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		SpawnGroupData data = m instanceof Zombie ? new Zombie.ZombieGroupData(pick.baby(), false) : null;
		m.finalizeSpawn(level, level.getCurrentDifficultyAt(m.blockPosition()), EntitySpawnReason.EVENT, data);
		if (pick.baby() && m instanceof Zombie z) z.setBaby(true);
		m.setPersistenceRequired();
		AttributeInstance follow = m.getAttribute(Attributes.FOLLOW_RANGE);
		if (follow != null) follow.setBaseValue(Math.max(follow.getBaseValue(), 48.0));
		m.addTag(TAG);
		level.addFreshEntity(m);
		mobs.add(m);
		aim(level, m);
		float yaw = level.getRandom().nextFloat() * 360.0F;
		dragon.fx(level, new VoidPayload(VoidPayload.RIFT, s.x, s.y, s.z, 3.2F, yaw, 0.0F, 18, level.getRandom().nextInt()));
		dragon.p(level, new DustParticleOptions(active.rgb, 1.6F), s.add(0, 1, 0), 12, 0.5, 0.05);
		level.playSound(null, s.x, s.y, s.z, SoundEvents.TRIAL_SPAWNER_SPAWN_MOB, SoundSource.HOSTILE, 2.0F, 0.8F);
	}

	private Trial.Spawn pick(ServerLevel level) {
		int total = 0;
		for (Trial.Spawn s : active.spawns) total += s.weight();
		int r = level.getRandom().nextInt(Math.max(1, total));
		for (Trial.Spawn s : active.spawns) {
			r -= s.weight();
			if (r < 0) return s;
		}
		return active.spawns[0];
	}

	/** A free spot on the floor, away from the pillars and from every player. */
	private Vec3 spot(ServerLevel level, VoidArena arena) {
		Vec3 h = dragon.home();
		double floor = dragon.floorY();
		List<ServerPlayer> here = island(level);
		for (int i = 0; i < 30; i++) {
			double a = level.getRandom().nextDouble() * Mth.TWO_PI, r = 6 + level.getRandom().nextDouble() * 28;
			double x = h.x + Math.cos(a) * r, z = h.z + Math.sin(a) * r;
			if (arena.nearPillar(x - (h.x - 0.5), z - (h.z - 0.5), 1.5)) continue;
			boolean clear = true;
			for (ServerPlayer p : here) if (p.distanceToSqr(x, floor, z) < (i < 20 ? 81 : 36)) clear = false;
			if (!clear) continue;
			BlockPos f = BlockPos.containing(x, floor - 1, z);
			if (level.getBlockState(f).isAir() || !level.getBlockState(f.above()).isAir() || !level.getBlockState(f.above(2)).isAir()) continue;
			return new Vec3(f.getX() + 0.5, floor, f.getZ() + 0.5);
		}
		return null;
	}

	/** The Leap and the Archer: away on the course. */
	private void tickAway(ServerLevel level, long now, long t) {
		BlockPos o = dragon.fight.origin();
		// drop runners who left the fight or the arena
		List<ServerPlayer> here = new ArrayList<>();
		for (Iterator<UUID> it = runners.iterator(); it.hasNext(); ) {
			UUID id = it.next();
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			if (p == null || p.level() != level || !dragon.fight.standing().contains(p)) {
				it.remove();
				AWAY.remove(id);
				continue;
			}
			here.add(p);
		}
		if (here.isEmpty()) {
			fail(level, false);
			return;
		}
		if (!away) {
			if (t % 4 == 0) for (ServerPlayer p : here) dragon.p(level, new DustParticleOptions(active.rgb, 1.2F), p.position().add(0, 1, 0), 6, 0.5, 0.05);
			if (t < TAKE) return;
			away = true;
			if (active.kind == Trial.Kind.ARCHER) {
				for (BlockPos p : TrialCourses.lightTargets(level, o, Math.min(TrialCourses.SPOTS, needed + ARCHER_SPARE), level.getRandom())) {
					lit.add(p);
					TARGETS.put(p.asLong(), this);
				}
				for (ServerPlayer p : here) giveBow(level, p);
			}
			int i = 0;
			for (ServerPlayer p : here) {
				AWAY.add(p.getUUID());
				send(level, p, startSpot(o, i++));
			}
			return;
		}
		BlockPos start = active.kind == Trial.Kind.LEAP ? TrialCourses.leapStart(o) : TrialCourses.archerDeck(o);
		boolean leap = active.kind == Trial.Kind.LEAP;
		if (leap) TrialCourses.tickLeap(level, o, t - TAKE, here);
		int i = 0;
		for (ServerPlayer p : here) {
			if (p.isFallFlying()) p.stopFallFlying();
			int cp = checkpoint.getOrDefault(p.getUUID(), -1);
			if (leap) {
				int at = TrialCourses.checkpointAt(o, p.position());
				if (at > cp) {
					cp = at;
					checkpoint.put(p.getUUID(), at);
					p.sendOverlayMessage(Component.translatable("dragons.trial.checkpoint", at + 1, TrialCourses.checkpoints()).withColor(active.rgb));
					level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 2.0F, 1.2F);
					dragon.p(level, new DustParticleOptions(active.rgb, 1.6F), p.position().add(0, 0.3, 0), 24, 0.8, 0.05);
				}
			}
			if (leap ? TrialCourses.fallenLeap(o, cp, p.position()) : TrialCourses.fallen(start, p.position())) {
				if (leap && cp >= 0) send(level, p, TrialCourses.checkpointSpot(o, cp, i), TrialCourses.checkpointYaw(cp));
				else send(level, p, startSpot(o, i));
				p.sendOverlayMessage(Component.translatable(leap && cp >= 0 ? "dragons.trial.fell.checkpoint" : "dragons.trial.fell").withStyle(ChatFormatting.GRAY));
			} else if (leap && TrialCourses.atFinish(o, p.position())) {
				win(level);
				return;
			}
			i++;
		}
		if (now - startedAt - TAKE > limit()) fail(level, true);
	}

	private int limit() {
		return active.kind == Trial.Kind.LEAP ? LEAP_TICKS : ARCHER_TICKS;
	}

	/** Where the i-th runner arrives: spread over the start pad or the deck, facing out over the course (north). */
	private Vec3 startSpot(BlockPos o, int i) {
		BlockPos s = active.kind == Trial.Kind.LEAP ? TrialCourses.leapStart(o) : TrialCourses.archerDeck(o);
		int[][] offs = active.kind == Trial.Kind.LEAP ? new int[][] { { 0, 0 }, { -1, 1 }, { 1, 1 }, { -1, -1 }, { 1, -1 } }
				: new int[][] { { 0, 0 }, { -2, 0 }, { 2, 0 }, { -2, 1 }, { 2, 1 } };
		int[] d = offs[Math.floorMod(i, offs.length)];
		return new Vec3(s.getX() + 0.5 + d[0], s.getY(), s.getZ() + 0.5 + d[1]);
	}

	private void send(ServerLevel level, ServerPlayer p, Vec3 at) {
		send(level, p, at, 180.0F);
	}

	private void send(ServerLevel level, ServerPlayer p, Vec3 at, float yaw) {
		dragon.p(level, Dragons.VOID_PUFF, p.position().add(0, 1, 0), 8, 0.4, 0.04);
		p.stopRiding();
		p.teleport(new TeleportTransition(level, at, Vec3.ZERO, yaw, 0.0F, TeleportTransition.DO_NOTHING));
		p.fallDistance = 0;
		p.setDeltaMovement(Vec3.ZERO);
		dragon.p(level, Dragons.VOID_PUFF, at.add(0, 1, 0), 8, 0.4, 0.04);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/**
	 * An arrow (or any shot) hit a target block: one of ours, lit, counts. Called by {@code mixin.TargetBlockMixin}, which
	 * skips vanilla's own handling when this returns true (it would set the target block back, powered, over the dark one).
	 */
	public static boolean onTargetHit(ServerLevel level, BlockPos pos, Projectile shot) {
		if (DragonKind.byArena(level.dimension()) != DragonKind.ENDER) return false;
		EnderTrials t = TARGETS.get(pos.asLong());
		if (t == null || t.active != Trial.ARCHER || !t.lit.remove(pos)) return false;
		TARGETS.remove(pos.asLong());
		level.setBlock(pos, TrialCourses.DARK, Block.UPDATE_CLIENTS);
		Vec3 c = Vec3.atCenterOf(pos);
		t.dragon.p(level, new DustParticleOptions(Trial.ARCHER.rgb, 2.0F), c, 24, 0.5, 0.2);
		t.dragon.p(level, ParticleTypes.END_ROD, c, 10, 0.3, 0.15);
		t.done++;
		float pitch = 0.6F + 1.2F * Math.min(1.0F, t.done / (float) Math.max(1, t.needed));
		level.playSound(null, c.x, c.y, c.z, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 2.0F, pitch);
		if (shot.getOwner() instanceof ServerPlayer p) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARROW_HIT_PLAYER, SoundSource.PLAYERS, 0.8F, pitch);
		if (shot instanceof AbstractArrow) shot.discard();
		if (t.done >= t.needed) t.win(level);
		else t.updateBar(level.getGameTime());
		return true;
	}

	// --- ending ---------------------------------------------------------------------------------------------------

	private void win(ServerLevel level) {
		Trial t = active;
		VoidCrystal c = crystal;
		List<ServerPlayer> rewarded = t.isolated() ? bringBack(level) : island(level);
		for (ServerPlayer p : rewarded) {
			p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, REGEN_TICKS, 1));
			title(p, Component.translatable("dragons.trial.won").withColor(t.rgb), Component.translatable("dragons.trial.won.sub").withStyle(ChatFormatting.GRAY), 5, 40, 15);
		}
		for (ServerPlayer p : dragon.fight.online()) if (!rewarded.contains(p))
			title(p, Component.translatable("dragons.trial.won").withColor(t.rgb), Component.translatable("dragons.trial.won.sub").withStyle(ChatFormatting.GRAY), 5, 40, 15);
		clearMobs(level, true);
		Dragons.LOG.info("Dragons: trial {} won in slot {} after {} s", t.id, dragon.fight.slot(), (level.getGameTime() - startedAt) / 20);
		finish(level);
		if (t.isolated() && c != null && !c.isRemoved()) beginShatter(level, c);
	}

	/** Failed (out of time), or nobody left in it ({@code told} false: silently). */
	private void fail(ServerLevel level, boolean told) {
		Trial t = active;
		List<ServerPlayer> back = bringBack(level);
		for (ServerPlayer p : back) {
			p.addEffect(new MobEffectInstance(t.kind == Trial.Kind.LEAP ? MobEffects.SLOWNESS : MobEffects.WEAKNESS, DEBUFF_TICKS, 0));
		}
		if (told) for (ServerPlayer p : dragon.fight.online())
			title(p, Component.translatable("dragons.trial.failed").withStyle(ChatFormatting.DARK_RED), Component.translatable("dragons.trial.failed.sub").withStyle(ChatFormatting.GRAY), 5, 50, 15);
		if (told) for (ServerPlayer p : dragon.fight.online()) p.sendSystemMessage(Component.translatable("dragons.trial.help.failed").withStyle(ChatFormatting.GRAY));
		if (crystal != null && !crystal.isRemoved()) {
			crystal.setState(VoidCrystal.HEALS);
			Vec3 at = crystal.position();
			level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 3.0F, 1.2F);
			dragon.p(level, new DustParticleOptions(t.rgb, 1.6F), at.add(0, 1, 0), 30, 1.0, 0.05);
		}
		Dragons.LOG.info("Dragons: trial {} failed in slot {}", t.id, dragon.fight.slot());
		finish(level);
	}

	/** Everyone out on the course back onto the island floor, wherever there's room. */
	private List<ServerPlayer> bringBack(ServerLevel level) {
		List<ServerPlayer> back = new ArrayList<>();
		for (UUID id : runners) {
			AWAY.remove(id);
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			if (p == null || p.level() != level) continue;
			stripBow(p);
			if (away) {
				Vec3 at = dragon.safeSpot(level);
				p.teleport(new TeleportTransition(level, at, Vec3.ZERO, p.getYRot(), 0.0F, TeleportTransition.DO_NOTHING));
				p.fallDistance = 0;
				p.setDeltaMovement(Vec3.ZERO);
				dragon.p(level, Dragons.VOID_PUFF, at.add(0, 1, 0), 10, 0.5, 0.05);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 1.1F);
			}
			back.add(p);
		}
		runners.clear();
		return back;
	}

	private void finish(ServerLevel level) {
		if (active != null && active.kind == Trial.Kind.LEAP && dragon.fight != null) TrialCourses.resetLeap(level, dragon.fight.origin());
		checkpoint.clear();
		for (BlockPos p : lit) TARGETS.remove(p.asLong());
		lit.clear();
		if (active != null && active.kind == Trial.Kind.ARCHER && dragon.fight != null) {
			TrialCourses.darkenTargets(level, dragon.fight.origin());
			clearCourse(level);
		}
		if (bar != null) bar.removeAllPlayers();
		bar = null;
		active = null;
		crystal = null;
		away = false;
	}

	private void clearMobs(ServerLevel level, boolean puff) {
		for (Mob m : mobs) {
			if (m.isRemoved()) continue;
			if (puff) {
				dragon.p(level, Dragons.VOID_PUFF, m.position().add(0, m.getBbHeight() * 0.5, 0), 8, 0.4, 0.05);
				dragon.p(level, ParticleTypes.POOF, m.position().add(0, m.getBbHeight() * 0.5, 0), 6, 0.3, 0.02);
			}
			m.discard();
		}
		mobs.clear();
	}

	/** Arrows and dropped trial bows left on the courses. */
	private void clearCourse(ServerLevel level) {
		AABB box = TrialCourses.area(dragon.fight.origin());
		for (Entity e : level.getEntitiesOfClass(Entity.class, box, e -> e instanceof AbstractArrow || e instanceof ItemEntity)) e.discard();
	}

	private void updateBar(long now) {
		if (bar == null || active == null) return;
		switch (active.kind) {
			case MOBS -> {
				bar.setName(Component.translatable("dragons.trial.bar.mobs", active.title(), Math.min(done, needed), needed));
				bar.setProgress(Mth.clamp(done / (float) needed, 0.0F, 1.0F));
			}
			case LEAP, ARCHER -> {
				long left = away ? limit() - (now - startedAt - TAKE) : limit();
				int s = (int) Math.max(0, (left + 19) / 20);
				Component time = Component.literal(String.format("%d:%02d", s / 60, s % 60));
				bar.setName(active.kind == Trial.Kind.LEAP ? Component.translatable("dragons.trial.bar.leap", active.title(), time)
						: Component.translatable("dragons.trial.bar.archer", active.title(), done, needed, time));
				bar.setProgress(Mth.clamp(left / (float) limit(), 0.0F, 1.0F));
			}
		}
	}

	// --- the trial bow ----------------------------------------------------------------------------------------------

	private void giveBow(ServerLevel level, ServerPlayer p) {
		ItemStack bow = new ItemStack(Items.BOW);
		Holder<Enchantment> inf = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.INFINITY);
		bow.enchant(inf, 1);
		mark(bow);
		bow.set(DataComponents.CUSTOM_NAME, Component.translatable("dragons.trial.bow").withColor(Trial.ARCHER.rgb));
		ItemStack arrow = new ItemStack(Items.ARROW);
		mark(arrow);
		if (!p.getInventory().add(bow) || !p.getInventory().add(arrow)) {
			stripBow(p);
			p.sendSystemMessage(Component.translatable("dragons.trial.no_bow").withStyle(ChatFormatting.GRAY));
		}
	}

	private static void mark(ItemStack s) {
		CompoundTag tag = new CompoundTag();
		tag.putBoolean(TAG, true);
		s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
	}

	private static boolean marked(ItemStack s) {
		CustomData d = s.get(DataComponents.CUSTOM_DATA);
		return d != null && d.copyTag().getBooleanOr(TAG, false);
	}

	/** Takes the trial bow and arrow back (inventory, the cursor). */
	private static void stripBow(ServerPlayer p) {
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) if (marked(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
		if (marked(p.containerMenu.getCarried())) p.containerMenu.setCarried(ItemStack.EMPTY);
	}

	/** Out on a course: no pearls, chorus fruit, rockets or wind charges (Fabric {@code UseItemCallback}). */
	public static boolean blocksItem(Player p, ItemStack s) {
		if (!AWAY.contains(p.getUUID()) || p.isCreative()) return false;
		return s.is(Items.ENDER_PEARL) || s.is(Items.CHORUS_FRUIT) || s.is(Items.FIREWORK_ROCKET) || s.is(Items.WIND_CHARGE);
	}

	// --- shattering ---------------------------------------------------------------------------------------------------

	private void beginShatter(ServerLevel level, VoidCrystal c) {
		if (c.state() == VoidCrystal.SHATTERING || shattering.containsKey(c)) return;
		c.setState(VoidCrystal.SHATTERING);
		shattering.put(c, level.getGameTime() + VoidCrystal.SHATTER_TICKS);
		Vec3 at = c.position();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 4.0F, 0.6F);
	}

	private void tickShatters(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Map.Entry<VoidCrystal, Long>> it = shattering.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<VoidCrystal, Long> e = it.next();
			VoidCrystal c = e.getKey();
			long left = e.getValue() - now;
			Vec3 at = c.position().add(0, 1.2, 0);
			int rgb = c.trial().rgb;
			if (left > 0) {
				// light drawn into it, chimes rising
				for (int i = 0; i < 3; i++) {
					Vec3 d = new Vec3(level.getRandom().nextGaussian(), level.getRandom().nextGaussian() * 0.6, level.getRandom().nextGaussian()).normalize().scale(3.5);
					dragon.pv(level, Dragons.VOID_MOTE, at.add(d), d.scale(-0.12));
				}
				dragon.p(level, new DustParticleOptions(rgb, 1.4F), at, 2, 0.6, 0.0);
				if (left % 4 == 0)
					level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 3.0F, 1.8F - left * 0.05F);
				continue;
			}
			it.remove();
			burst(level, c);
		}
		if (!cascade.isEmpty() && now % 12 == 0) {
			VoidCrystal c = cascade.remove(0);
			if (!c.isRemoved()) beginShatter(level, c);
		}
	}

	/** The burst: a pillar of the trial's colour into the sky, a ring, an arc of light into the dragon; its bands go dark. */
	private void burst(ServerLevel level, VoidCrystal c) {
		Trial t = c.trial();
		Vec3 at = c.position().add(0, 1.2, 0);
		Vec3 chest = dragon.isRemoved() ? at.add(0, -10, 0) : dragon.position().add(0, 3.4, 0);
		Vec3 off = chest.subtract(at);
		dragon.fx(level, new VoidPayload(VoidPayload.SHATTER, at.x, at.y, at.z, (float) off.x, (float) off.y, (float) off.z, 50, t.rgb));
		dragon.p(level, new DustParticleOptions(t.rgb, 3.0F), at, 60, 1.4, 0.4);
		dragon.p(level, ParticleTypes.END_ROD, at, 30, 0.6, 0.35);
		dragon.p(level, ParticleTypes.EXPLOSION, at, 3, 0.8, 0.0);
		dragon.radial(level, Dragons.VOID_STAR, at, 24, 0.9, 0.3);
		sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 4.0F, 0.8F);
		sound(level, at, SoundEvents.GLASS_BREAK, 4.0F, 0.5F);
		sound(level, at, Dragons.ENDER_COLLAPSE, 5.0F, 1.3F);
		if (!dragon.isRemoved() && !dragon.isDeadOrDying()) dragon.sound(level, Dragons.ENDER_HURT, 5.0F, 0.7F);
		VoidArena arena = dragon.voidArena();
		if (arena != null && dragon.fight != null) {
			BlockState dead = Blocks.CONCRETE.pick(DyeColor.GRAY).defaultBlockState();
			for (BlockPos p : arena.bands(dragon.fight.origin(), arena.pillar(t))) level.setBlock(p, dead, Block.UPDATE_CLIENTS);
		}
		c.discard();
		crystals.remove(t);
		broken.add(t);
		if (!dragon.isDeadOrDying() && dragon.fight != null) {
			Component msg = Component.translatable("dragons.trial.shattered", t.title(), crystals.size()).withStyle(ChatFormatting.GRAY);
			for (ServerPlayer p : dragon.fight.online()) p.sendSystemMessage(msg);
		}
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.HOSTILE, volume, pitch);
	}

	// --- the dragon's death and removal ---------------------------------------------------------------------------------

	/** It dies: whatever trial runs ends, and the crystals still standing shatter one after another. */
	void onDeath(ServerLevel level) {
		if (active != null) {
			if (active.isolated()) bringBack(level);
			clearMobs(level, true);
			finish(level);
		}
		for (VoidCrystal c : crystals.values()) if (c.state() != VoidCrystal.SHATTERING) cascade.add(c);
	}

	void deathTick(ServerLevel level) {
		tickShatters(level);
	}

	/** It is gone (killed, a wipe, the fight ended): crystals, mobs, the bar, bows and targets cleared away. */
	void remove(ServerLevel level) {
		if (active != null && active.isolated()) bringBack(level);
		clearMobs(level, false);
		if (active != null) finish(level);
		for (VoidCrystal c : crystals.values()) c.discard();
		for (VoidCrystal c : shattering.keySet()) c.discard();
		crystals.clear();
		shattering.clear();
		cascade.clear();
	}

	// --- ops ----------------------------------------------------------------------------------------------------------

	/** {@code /dragons trial <trial>}: starts that crystal's trial now, if it still stands. */
	public boolean forceStart(ServerLevel level, Trial t) {
		VoidCrystal c = crystals.get(t);
		if (c == null || active != null || c.state() != VoidCrystal.HEALS) return false;
		start(level, c);
		return active == t;
	}

	/** {@code /dragons trial win|fail}. */
	public boolean forceEnd(ServerLevel level, boolean won) {
		if (active == null) return false;
		if (won) win(level);
		else fail(level, true);
		return true;
	}

	// --- helpers ---------------------------------------------------------------------------------------------------

	/** The fight's players standing on the island (not out on a course). */
	private List<ServerPlayer> island(ServerLevel level) {
		List<ServerPlayer> out = new ArrayList<>();
		if (dragon.fight == null) return out;
		Vec3 h = dragon.home();
		for (ServerPlayer p : dragon.fight.standing()) {
			double dx = p.getX() - h.x, dz = p.getZ() - h.z;
			if (dx * dx + dz * dz < Ender.ISLAND_R * Ender.ISLAND_R) out.add(p);
		}
		return out;
	}

	/** Rate-limited chat line (once every 2 s per player). */
	private void tell(ServerPlayer p, Component msg) {
		long now = p.level().getGameTime();
		Long last = told.get(p.getUUID());
		if (last != null && now - last < 40) return;
		told.put(p.getUUID(), now);
		p.sendOverlayMessage(msg);
	}

	/** Hitting the dragon during a trial. */
	void shielded(ServerLevel level, DamageSource src) {
		if (!(src.getEntity() instanceof ServerPlayer p)) return;
		long now = level.getGameTime();
		Long last = told.get(p.getUUID());
		if (last == null || now - last >= 40) {
			told.put(p.getUUID(), now);
			p.sendOverlayMessage(Component.translatable("dragons.trial.shielded", active.title()).withStyle(ChatFormatting.LIGHT_PURPLE));
			level.playSound(null, dragon.getX(), dragon.getY() + 2, dragon.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.HOSTILE, 2.0F, 0.6F);
		}
	}

	private static void title(ServerPlayer p, Component title, Component sub, int in, int stay, int out) {
		p.connection.send(new ClientboundSetTitlesAnimationPacket(in, stay, out));
		p.connection.send(new ClientboundSetSubtitleTextPacket(net.season6.dragons.Banner.mark(sub)));
		p.connection.send(new ClientboundSetTitleTextPacket(net.season6.dragons.Banner.mark(title)));
	}
}
