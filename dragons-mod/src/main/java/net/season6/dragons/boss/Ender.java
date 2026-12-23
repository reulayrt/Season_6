package net.season6.dragons.boss;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.arena.TrialCourses;
import net.season6.dragons.arena.VoidArena;
import net.season6.dragons.net.VoidPayload;

/**
 * The Ender Dragon Ascendant, Devourer of Stars (1.17.0): the Ender Dragon's super form, fought in its own arena (an
 * island adrift in the void) by players who have beaten the three elemental dragons. Its weapon is the void itself.
 * <p>
 * Phase 1: bite, claw, tail, a sweeping void breath that leaves pools of void on the floor (they slow and hurt), the
 * rift step (sinks into a tear in the air, gone, and bursts out of another behind its target), singularities (a black
 * hole opens on a player: it drags everyone toward it, its heart hurts, and it collapses with a blast), starfall (stars
 * fall on marked spots). Air: a strafing pass with the breath aimed down, a sky dive that ends in a short singularity
 * round the crater, comets spat from a hover. Every ~25 s (phase 2 ~19 s) the eclipse ({@link EclipseStart}): it climbs
 * over the middle and opens a great singularity under itself that pulls the whole island in while stars fall on its
 * edge, then dives. At half health the collapse ({@link PhaseChange}): it rises, draws the arena's light into a hole at
 * its chest while the rim of the island tears away into the void, then the hole bursts. Phase 2 adds the double bite,
 * three rift steps in a row, two singularities at once, the floor torn open in lines (void tears: fall in and the void
 * spits you back out, hurt), and stars falling on their own.
 * <p>
 * The pull of a singularity is applied by each client to its own player ({@code client.VoidFx}, players move
 * themselves); the server deals the damage. Void tears are real holes through the island, closed again when their time
 * is up (and all of them when the dragon dies or is removed; the arena is rebuilt for every fight anyway).
 */
public class Ender extends DragonBoss {
	public static final int WAKE = 1, BITE = 2, BITE2 = 3, TAIL = 4, CLAW = 5, BREATH = 6, RIFT = 7, SINGULARITY = 8, STARFALL = 9,
			PHASE = 10, STRAFE = 11, DIVE = 12, COMETS = 13, TEAR = 14, SOAR = 15, ECLIPSE = 16;
	private static final String[] ANIMS = new String[64];
	static {
		ANIMS[WAKE] = "wake"; ANIMS[BITE] = "bite"; ANIMS[BITE2] = "bite2"; ANIMS[TAIL] = "tail"; ANIMS[CLAW] = "claw";
		ANIMS[BREATH] = "breath"; ANIMS[RIFT] = "rift"; ANIMS[SINGULARITY] = "call"; ANIMS[STARFALL] = "call"; ANIMS[PHASE] = "phase";
		ANIMS[STRAFE] = "strafe"; ANIMS[DIVE] = "dive"; ANIMS[COMETS] = "comets"; ANIMS[TEAR] = "stomp"; ANIMS[SOAR] = "soar";
		ANIMS[ECLIPSE] = "eclipse"; ANIMS[ACTION_DEATH] = "death";
	}

	public static String animation(int action) {
		return action >= 0 && action < ANIMS.length ? ANIMS[action] : null;
	}

	/** The model is drawn 1.15 times Mythrax's size (same skeleton): every point on the body scales with it. */
	public static final float SIZE = 1.15F;
	/** Health multiplier ({@link #healthMult}): the hardest of the four (Glacius 2, Mythrax 2.2, Vorgrath 2.5 with fewer threats). */
	public static final float HEALTH_MULT = 2.4F;
	/** Ticks of ground fighting between two eclipses (phase 1 / 2), and from waking to the first. */
	private static final int ECLIPSE_GAP = 480, ECLIPSE_GAP_2 = 360, FIRST_ECLIPSE = 500;
	/** Stars: ticks of warning (marked), the last {@link #LOCK_TICKS} locked; a star from the sky falls for {@link #STAR_FALL}. */
	private static final int STAR_WARN = 24, LOCK_TICKS = 8, STAR_FALL = 14;
	/** Rift step: gone from {@link #SINK} until it bursts out at {@link #OUT}; the bite snaps at {@link #SNAP}. */
	public static final int SINK = 12, OUT = 30, SNAP = 34, RIFT_TICKS = 54, RIFT_STEP = 40;
	/** Breath beam: mouth (forward, up) in the breath pose, pitch down, reach. */
	public static final float MOUTH_FWD = 6.87F * SIZE, MOUTH_UP = 3.0F * SIZE, BEAM_PITCH = 12.0F;
	public static final double BEAM_MAX = 26.0;
	/**
	 * The collapse (phase change, on Vorgrath's phase timings): risen and roaring by {@link #SUMMON}; the hole at its chest
	 * from {@link #CHANNEL_START} drinks the light; the rim tears away at {@link #TEARS}; the hush from {@link #CHANNEL_END};
	 * the burst at {@link #BURST} (phase 2 from here); dives at {@link #DIVE_AT}, crashes down at {@link #CRASH}.
	 */
	public static final int SUMMON = 33, CHANNEL_START = 40, CHANNEL_END = 150, BURST = 164, DIVE_AT = 200, CRASH = 216, PHASE_TICKS = 250;
	private static final int[] TEARS = { 60, 85, 110 };
	/** Players below the floor by this much (fallen through a void tear) are thrown back onto the island, hurt. */
	private static final double VOID_FALL = 5.0;
	/** Players further than this (horizontally) from the middle are off the island (out on a trial course): left alone. */
	public static final double ISLAND_R = VoidArena.R + 12;
	private static final float VOID_FALL_DAMAGE = 6.0F;

	private static final ParticleOptions WARN = Dragons.VOID_MARK, WARN_LOCKED = Dragons.VOID_MARK_LOCKED;
	private static final ParticleOptions FLASH = ColorParticleOption.create(ParticleTypes.FLASH, 0xFFB98CFF);
	private static final BlockParticleOption STONE_BITS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.END_STONE_BRICKS.defaultBlockState());
	private static final BlockParticleOption OBSIDIAN_BITS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OBSIDIAN.defaultBlockState());

	/** Client effects (the pull of its singularities, the breath's hum, the light drawn in), set by the client entrypoint. */
	public static Consumer<Ender> clientFx = e -> {};

	/** Gone through a portal or into a rift (1.22.0): not drawn, nothing touches it. */
	public static final EntityDataAccessor<Boolean> CLOAKED = SynchedEntityData.defineId(Ender.class, EntityDataSerializers.BOOLEAN);
	/**
	 * Pillars (1.22.0): how far from a pillar's middle its body keeps on the ground (ramp 4.5 + half its width 2.2 + room)
	 * and in the air (wings); stuck: moved less than {@link #STUCK_MOVE} blocks in {@link #STUCK_TICKS} while walking.
	 */
	public static final double KEEP_GROUND = 7.9, KEEP_AIR = 9.5, STUCK_MOVE = 0.8;
	private static final int STUCK_TICKS = 40;

	private final List<Move> phase1 = new ArrayList<>(), phase2 = new ArrayList<>();
	private final Move wake = new Wake(), phaseChange = new PhaseChange();
	private final Wormhole wormhole = new Wormhole();
	private final Coil coil = new Coil();
	private final Move eclipse = new EclipseStart(), hold = new EclipseHold(), plunge = new Dive("plunge", 16, true);
	private final TrialWait trialWait = new TrialWait();
	/** The crystal trials of its arena (1.19.0). */
	final EnderTrials trials = new EnderTrials(this);
	private int eclipseAt = Integer.MAX_VALUE;
	private long nextStar;
	/** Sunk into a rift or gone through a portal: nothing can touch it. */
	private boolean cloaked;
	/** The pillars of its arena (middle, top), worked out once. */
	private record Col(double x, double z, double top) {}
	private List<Col> cols;
	/** Walking round a pillar this tick ({@link #approachPoint}). */
	private boolean detouring;
	private Vec3 stuckFrom;
	private int stuckCheck;
	private boolean stuck;

	/** Moves during which it is gone (inside the void). */
	interface Cloaking {
		boolean gone(int t);
	}

	/** A star falling on a marked spot, from the sky ({@code from} null) or spat from its mouth (a comet). */
	private static final class Star {
		final Vec3 at, from;
		final long hitAt;
		final float damage;
		final double r;
		boolean sent;
		Star(Vec3 at, Vec3 from, long hitAt, float damage, double r) { this.at = at; this.from = from; this.hitAt = hitAt; this.damage = damage; this.r = r; }
	}
	/** A singularity: its heart hurts every half second; at its end it collapses (unless {@code quiet}). */
	private record Hole(Vec3 at, long endAt, double coreR, float coreDamage, double collapseR, float collapseDamage, boolean quiet) {}
	/** A pool of void on the floor (the breath): slows and hurts whoever stands in it. */
	private record Patch(Vec3 at, double r, long endAt) {}
	/** Floor columns torn open into the void from {@code openAt} until {@code closeAt} (Long.MAX_VALUE: until the arena closes). */
	private static final class Tear {
		final List<BlockPos> columns;
		final long openAt, closeAt;
		final List<BlockPos> removed = new ArrayList<>();
		boolean open;
		Tear(List<BlockPos> columns, long openAt, long closeAt) { this.columns = columns; this.openAt = openAt; this.closeAt = closeAt; }
	}

	private final List<Star> stars = new ArrayList<>();
	private final List<Hole> holes = new ArrayList<>();
	private final List<Patch> patches = new ArrayList<>();
	private final List<Tear> tears = new ArrayList<>();

	public Ender(EntityType<? extends DragonBoss> type, Level level) {
		super(type, level);
		Move bite = new Bite(false), claw = new Claw(), tail = new Tail(), breath = new Breath(), rift = new Rift(false), sing = new Singularity(),
				starfall = new Starfall(), strafe = new Strafe(), dive = new Dive(), comets = new Comets(), barrage = new PortalBarrage();
		phase1.addAll(List.of(bite, claw, tail, breath, rift, sing, starfall, strafe, dive, comets, wormhole, coil, new PortalRun(2), barrage));
		phase2.addAll(List.of(new Bite(true), claw, tail, breath, new Rift(true), sing, starfall, strafe, dive, comets, new TearMove(), wormhole, coil, new PortalRun(3), barrage));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		super.defineSynchedData(b);
		b.define(CLOAKED, false);
	}

	/** Gone through a portal or into a rift: not drawn (the renderer asks). */
	public boolean isCloaked() {
		return entityData.get(CLOAKED);
	}

	/** Heavier than Mythrax (0.4), lighter on its feet than Glacius and Vorgrath (0.3). */
	public static AttributeSupplier.Builder attributes() {
		return DragonBoss.bossAttributes().add(Attributes.MOVEMENT_SPEED, 0.34).add(Attributes.ARMOR, 12.0);
	}

	@Override
	protected Move wakeMove() {
		return wake;
	}

	@Override
	protected Move phaseChangeMove() {
		return phaseChange;
	}

	@Override
	protected List<Move> moves(int phase) {
		return phase >= 2 ? phase2 : phase1;
	}

	@Override
	protected List<Move> extraMoves() {
		return List.of(eclipse, hold, plunge, trialWait);
	}

	@Override
	protected double approachRange() {
		return 7.0;
	}

	@Override
	protected int recoverTicks() {
		return phase() >= 2 ? 6 + random.nextInt(12) : 10 + random.nextInt(16);
	}

	@Override
	protected float turnSpeed() {
		return phase() >= 2 ? 10.0F : 7.0F;
	}

	@Override
	protected float damageMult() {
		return phase() >= 2 ? 1.35F : 1.15F;
	}

	@Override
	protected float healthMult() {
		return HEALTH_MULT;
	}

	@Override
	public void wake(int players) {
		super.wake(players);
		eclipseAt = tickCount + FIRST_ECLIPSE;
	}

	private int eclipseGap() {
		return (phase() >= 2 ? ECLIPSE_GAP_2 : ECLIPSE_GAP) + random.nextInt(60);
	}

	@Override
	protected Move scheduled(ServerLevel level, LivingEntity target) {
		if (eclipseAt == Integer.MAX_VALUE) eclipseAt = tickCount + eclipseGap();
		if (tickCount >= eclipseAt) return eclipse;
		if (stuck) {
			// walked into a pillar (or a fort) and got nowhere: through a portal instead
			stuck = false;
			return wormhole;
		}
		return null;
	}

	/** More of the fight in the air than the others (1.22.0: 6 s between air attacks, phase 2 4.5 s; the others 8 / 6). */
	@Override
	protected int airGap() {
		return phase() >= 2 ? 90 : 120;
	}

	// --- pillars (1.22.0): going round them, never into them --------------------------------------------------------

	private List<Col> cols() {
		if (cols == null) {
			VoidArena a = arena();
			if (a == null) return List.of();
			BlockPos o = fight.origin();
			List<Col> out = new ArrayList<>();
			for (VoidArena.Pillar p : a.pillars()) out.add(new Col(o.getX() + p.x() + 0.5, o.getZ() + p.z() + 0.5, o.getY() + p.height() + 2.0));
			cols = out;
		}
		return cols;
	}

	/** The pillar e stands on or climbs (on its ramp, above the floor), or null. */
	private Col pillarUnder(LivingEntity e) {
		if (e.getY() < floorY() + 2.5) return null;
		for (Col c : cols()) {
			double dx = e.getX() - c.x, dz = e.getZ() - c.z;
			if (dx * dx + dz * dz < (VoidArena.RAMP_OUT + 1.5) * (VoidArena.RAMP_OUT + 1.5)) return c;
		}
		return null;
	}

	boolean onPillar(LivingEntity e) {
		return e != null && pillarUnder(e) != null;
	}

	/** Whether a pillar stands within {@code r} of the line from a to b (horizontally, below its top). */
	private boolean pillarBetween(Vec3 a, Vec3 b, double r) {
		double lx = b.x - a.x, lz = b.z - a.z, l2 = lx * lx + lz * lz;
		for (Col c : cols()) {
			if (Math.min(a.y, b.y) > c.top) continue;
			double t = l2 < 1.0E-6 ? 0.0 : Mth.clamp(((c.x - a.x) * lx + (c.z - a.z) * lz) / l2, 0.0, 1.0);
			double px = a.x + lx * t - c.x, pz = a.z + lz * t - c.z;
			if (px * px + pz * pz < r * r) return true;
		}
		return false;
	}

	/** Can it bite or claw e: on the floor, no pillar between. */
	private boolean reachable(LivingEntity e) {
		return e != null && !onPillar(e) && !pillarBetween(position(), e.position(), VoidArena.RAMP_OUT + 0.5);
	}

	private boolean clearOfPillars(Vec3 p, double keep) {
		for (Col c : cols()) {
			double dx = p.x - c.x, dz = p.z - c.z;
			if (dx * dx + dz * dz < keep * keep) return false;
		}
		return true;
	}

	/** {@code p} kept in the arena and out of every pillar's way (the nearest clear spot round it). */
	Vec3 spotAt(Vec3 p, double maxR) {
		Vec3 q = inArena(p, maxR);
		if (clearOfPillars(q, KEEP_GROUND + 0.1)) return q;
		for (int ring = 1; ring <= 6; ring++) {
			Vec3 best = null;
			double bd = Double.MAX_VALUE;
			for (int k = 0; k < 16; k++) {
				double a = k * Mth.TWO_PI / 16;
				Vec3 t = inArena(q.add(Math.cos(a) * ring * 2.0, 0, Math.sin(a) * ring * 2.0), maxR);
				if (!clearOfPillars(t, KEEP_GROUND + 0.1)) continue;
				double d = t.distanceToSqr(q);
				if (d < bd) {
					bd = d;
					best = t;
				}
			}
			if (best != null) return best;
		}
		return q;
	}

	/** Walking: to its target, round the first pillar in the way; to a pillar's foot when its target is up it. */
	@Override
	protected Vec3 approachPoint(ServerLevel level, LivingEntity target) {
		detouring = false;
		Vec3 to = target.position();
		Col on = pillarUnder(target);
		if (on != null) {
			Vec3 d = new Vec3(getX() - on.x, 0, getZ() - on.z);
			d = d.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : d.normalize();
			to = new Vec3(on.x + d.x * (KEEP_GROUND + 1.0), floorY(), on.z + d.z * (KEEP_GROUND + 1.0));
			detouring = true;
		}
		Vec3 via = detour(position(), to);
		if (via != to) detouring = true;
		return via;
	}

	@Override
	protected boolean wantsWalk(LivingEntity target, double dist, Vec3 goal) {
		if (onPillar(target)) return Math.hypot(goal.x - getX(), goal.z - getZ()) > 1.5;
		return detouring || dist > approachRange();
	}

	/** The way from {@code from} to {@code to}: past the first pillar in the way, on the side the line already passes it. */
	private Vec3 detour(Vec3 from, Vec3 to) {
		double lx = to.x - from.x, lz = to.z - from.z, len = Math.sqrt(lx * lx + lz * lz);
		if (len < 1.0) return to;
		double ux = lx / len, uz = lz / len;
		Col best = null;
		double bestT = Double.MAX_VALUE;
		for (Col c : cols()) {
			double cx = c.x - from.x, cz = c.z - from.z;
			double tp = cx * ux + cz * uz;
			if (tp <= -1.0 || tp > len + KEEP_GROUND) continue;
			if (Math.abs(cx * uz - cz * ux) >= KEEP_GROUND + 0.5) continue;
			if (tp < bestT) {
				bestT = tp;
				best = c;
			}
		}
		if (best == null) return to;
		double leftX = -uz, leftZ = ux;
		double s = (best.x - from.x) * leftX + (best.z - from.z) * leftZ;
		double side = s > 0 ? -1.0 : 1.0, r = KEEP_GROUND + 2.0;
		return new Vec3(best.x + leftX * side * r + ux * 2.0, to.y, best.z + leftZ * side * r + uz * 2.0);
	}

	/**
	 * In flight (and in its scripted swoops, which pass through blocks): its heading bends away from any pillar ahead
	 * (looking ahead by its speed), and if it is already too close it eases out. Above a pillar's top it flies on.
	 */
	private void steer() {
		if (cols().isEmpty() || isDeadOrDying() || isCloaked() || current == coil) return;
		Vec3 v = getDeltaMovement();
		boolean air = isFlying() || noPhysics;
		if (!air && v.horizontalDistanceSqr() < 1.0E-4) return;
		double keep = air ? KEEP_AIR : KEEP_GROUND;
		double nx = v.x, nz = v.z, sp = Math.sqrt(nx * nx + nz * nz);
		for (Col c : cols()) {
			if (getY() > c.top + 1.0) continue;
			double dx = getX() - c.x, dz = getZ() - c.z, d = Math.sqrt(dx * dx + dz * dz);
			if (d < keep - 0.4 && d > 1.0E-3) {
				double out = Math.min(0.5, (keep - d) * 0.3);
				nx += dx / d * out;
				nz += dz / d * out;
			}
			if (sp < 0.05) continue;
			double ux = nx / Math.max(1.0E-6, Math.hypot(nx, nz)), uz = nz / Math.max(1.0E-6, Math.hypot(nx, nz));
			double look = Math.max(6.0, sp * 14.0);
			double tp = -dx * ux - dz * uz;
			if (tp <= 0 || tp > look) continue;
			double cross = -dx * uz + dz * ux, perp = Math.abs(cross);
			if (perp >= keep) continue;
			// bend toward the side it already passes on
			double wx = -uz, wz = ux;
			if (wx * -dx + wz * -dz > 0) {
				wx = -wx;
				wz = -wz;
			}
			double k = (keep - perp) / keep * (1.0 - 0.5 * tp / look) * 1.6;
			double bx = ux + wx * k, bz = uz + wz * k, bl = Math.hypot(bx, bz);
			double speed = Math.hypot(nx, nz);
			nx = bx / bl * speed;
			nz = bz / bl * speed;
		}
		if (nx != v.x || nz != v.z) setDeltaMovement(nx, v.y, nz);
	}

	/** Walking and getting nowhere for {@link #STUCK_TICKS}: the next pick is a wormhole. */
	private void watchStuck() {
		if (current != null || isFlying()) {
			stuckFrom = null;
			return;
		}
		if (stuckFrom == null || --stuckCheck <= 0) {
			if (stuckFrom != null && position().distanceTo(stuckFrom) < STUCK_MOVE) {
				LivingEntity t = currentTarget();
				if (t != null && (horizontalDistance(t) > approachRange() + 2.0 || onPillar(t))) stuck = true;
			}
			stuckFrom = position();
			stuckCheck = STUCK_TICKS;
		}
	}

	/** {@code /dragons act hold}: it dives afterwards. */
	@Override
	protected void forced(ServerLevel level, Move m) {
		if (m == hold) flight.add(plunge);
	}

	/** Sunk into a rift, or a crystal trial running: no damage gets through. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource src, float amount) {
		boolean kill = src.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL);
		if (!kill && trials.locked()) {
			trials.shielded(level, src);
			return false;
		}
		if (cloaked && !kill) return false;
		return super.hurtServer(level, src, amount);
	}

	/** In its arena only the players on the island: anyone out on a trial course is left alone. */
	@Override
	public List<? extends LivingEntity> candidates(ServerLevel level) {
		List<? extends LivingEntity> all = super.candidates(level);
		if (fight == null) return all;
		Vec3 h = home();
		List<LivingEntity> out = new ArrayList<>(all.size());
		for (LivingEntity e : all) {
			double dx = e.getX() - h.x, dz = e.getZ() - h.z;
			if (dx * dx + dz * dz < ISLAND_R * ISLAND_R) out.add(e);
		}
		return out;
	}

	/** Its attacks hurt the trial's mobs too: lead it into them. */
	@Override
	public List<? extends LivingEntity> victims(ServerLevel level) {
		List<? extends LivingEntity> c = candidates(level);
		List<net.minecraft.world.entity.Mob> m = trials.liveMobs();
		if (m.isEmpty()) return c;
		List<LivingEntity> out = new ArrayList<>(c);
		out.addAll(m);
		return out;
	}

	@Override
	protected DamageSource attackSource(ServerLevel level, LivingEntity e) {
		return e instanceof net.minecraft.world.entity.player.Player ? super.attackSource(level, e) : new DamageSource(voidType(level));
	}

	private static Holder<DamageType> voidType(ServerLevel level) {
		return level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(Dragons.DRAGON_VOID);
	}

	/** Client: the model isn't drawn (sunk into a rift). */
	public static boolean hidden(int action, int t) {
		return action == RIFT && t >= SINK && t < OUT;
	}

	/** Client: how much of its size is left while it dies (it falls into its own singularity). */
	public static float deathScale(int action, float t) {
		if (action != ACTION_DEATH || t < 40) return 1.0F;
		return Math.max(0.0F, 1.0F - (t - 40) / 66.0F);
	}

	private void face(float yaw) {
		setYRot(yaw);
		yBodyRot = yaw;
		yHeadRot = yaw;
	}

	/** A point on the body: Mythrax's skeleton, scaled. */
	private Vec3 at2(double fwd, double up, double right) {
		return at(fwd * SIZE, up * SIZE, right * SIZE);
	}

	private static Vec3 mid(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.55, 0);
	}

	// --- void: damage, effects -------------------------------------------------------------------------------------

	/** Void damage ({@code dragons:dragon_void}): armour still counts, nothing else in the game resists it. */
	public void voidHit(ServerLevel level, LivingEntity e, float amount) {
		// mobs aren't told it was the dragon (they'd turn on it instead of the players)
		e.hurtServer(level, e instanceof net.minecraft.world.entity.player.Player ? new DamageSource(voidType(level), this) : new DamageSource(voidType(level)), amount);
	}

	/** One void effect, played by the clients near it. */
	void fx(ServerLevel level, VoidPayload pl) {
		Vec3 at = new Vec3(pl.x(), pl.y(), pl.z());
		for (ServerPlayer p : level.players())
			if (p.distanceToSqr(at) < 200 * 200 && ServerPlayNetworking.canSend(p, VoidPayload.TYPE)) ServerPlayNetworking.send(p, pl);
	}

	/** Opens a singularity at {@code at}: drawn and pulling for {@code life} ticks on the clients, hurting here. */
	private void hole(ServerLevel level, Vec3 at, float size, float reach, float pull, int life, double coreR, float coreDamage,
			double collapseR, float collapseDamage, boolean quiet) {
		fx(level, new VoidPayload(VoidPayload.HOLE, at.x, at.y, at.z, size, reach, pull, life, random.nextInt()));
		holes.add(new Hole(at, level.getGameTime() + life, coreR, coreDamage, collapseR, collapseDamage, quiet));
		soundAt(level, at, Dragons.ENDER_SINGULARITY, 5.0F, 0.9F + random.nextFloat() * 0.2F);
	}

	private void rift(ServerLevel level, Vec3 foot, float height, float yaw, int life) {
		fx(level, new VoidPayload(VoidPayload.RIFT, foot.x, foot.y, foot.z, height, yaw, 0.0F, life, random.nextInt()));
		soundAt(level, foot.add(0, height * 0.5, 0), Dragons.ENDER_RIFT, 4.0F, 0.9F + random.nextFloat() * 0.2F);
	}

	/**
	 * Opens a portal at {@code c} (1.22.0): {@code r} its rim's radius, facing {@code yaw} (the way it points), tipped
	 * {@code pitch} degrees up (90: lying flat, facing the sky), open for {@code life} ticks on the clients.
	 */
	void portal(ServerLevel level, Vec3 c, float r, float yaw, float pitch, int life) {
		fx(level, new VoidPayload(VoidPayload.PORTAL, c.x, c.y, c.z, r * 2.0F, yaw, pitch, life, random.nextInt()));
		soundAt(level, c, Dragons.ENDER_PORTAL_OPEN, 4.0F, 0.85F + random.nextFloat() * 0.3F);
	}

	/** It hurtles through a portal at {@code at}: the zoom, a burst of void, a flash. */
	void zoom(ServerLevel level, Vec3 at) {
		soundAt(level, at, Dragons.ENDER_PORTAL_ZOOM, 6.0F, 0.9F + random.nextFloat() * 0.2F);
		p(level, ParticleTypes.REVERSE_PORTAL, at, 50, 1.8, 0.5);
		p(level, Dragons.VOID_PUFF, at, 12, 1.5, 0.05);
		p(level, FLASH, at, 1, 0, 0);
	}

	/** The end-portal chord: the void's own voice, under its biggest moments (1.22.0). */
	private void chord(ServerLevel level, Vec3 at, float volume) {
		soundAt(level, at, Dragons.ENDER_SINGULARITY, volume, 0.6F);
		soundAt(level, at, Dragons.ENDER_SWELL, volume * 0.8F, 1.0F);
	}

	/** A star from the sky onto {@code at} (marked for {@code warn} ticks). */
	private void starAt(ServerLevel level, Vec3 at, int warn, float damage, double r) {
		stars.add(new Star(new Vec3(at.x, floorY(), at.z), null, level.getGameTime() + warn, damage, r));
	}

	/** A comet from {@code from} (its mouth) onto {@code at}: drawn at once, arriving after {@code flight} ticks. */
	private void cometAt(ServerLevel level, Vec3 from, Vec3 at, int flight, float damage, double r) {
		Vec3 g = new Vec3(at.x, floorY(), at.z);
		Star s = new Star(g, from, level.getGameTime() + flight, damage, r);
		s.sent = true;
		stars.add(s);
		fx(level, new VoidPayload(VoidPayload.STAR, from.x, from.y, from.z, (float) (g.x - from.x), (float) g.y, (float) (g.z - from.z), flight, random.nextInt()));
		soundAt(level, from, Dragons.ENDER_CHARGE, 3.0F, 1.5F + random.nextFloat() * 0.2F);
	}

	/** Somewhere near a random player (or, sometimes, anywhere on the floor). */
	private Vec3 spot(ServerLevel level, double anywhere) {
		List<? extends LivingEntity> c = candidates(level);
		if (c.isEmpty() || random.nextDouble() < anywhere) {
			double a = random.nextDouble() * Mth.TWO_PI, r = 4 + random.nextDouble() * 30;
			return inArena(home().add(Math.cos(a) * r, 0, Math.sin(a) * r), 34);
		}
		LivingEntity e = c.get(random.nextInt(c.size()));
		return inArena(new Vec3(e.getX() + random.nextGaussian() * 1.2, floorY(), e.getZ() + random.nextGaussian() * 1.2), 35);
	}

	private LivingEntity anyone(ServerLevel level, LivingEntity fallback) {
		List<? extends LivingEntity> c = candidates(level);
		return c.isEmpty() ? fallback : c.get(random.nextInt(c.size()));
	}

	/** Where a star lands: a burst of starlight and void, stone chips. */
	private void starBurst(ServerLevel level, Star s) {
		Vec3 g = s.at.add(0, 0.2, 0);
		radial(level, Dragons.VOID_STAR, g.add(0, 0.3, 0), 14, 0.45, 0.3);
		p(level, Dragons.VOID_PUFF, g.add(0, 0.6, 0), 6, s.r * 0.35, 0.03);
		p(level, ParticleTypes.END_ROD, g.add(0, 0.5, 0), 10, s.r * 0.3, 0.12);
		p(level, STONE_BITS, g, 10, s.r * 0.4, 0.2);
		p(level, FLASH, g.add(0, 0.8, 0), 1, 0, 0);
		soundAt(level, s.at, Dragons.ENDER_STAR, 4.0F, 0.85F + random.nextFloat() * 0.3F);
		for (LivingEntity e : near(level, s.at.add(0, 1, 0), s.r + 0.6)) {
			if (Math.abs(e.getY() - s.at.y) > 3) continue;
			voidHit(level, e, s.damage);
			fling(e, 0, 0.35, 0);
		}
	}

	/** A singularity's end: it collapses with a blast that throws everyone near it out. */
	private void collapse(ServerLevel level, Hole h) {
		radial(level, Dragons.VOID_PUFF, h.at, 28, 0.6, 0.05);
		radial(level, Dragons.VOID_STAR, h.at, 20, 0.9, 0.2);
		p(level, FLASH, h.at, 1, 0, 0);
		p(level, ParticleTypes.REVERSE_PORTAL, h.at, 40, 1.5, 0.4);
		soundAt(level, h.at, Dragons.ENDER_COLLAPSE, 5.0F, 1.0F + random.nextFloat() * 0.2F);
		for (LivingEntity e : victims(level)) {
			double d = mid(e).distanceTo(h.at);
			if (d > h.collapseR) continue;
			voidHit(level, e, h.collapseDamage);
			Vec3 dir = new Vec3(e.getX() - h.at.x, 0, e.getZ() - h.at.z);
			dir = dir.lengthSqr() < 1.0E-4 ? forward() : dir.normalize();
			double push = 1.6 * (1.0 - d / (h.collapseR + 3));
			fling(e, dir.x * push, 0.45, dir.z * push);
			throwNow(e);
		}
	}

	/** A pool of void where the breath lands (at most 24 at a time). */
	private void patch(ServerLevel level, Vec3 at, double r, int life) {
		if (patches.size() >= 24) patches.remove(0);
		patches.add(new Patch(new Vec3(at.x, floorY(), at.z), r, level.getGameTime() + life));
	}

	// --- void tears: holes through the island ----------------------------------------------------------------------

	/** The arena it fights in, if it is a void arena (test bosses elsewhere don't tear the ground). */
	private VoidArena arena() {
		return fight != null && fight.kind() == DragonKind.ENDER && fight.kind().layout() instanceof VoidArena v ? v : null;
	}

	/** A trial takes everyone away: nothing left falling, pulling or pooling on the island. */
	void clearHazards() {
		stopBreath();
		stars.clear();
		holes.clear();
		patches.clear();
	}

	VoidArena voidArena() {
		return arena();
	}

	public EnderTrials trials() {
		return trials;
	}

	/**
	 * Tears the floor open round each centre (radius {@code r}) from {@code delay} ticks from now, for {@code life} ticks
	 * (Long.MAX_VALUE: until the arena closes). Marked until then. Never the rim, a pillar (or its ramp), or under the dragon.
	 */
	private void tear(ServerLevel level, List<Vec3> centres, double r, int delay, long life) {
		long now = level.getGameTime();
		Set<BlockPos> cols = new HashSet<>();
		BlockPos o = fight != null ? fight.origin() : BlockPos.containing(home());
		for (Vec3 c : centres) {
			int ri = (int) Math.ceil(r);
			for (int dx = -ri; dx <= ri; dx++) {
				for (int dz = -ri; dz <= ri; dz++) {
					if (dx * dx + dz * dz > r * r + 0.3) continue;
					int x = Mth.floor(c.x) + dx, z = Mth.floor(c.z) + dz;
					int ox = x - o.getX(), oz = z - o.getZ();
					if (ox * ox + oz * oz > (VoidArena.R - 2.5) * (VoidArena.R - 2.5)) continue;
					if (fight != null && !fight.kind().layout().original(o, new BlockPos(x, o.getY(), z)).isAir()) continue; // a pillar or its ramp
					cols.add(new BlockPos(x, 0, z));
				}
			}
		}
		if (cols.isEmpty()) return;
		tears.add(new Tear(new ArrayList<>(cols), now + delay, life == Long.MAX_VALUE ? Long.MAX_VALUE : now + delay + life));
	}

	private void openTear(ServerLevel level, Tear t) {
		t.open = true;
		BlockPos o = fight.origin();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		Vec3 me = position();
		for (BlockPos c : t.columns) {
			if (Math.abs(c.getX() + 0.5 - me.x) < 3.0 && Math.abs(c.getZ() + 0.5 - me.z) < 3.0 && !isFlying()) continue; // not under itself
			int bottom = VoidArena.bottom(c.getX() - o.getX(), c.getZ() - o.getZ());
			if (bottom > 0) continue;
			for (int y = o.getY() - 1; y >= o.getY() + bottom; y--) {
				p.set(c.getX(), y, c.getZ());
				BlockState s = level.getBlockState(p);
				if (s.isAir()) continue;
				level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				t.removed.add(p.immutable());
			}
			Vec3 top = new Vec3(c.getX() + 0.5, floorY() + 0.2, c.getZ() + 0.5);
			if (random.nextInt(3) == 0) p(level, Dragons.VOID_PUFF, top, 1, 0.3, 0.02);
			if (random.nextInt(4) == 0) p(level, STONE_BITS, top, 3, 0.3, 0.15);
		}
		Vec3 c0 = Vec3.atBottomCenterOf(t.columns.get(t.columns.size() / 2)).add(0, floorY(), 0);
		soundAt(level, c0, Dragons.ENDER_TEAR, 3.5F, 0.8F + random.nextFloat() * 0.3F);
	}

	private void closeTear(ServerLevel level, Tear t) {
		if (fight == null) return;
		BlockPos o = fight.origin();
		for (BlockPos p : t.removed)
			if (level.getBlockState(p).isAir()) level.setBlock(p, fight.kind().layout().original(o, p), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		t.removed.clear();
	}

	private void closeAllTears(ServerLevel level) {
		for (Tear t : tears) if (t.open) closeTear(level, t);
		tears.clear();
	}

	/** Thrown back onto the island, hurt: anyone who fell through a tear. */
	private void voidFall(ServerLevel level) {
		if (arena() == null) return;
		for (ServerPlayer p : fight.standing()) {
			if (p.getY() > floorY() - VOID_FALL) continue;
			Vec3 at = safeSpot(level);
			p.teleport(new TeleportTransition(level, at, Vec3.ZERO, p.getYRot(), p.getXRot(), TeleportTransition.DO_NOTHING));
			p.fallDistance = 0;
			voidHit(level, p, dmg(VOID_FALL_DAMAGE));
			p(level, Dragons.VOID_PUFF, at.add(0, 1, 0), 10, 0.6, 0.05);
			p(level, ParticleTypes.REVERSE_PORTAL, at.add(0, 1, 0), 30, 0.5, 0.3);
			soundAt(level, at, Dragons.ENDER_RIFT, 3.0F, 1.4F);
		}
	}

	/** A spot on solid floor with room above it, away from the rim. */
	Vec3 safeSpot(ServerLevel level) {
		Vec3 h = home();
		for (int i = 0; i < 30; i++) {
			double a = random.nextDouble() * Mth.TWO_PI, r = 6 + random.nextDouble() * 24;
			BlockPos f = BlockPos.containing(h.x + Math.cos(a) * r, floorY() - 1, h.z + Math.sin(a) * r);
			if (level.getBlockState(f).isAir() || !level.getBlockState(f.above()).isAir() || !level.getBlockState(f.above(2)).isAir()) continue;
			return Vec3.atBottomCenterOf(f.above());
		}
		return fight.kind().layout().entry(fight.origin());
	}

	// --- sounds ------------------------------------------------------------------------------------------------

	private void roar(ServerLevel level, float volume) {
		sound(level, Dragons.ENDER_ROAR, volume, 1.0F);
		sound(level, Dragons.ENDER_ROAR_DEEP, volume * 0.8F, 1.0F);
	}

	private void soundAt(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.HOSTILE, volume, pitch);
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return phase() == 0 ? null : Dragons.ENDER_GROWL;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource src) {
		return Dragons.ENDER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Dragons.ENDER_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 5.0F;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 160;
	}

	// --- client --------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide() && !isRemoved()) {
			clientFx.accept(this);
			clientMotes();
		}
	}

	/** Void drifting off it (more in phase 2), starlight off its wings in flight, the breath's splash. */
	private void clientMotes() {
		if (hidden(clientAction, actionTicks()) || isCloaked()) return;
		if (isDeadOrDying()) {
			// everything pours into the hole at its heart
			Vec3 c = at2(0.5, 3.0, 0);
			for (int i = 0; i < 4; i++) {
				Vec3 from = c.add(random.nextGaussian() * 5, random.nextGaussian() * 3, random.nextGaussian() * 5);
				add(Dragons.VOID_MOTE, from, c.subtract(from).scale(0.08));
			}
			return;
		}
		int ph = phase();
		if (ph == 0) {
			if (tickCount % 10 == 0) add(Dragons.VOID_MOTE, at2(-3 + random.nextDouble() * 6, 2.0 + random.nextDouble(), (random.nextDouble() - 0.5) * 1.6), jitter(0.02, 0.02));
			return;
		}
		int n = ph >= 2 ? 3 : 1;
		for (int i = 0; i < n; i++)
			add(Dragons.VOID_MOTE, at2(-6 + random.nextDouble() * 11, 2.6 + random.nextDouble() * 2.0, (random.nextDouble() - 0.5) * 2.6), jitter(0.03, 0.03).add(0, 0.02, 0));
		if (ph >= 2 && tickCount % 3 == 0)
			add(Dragons.VOID_PUFF, at2(-4 + random.nextDouble() * 8, 3.6 + random.nextDouble(), (random.nextDouble() - 0.5) * 1.2), jitter(0.01, 0.01));
		if (tickCount % 4 == 0) add(Dragons.VOID_STAR, at2(-5 + random.nextDouble() * 9, 3.0 + random.nextDouble() * 2, (random.nextDouble() - 0.5) * 2.4), Vec3.ZERO);
		if (isFlying()) {
			for (int s = -1; s <= 1; s += 2)
				add(Dragons.VOID_STAR, at2(-1 + random.nextDouble() * 2, 3.6, s * (4 + random.nextDouble() * 7)), jitter(0.03, 0.03).add(0, -0.03, 0));
		}
		if (breathState().x() > 0.0F) breathSplash();
	}

	private void breathSplash() {
		float yaw = getYRot() * Mth.DEG_TO_RAD, pitch = breathState().z() * Mth.DEG_TO_RAD;
		Vec3 dir = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
		Vec3 mouth = at(breathState().x(), breathState().y(), 0);
		for (int i = 0; i < 2; i++) add(Dragons.VOID_PUFF, mouth.add(jitter(0.2, 0.2)), dir.add(jitter(0.15, 0.15)).scale(0.4 + random.nextDouble() * 0.5));
		BlockHitResult hit = level().clip(new ClipContext(mouth, mouth.add(dir.scale(BEAM_MAX)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		if (hit.getType() == HitResult.Type.BLOCK) {
			Vec3 h = hit.getLocation();
			for (int i = 0; i < 3; i++) add(Dragons.VOID_PUFF, h.add(jitter(0.6, 0.0)).add(0, 0.2, 0), jitter(0.12, 0.0).add(0, 0.03, 0));
			for (int i = 0; i < 2; i++) add(Dragons.VOID_STAR, h.add(0, 0.2, 0), jitter(0.2, 0.0).add(0, 0.15 + random.nextDouble() * 0.2, 0));
		}
	}

	// --- server: hazards ---------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		boolean gone = current instanceof Cloaking c && c.gone(moveTick);
		if (gone != cloaked) {
			cloaked = gone;
			entityData.set(CLOAKED, gone);
		}
		super.customServerAiStep(level);
		if (isRemoved()) return;
		steer();
		watchStuck();
		tickHazards(level);
		voidFall(level);
		trials.tick(level);
		long now = level.getGameTime();
		// never into the void itself (a tear opened beside it)
		if (!isFlying() && !noPhysics && getY() < floorY() - 4) {
			Vec3 h = home();
			setPos(h.x, floorY(), h.z);
			setDeltaMovement(Vec3.ZERO);
		}
		if (!isFlying() && onGround() && getDeltaMovement().horizontalDistanceSqr() > 0.004 && tickCount % 10 == 0)
			sound(level, Dragons.ENDER_STEP, 2.5F, 0.85F + random.nextFloat() * 0.2F);
		// phase 2: stars fall on their own every few seconds
		if (phase() >= 2 && current != phaseChange && !isDeadOrDying()) {
			if (nextStar == 0) nextStar = now + 100;
			if (now >= nextStar) {
				int n = 1 + (candidates(level).size() > 2 ? 1 : 0);
				for (int i = 0; i < n; i++) starAt(level, spot(level, 0.25), STAR_WARN + 4, dmg(7), 2.4);
				nextStar = now + 100 + random.nextInt(60);
			}
		}
	}

	private void tickHazards(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Star> it = stars.iterator(); it.hasNext(); ) {
			Star s = it.next();
			long left = s.hitAt - now;
			if (left > 0) {
				if (left % 2 == 0) ring(level, s.at, s.r, s.r > 2.5 ? 16 : 12, left <= LOCK_TICKS ? WARN_LOCKED : WARN);
				if (left <= LOCK_TICKS && left % 2 == 1) p(level, Dragons.VOID_STAR, s.at.add(0, 0.3, 0), 1, s.r * 0.35, 0.02);
				if (!s.sent && left <= STAR_FALL) {
					s.sent = true;
					Vec3 top = s.at.add(random.nextGaussian() * 9, 42 + random.nextDouble() * 12, random.nextGaussian() * 9);
					fx(level, new VoidPayload(VoidPayload.STAR, top.x, top.y, top.z, (float) (s.at.x - top.x), (float) s.at.y, (float) (s.at.z - top.z), (int) left, random.nextInt()));
				}
				continue;
			}
			it.remove();
			starBurst(level, s);
		}
		for (Iterator<Hole> it = holes.iterator(); it.hasNext(); ) {
			Hole h = it.next();
			if (now >= h.endAt) {
				it.remove();
				if (!h.quiet) collapse(level, h);
				continue;
			}
			if (now % 10 == 0 && h.coreDamage > 0)
				for (LivingEntity e : victims(level)) if (mid(e).distanceTo(h.at) < h.coreR) voidHit(level, e, h.coreDamage);
			if (now % 4 == 0) p(level, ParticleTypes.REVERSE_PORTAL, h.at, 3, 1.2, 0.05);
		}
		for (Iterator<Patch> it = patches.iterator(); it.hasNext(); ) {
			Patch pa = it.next();
			if (now >= pa.endAt) {
				it.remove();
				continue;
			}
			if (now % 3 == 0) {
				p(level, Dragons.VOID_PUFF, pa.at.add(0, 0.3, 0), 1, pa.r * 0.35, 0.01);
				pv(level, Dragons.VOID_MOTE, pa.at.add(random.nextGaussian() * pa.r * 0.4, 0.2, random.nextGaussian() * pa.r * 0.4), new Vec3(0, 0.04, 0));
			}
			if (now % 10 == 0) {
				for (LivingEntity e : victims(level)) {
					double dx = e.getX() - pa.at.x, dz = e.getZ() - pa.at.z;
					if (dx * dx + dz * dz > pa.r * pa.r || Math.abs(e.getY() - pa.at.y) > 2.0) continue;
					voidHit(level, e, dmg(2.5F));
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 0, false, true));
				}
			}
		}
		for (Iterator<Tear> it = tears.iterator(); it.hasNext(); ) {
			Tear t = it.next();
			if (!t.open) {
				long left = t.openAt - now;
				if (left > 0) {
					if (left % 3 == 0) for (BlockPos c : t.columns)
						if (random.nextInt(3) == 0) level.sendParticles(left <= 8 ? WARN_LOCKED : WARN, true, true, c.getX() + 0.5, floorY() + 0.25, c.getZ() + 0.5, 1, 0, 0, 0, 0);
					continue;
				}
				if (arena() != null) openTear(level, t);
				else t.open = true;
				// standing on it when it opens: the void bites
				for (LivingEntity e : victims(level)) {
					BlockPos at = BlockPos.containing(e.getX(), 0, e.getZ());
					if (Math.abs(e.getY() - floorY()) < 1.5 && t.columns.contains(at)) voidHit(level, e, dmg(4));
				}
				continue;
			}
			if (now % 4 == 0 && !t.columns.isEmpty()) {
				BlockPos c = t.columns.get(random.nextInt(t.columns.size()));
				pv(level, Dragons.VOID_MOTE, new Vec3(c.getX() + 0.5, floorY() - 0.5, c.getZ() + 0.5), new Vec3(0, 0.08, 0));
			}
			if (now >= t.closeAt) {
				closeTear(level, t);
				it.remove();
			}
		}
	}

	@Override
	public void remove(RemovalReason reason) {
		if (level() instanceof ServerLevel sl) {
			closeAllTears(sl);
			trials.remove(sl);
		}
		stars.clear();
		holes.clear();
		patches.clear();
		super.remove(reason);
	}

	// --- shared bits ----------------------------------------------------------------------------------------------

	private void takeoff(ServerLevel level) {
		setFlying(true);
		sound(level, Dragons.ENDER_WINGS, 4.5F, 0.7F);
		Vec3 c = position();
		radial(level, Dragons.VOID_PUFF, c.add(0, 0.4, 0), 16, 0.45, 0.04);
		p(level, STONE_BITS, c.add(0, 0.4, 0), 20, 2.5, 0.2);
	}

	private void touchdown(ServerLevel level, double r) {
		noPhysics = false;
		setFlying(false);
		setDeltaMovement(Vec3.ZERO);
		Vec3 c = position();
		radial(level, Dragons.VOID_PUFF, c.add(0, 0.3, 0), Math.max(14, (int) (r * 3)), r * 0.08, 0.05);
		p(level, STONE_BITS, c.add(0, 0.4, 0), (int) (r * 5), r * 0.3, 0.25);
		p(level, Dragons.VOID_STAR, c.add(0, 0.5, 0), (int) (r * 2), r * 0.3, 0.1);
		soundAt(level, c, Dragons.ENDER_IMPACT, 4.0F, 0.8F);
	}

	/** The void gathering in its mouth: motes drawn in. */
	private void gather(ServerLevel level, Vec3 mouth) {
		for (int i = 0; i < 3; i++) {
			Vec3 from = mouth.add(random.nextGaussian() * 2.2, random.nextGaussian() * 1.6, random.nextGaussian() * 2.2);
			pv(level, Dragons.VOID_MOTE, from, mouth.subtract(from).scale(0.15));
		}
		if (tickCount % 3 == 0) p(level, ParticleTypes.REVERSE_PORTAL, mouth, 4, 0.3, 0.05);
	}

	private Vec3 beamEnd(ServerLevel level, Vec3 mouth, Vec3 dir, double reach) {
		BlockHitResult hit = level.clip(new ClipContext(mouth, mouth.add(dir.scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : mouth.add(dir.scale(reach));
	}

	private List<LivingEntity> alongBeam(ServerLevel level, Vec3 a, Vec3 b, double r) {
		List<LivingEntity> out = new ArrayList<>();
		Vec3 d = b.subtract(a);
		double l2 = d.lengthSqr();
		for (LivingEntity e : victims(level)) {
			Vec3 p = mid(e);
			double t = l2 < 1.0E-6 ? 0.0 : Mth.clamp(p.subtract(a).dot(d) / l2, 0.0, 1.0);
			if (a.add(d.scale(t)).distanceToSqr(p) < r * r) out.add(e);
		}
		return out;
	}

	/** The breath aimed down ahead of it in flight: hurts where it lands and leaves pools of void behind. */
	private void breathDown(ServerLevel level, int t, float fwd, float up, float pitch) {
		breath(fwd, up, pitch);
		Vec3 mouth = at(fwd, up, 0);
		double ahead = Math.max(0, mouth.y - floorY()) / Math.tan(pitch * Mth.DEG_TO_RAD);
		Vec3 ground = new Vec3(mouth.x + forward().x * ahead, floorY(), mouth.z + forward().z * ahead);
		if (t % 2 == 0) for (LivingEntity e : near(level, ground.add(0, 1, 0), 3.0)) voidHit(level, e, dmg(phase() >= 2 ? 4.0F : 3.0F));
		if (t % 4 == 0 && mouth.y - floorY() < 16) patch(level, ground, 2.4, phase() >= 2 ? 140 : 100);
	}

	// --- moves ---------------------------------------------------------------------------------------------------------

	/** Wakes: the void breathes out of it in a ring, and it roars. */
	private class Wake extends Move {
		Wake() { super("wake", WAKE, 60, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public float turnRate(int t) { return 5; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 6) soundAt(level, at2(2, 4, 0), Dragons.ENDER_CHIME, 5.0F, 0.6F);
			if (t > 4 && t < 18) gather(level, at2(2, 4, 0));
			if (t == 18) {
				roar(level, 7.0F);
				Vec3 c = at2(2, 4, 0);
				chord(level, c, 6.0F);
				fx(level, new VoidPayload(VoidPayload.NOVA, c.x, c.y, c.z, 16.0F, 0, 0, 24, random.nextInt()));
				for (LivingEntity e : near(level, position(), 10)) hit(level, e, 0, 1.1, 0.3, position());
				radial(level, Dragons.VOID_PUFF, new Vec3(getX(), floorY() + 0.3, getZ()), 36, 0.7, 0.02);
				p(level, FLASH, c, 1, 0, 0);
			}
		}
	}

	/** A heavy snap (phase 2: two). */
	private class Bite extends Move {
		private final boolean twice;
		Bite(boolean twice) { super(twice ? "bite2" : "bite", twice ? BITE2 : BITE, twice ? 40 : 26, 0); this.twice = twice; }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			if (d > 13 || !reachable(t)) return 0;
			return d <= 10 && angleTo(t) < 35 ? 28 : 8;
		}
		@Override public float turnRate(int t) { return t < 7 || twice && t > 13 && t < 21 ? 9 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 1) sound(level, Dragons.ENDER_GROWL, 3.0F, 1.1F);
			lunge(level, t, 6);
			if (twice) lunge(level, t, 20);
		}
		private void lunge(ServerLevel level, int t, int at) {
			if (t >= at && t < at + 5) setDeltaMovement(forward().scale(0.7).add(0, getDeltaMovement().y, 0));
			if (t == at + 5) {
				sound(level, Dragons.ENDER_BITE, 3.0F, 0.9F);
				Vec3 jaw = at2(5.2, 1.2, 0);
				for (LivingEntity e : near(level, jaw, 3.0)) hit(level, e, dmg(10), 0.9, 0.3, position());
				p(level, Dragons.VOID_PUFF, jaw, 4, 0.4, 0.04);
				p(level, Dragons.VOID_STAR, jaw, 6, 0.4, 0.1);
			}
		}
	}

	/** A wide swipe of the foreclaw, trailing starlight. */
	private class Claw extends Move {
		Claw() { super("claw", CLAW, 36, 30); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d <= 9.5 && angleTo(t) < 60 && reachable(t) ? 24 : 0; }
		@Override public float turnRate(int t) { return t < 10 ? 8 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 4) sound(level, Dragons.ENDER_GROWL, 3.0F, 1.0F);
			if (t >= 12 && t <= 17) {
				double k = (t - 12) / 5.0, a = (-70 + k * 140) * Mth.DEG_TO_RAD, r = 6.2;
				Vec3 tip = at2(2 + Math.cos(a) * r / SIZE, 1.2, Math.sin(a) * r / SIZE);
				p(level, Dragons.VOID_STAR, tip, 4, 0.3, 0.08);
				p(level, Dragons.VOID_PUFF, tip, 1, 0.2, 0.02);
			}
			if (t == 16) {
				sound(level, Dragons.ENDER_WINGS, 3.0F, 1.0F);
				sound(level, Dragons.ENDER_BITE, 2.5F, 0.7F);
				for (LivingEntity e : victims(level)) {
					if (horizontalDistance(e) > 9.5 || angleTo(e) > 75 || Math.abs(e.getY() - getY()) > 4) continue;
					hit(level, e, dmg(10), 1.3, 0.4, position());
				}
			}
		}
	}

	private class Tail extends Move {
		private final Set<LivingEntity> hitOnce = new HashSet<>();
		Tail() { super("tail", TAIL, 46, 50); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			int beside = 0;
			for (LivingEntity e : candidates((ServerLevel) level())) if (horizontalDistance(e) < 10.5 && angleTo(e) > 70) beside++;
			if (beside > 0) return 35;
			return d < 6 && reachable(t) ? 12 : 0;
		}
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) { hitOnce.clear(); }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 4) sound(level, Dragons.ENDER_GROWL, 3.0F, 0.9F);
			if (t >= 16 && t < 26) {
				face(getYRot() + 30.0F);
				if (t == 16) sound(level, Dragons.ENDER_WINGS, 3.0F, 0.85F);
				Vec3 tip = at2(-8, 1.0, 0);
				p(level, Dragons.VOID_PUFF, tip, 2, 0.6, 0.03);
				p(level, STONE_BITS, tip.add(0, -0.8, 0), 3, 0.6, 0.1);
				for (LivingEntity e : near(level, position().add(0, 1, 0), 10.5))
					if (hitOnce.add(e)) hit(level, e, dmg(10), 1.5, 0.45, position());
			}
		}
	}

	/**
	 * Void breath: a jet of darkness (drawn by the clients) swept across the front. Anyone in it is hurt every other tick;
	 * where it lands the floor pools with void (slows and hurts) for 5 s (phase 2: 7 s).
	 */
	private class Breath extends Move {
		private float baseYaw;
		Breath() { super("breath", BREATH, 52, 70); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 5 && d <= 24 && angleTo(t) < 50 && reachable(t) ? 25 : 0; }
		@Override public float turnRate(int t) { return t < 10 ? 7 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 0) sound(level, Dragons.ENDER_CHARGE, 3.0F, 0.9F);
			if (t < 12) gather(level, at2(5.8, 5.0, 0));
			if (t == 10) baseYaw = getYRot();
			if (t >= 12 && t < 44) {
				float spread = phase() >= 2 ? 40 : 30;
				face(baseYaw - spread + (t - 12) / 32.0F * spread * 2);
				breath(MOUTH_FWD, MOUTH_UP, BEAM_PITCH);
				float r = getYRot() * Mth.DEG_TO_RAD, pr = BEAM_PITCH * Mth.DEG_TO_RAD;
				Vec3 dir = new Vec3(-Mth.sin(r) * Mth.cos(pr), -Mth.sin(pr), Mth.cos(r) * Mth.cos(pr));
				Vec3 mouth = at(MOUTH_FWD, MOUTH_UP, 0);
				Vec3 end = beamEnd(level, mouth, dir, BEAM_MAX);
				if (t == 12) sound(level, Dragons.ENDER_BLAST, 4.0F, 1.0F);
				if (t % 2 == 0) for (LivingEntity e : alongBeam(level, mouth, end, 1.7)) voidHit(level, e, dmg(3.5F));
				if (t % 4 == 0 && end.y < floorY() + 1.5) patch(level, end, 2.3, phase() >= 2 ? 140 : 100);
			}
			if (t == 44) stopBreath();
		}
		@Override public void end(DragonBoss b, ServerLevel level) { stopBreath(); }
	}

	/**
	 * Rift step: a tear opens behind it and it sinks away into the void (gone, nothing touches it); a moment later a tear
	 * opens behind its target (marked) and it bursts out of it and bites. Phase 2: three in a row.
	 */
	private class Rift extends Move implements Cloaking {
		private final int count;
		private Vec3 dest;
		Rift(boolean chain) {
			super(chain ? "rift3" : "rift", RIFT, chain ? 2 * RIFT_STEP + RIFT_TICKS : RIFT_TICKS, chain ? 220 : 90);
			this.count = chain ? 3 : 1;
		}
		@Override public boolean gone(int t) {
			return isGone(t);
		}
		/** Gone (inside the void) at tick t of the move. */
		boolean isGone(int t) {
			for (int i = 0; i < count; i++) {
				int s = t - i * RIFT_STEP;
				if (s >= SINK && s < OUT) return true;
			}
			return false;
		}
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return onPillar(t) ? 0 : d >= 10 ? 26 : 16; }
		@Override public float turnRate(int t) { return 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			for (int i = 0; i < count; i++) {
				int s = t - i * RIFT_STEP;
				if (s < 0 || s > RIFT_TICKS) continue;
				if (s == 0) {
					if (i > 0) animate(RIFT, 0);
					sound(level, Dragons.ENDER_GROWL, 3.0F, 0.8F);
				}
				if (s == 3) {
					rift(level, position(), 9.5F, getYRot(), SINK + 10);
					portal(level, position().add(0, 4.6, 0).add(forward().scale(-1.5)), 4.2F, getYRot(), 0.0F, SINK + 4);
				}
				if (s < SINK) {
					setDeltaMovement(0, getDeltaMovement().y, 0);
					p(level, Dragons.VOID_PUFF, at2(0, 2.5, 0), 2, 1.5, 0.03);
				}
				if (s == SINK) {
					p(level, ParticleTypes.REVERSE_PORTAL, at2(0, 3, 0), 60, 2.0, 0.6);
					p(level, Dragons.VOID_PUFF, at2(0, 2.5, 0), 10, 1.8, 0.04);
					soundAt(level, position(), Dragons.ENDER_RIFT, 4.0F, 0.6F);
					zoom(level, at2(0, 3, 0));
					// behind its target, facing it
					LivingEntity e = target != null ? target : anyone(level, null);
					Vec3 aim = e != null ? e.position() : home();
					Vec3 d = aim.subtract(position()).multiply(1, 0, 1);
					d = d.lengthSqr() < 1 ? forward() : d.normalize();
					Vec3 to = spotAt(aim.add(d.scale(4.0 + random.nextDouble() * 2.0)), 32);
					dest = new Vec3(to.x, floorY(), to.z);
				}
				if (s == SINK + 2 && dest != null) {
					setPos(dest.x, dest.y, dest.z);
					LivingEntity e = target != null ? target : anyone(level, null);
					face(yawTo(e != null ? e.position() : home()));
				}
				if (s == OUT - 12 && dest != null) {
					rift(level, dest, 9.5F, getYRot() + 180.0F, 24);
					// a portal lies open on the floor where it will burst out (the ring marks it too)
					portal(level, dest.add(0, 0.15, 0), 3.5F, getYRot(), 90.0F, 16);
				}
				if (s > OUT - 12 && s < OUT && dest != null) {
					if (s % 2 == 0) ring(level, dest, 3.5, 20, s >= OUT - 5 ? WARN_LOCKED : WARN);
					p(level, Dragons.VOID_MOTE, dest.add(0, 2, 0), 3, 1.5, 0.05);
				}
				if (s == OUT && dest != null) {
					LivingEntity e = target != null ? target : anyone(level, null);
					if (e != null) face(yawTo(e.position()));
					roar(level, 4.0F);
					soundAt(level, dest, Dragons.ENDER_RIFT, 5.0F, 1.1F);
					zoom(level, dest.add(0, 2.5, 0));
					radial(level, Dragons.VOID_PUFF, dest.add(0, 0.5, 0), 24, 0.6, 0.05);
					p(level, ParticleTypes.REVERSE_PORTAL, dest.add(0, 2, 0), 50, 1.5, 0.5);
					p(level, FLASH, dest.add(0, 2, 0), 1, 0, 0);
					for (LivingEntity o : near(level, dest.add(0, 1, 0), 3.8)) {
						voidHit(level, o, dmg(8));
						Vec3 dir = new Vec3(o.getX() - dest.x, 0, o.getZ() - dest.z);
						dir = dir.lengthSqr() < 1.0E-4 ? forward() : dir.normalize();
						fling(o, dir.x * 1.0, 0.4, dir.z * 1.0);
					}
				}
				if (s > OUT && s < SNAP) setDeltaMovement(forward().scale(0.6).add(0, getDeltaMovement().y, 0));
				if (s == SNAP) {
					sound(level, Dragons.ENDER_BITE, 3.0F, 0.85F);
					Vec3 jaw = at2(5.2, 1.2, 0);
					for (LivingEntity o : near(level, jaw, 3.0)) hit(level, o, dmg(10), 1.0, 0.3, position());
					p(level, Dragons.VOID_STAR, jaw, 8, 0.4, 0.12);
				}
			}
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			dest = null;
			cloaked = false;
		}
	}

	/**
	 * Singularity: rears and roars; a black hole forms over a player (phase 2: two, on two players if it can) and, for
	 * 5 s, drags everyone toward it; its heart hurts; then it collapses, throwing everyone near it out.
	 */
	private class Singularity extends Move {
		private static final int MARK = 6, FORM = 22;
		private final List<Vec3> spots = new ArrayList<>();
		Singularity() { super("singularity", SINGULARITY, 50, 300); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 8 ? 18 : 12; }
		@Override public float turnRate(int t) { return t < 5 ? 6 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 5) roar(level, 5.0F);
			if (t == MARK) {
				spots.clear();
				LivingEntity a = target != null ? target : anyone(level, null);
				spots.add(at(a, level));
				if (phase() >= 2) {
					LivingEntity o = anyone(level, a);
					Vec3 s2 = o != null && o != a ? at(o, level) : inArena(spots.get(0).add(random.nextGaussian() * 14, 0, random.nextGaussian() * 14), 30);
					if (s2.distanceTo(spots.get(0)) < 10) s2 = inArena(spots.get(0).add(s2.subtract(spots.get(0)).normalize().scale(12)), 30);
					spots.add(s2);
				}
				soundAt(level, spots.get(0), Dragons.ENDER_CHARGE, 4.0F, 0.6F);
			}
			if (t > MARK && t < FORM) {
				for (Vec3 s : spots) {
					Vec3 g = new Vec3(s.x, floorY(), s.z);
					if (t % 2 == 0) ring(level, g, 4.0, 24, t >= FORM - 6 ? WARN_LOCKED : WARN);
					for (int i = 0; i < 2; i++) {
						double a = random.nextDouble() * Mth.TWO_PI, r = 5 + random.nextDouble() * 4;
						Vec3 from = s.add(Math.cos(a) * r, random.nextGaussian(), Math.sin(a) * r);
						pv(level, Dragons.VOID_MOTE, from, s.subtract(from).scale(0.1));
					}
				}
			}
			if (t == FORM) for (Vec3 s : spots) hole(level, s, 2.6F, 18.0F, 0.085F, 100, 2.6, dmg(4), 6.5, dmg(7), false);
		}
		private Vec3 at(LivingEntity e, ServerLevel level) {
			Vec3 p = e != null ? e.position() : spot(level, 1.0);
			return inArena(new Vec3(p.x + random.nextGaussian() * 1.5, floorY() + 2.2, p.z + random.nextGaussian() * 1.5), 32);
		}
	}

	/** Starfall: rears and roars at the sky; stars fall on marked spots, mostly round players. */
	private class Starfall extends Move {
		Starfall() { super("starfall", STARFALL, 90, 260); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 12 ? 22 : 14; }
		@Override public float turnRate(int t) { return t < 5 ? 6 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 5) {
				roar(level, 5.0F);
				soundAt(level, at2(3.5, 8.2, 0), Dragons.ENDER_CHIME, 5.0F, 1.2F);
				p(level, Dragons.VOID_STAR, at2(3.5, 8.2, 0), 20, 1.0, 0.3);
			}
			int every = phase() >= 2 ? 4 : 6;
			if (t >= 10 && t <= 70 && (t - 10) % every == 0) starAt(level, spot(level, 0.35), STAR_WARN, dmg(7), 2.4);
		}
	}

	/**
	 * Phase 2: slams the ground; lines of void tears race out from it across the floor (marked first), open for 6 s. Fall
	 * through and the void throws you back onto the island, hurt.
	 */
	private class TearMove extends Move {
		private static final int SLAM = 22;
		TearMove() { super("tear", TEAR, 42, 300); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d <= 22 ? 18 : 8; }
		@Override public float turnRate(int t) { return t < 14 ? 7 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 4) sound(level, Dragons.ENDER_GROWL, 3.5F, 0.8F);
			if (t < SLAM && t > 8) gather(level, at2(1, 1, 0));
			if (t == SLAM) {
				Vec3 c = new Vec3(getX(), floorY(), getZ());
				touchdown(level, 7);
				soundAt(level, c, Dragons.ENDER_COLLAPSE, 4.0F, 1.3F);
				chord(level, c, 4.0F);
				p(level, FLASH, c.add(0, 1, 0), 1, 0, 0);
				for (LivingEntity e : near(level, c.add(0, 1, 0), 7.5)) hit(level, e, dmg(10), 1.4, 0.5, c);
				int lines = 3 + random.nextInt(3);
				double a0 = target != null ? Math.atan2(target.getZ() - getZ(), target.getX() - getX()) : random.nextDouble() * Mth.TWO_PI;
				for (int i = 0; i < lines; i++) {
					double a = a0 + i * Mth.TWO_PI / lines;
					for (int r = 7; r <= 32; r += 2) {
						Vec3 q = c.add(Math.cos(a) * r, 0, Math.sin(a) * r);
						tear(level, List.of(q), 1.2, 28 + (r - 7) / 2, 120);
					}
				}
			}
		}
	}

	/** A low pass with the breath aimed down, leaving a trail of void pools. */
	private class Strafe extends AirMove {
		private static final float PITCH = 52.0F, FWD = 6.6F * SIZE, UP = 1.8F * SIZE;
		private Vec3 from, to;
		Strafe() { super("strafe", STRAFE, 96, 260); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 8 ? 14 : 4; }
		@Override public float turnRate(int t) { return t < 16 ? 7 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			double cruise = floorY() + 8.5;
			if (t == 6) takeoff(level);
			if (t >= 6 && t < 20) setDeltaMovement(forward().scale(0.2).add(0, (cruise - getY()) * 0.14, 0));
			if (t == 20) {
				from = position();
				Vec3 aim = target != null ? target.position() : at(12, 0, 0);
				Vec3 d = aim.subtract(from).multiply(1, 0, 1);
				d = d.lengthSqr() < 1 ? forward() : d.normalize();
				Vec3 end = spotAt(aim.add(d.scale(16)), 33);
				// a line that misses the pillars: turned a little either way until it does
				for (int k = 1; k <= 6 && pillarBetween(from, new Vec3(end.x, cruise, end.z), KEEP_AIR); k++) {
					double a = (k % 2 == 0 ? 1 : -1) * (k + 1) / 2 * 0.22;
					Vec3 dd = new Vec3(d.x * Math.cos(a) - d.z * Math.sin(a), 0, d.x * Math.sin(a) + d.z * Math.cos(a));
					end = spotAt(aim.add(dd.scale(16)), 33);
				}
				to = new Vec3(end.x, cruise, end.z);
				sound(level, Dragons.ENDER_CHARGE, 3.0F, 1.0F);
			}
			if (t > 20 && t <= 62 && to != null) {
				double s = (t - 20) / 42.0;
				Vec3 at = from.lerp(to, s);
				setDeltaMovement(new Vec3(at.x, cruise, at.z).subtract(position()));
				turnTo(to.add(to.subtract(from)), 30);
				if (t == 26) sound(level, Dragons.ENDER_BLAST, 4.0F, 1.1F);
				if (t >= 26 && t <= 60) breathDown(level, t, FWD, UP, PITCH);
				if (t > 60) stopBreath();
			}
			if (t > 62 && t < 80 && to != null) {
				Vec3 land = new Vec3(to.x, floorY(), to.z);
				setDeltaMovement(land.subtract(position()).scale(1.0 / Math.max(1, 80 - t)));
			}
			if (t == 80) touchdown(level, 4);
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			super.end(b, level);
			noPhysics = false;
		}
	}

	/**
	 * Sky dive: climbs over the target, marks a spot under it (follows, then locks), comes down on it; a short-lived
	 * singularity opens in the crater and drags players toward the stuck dragon before it collapses (phase 2: a ring of
	 * stars round it too). As the eclipse's end ({@code finale}) it starts in the air.
	 */
	private class Dive extends AirMove {
		private static final int LAUNCH = 8, TOP = 30, LOCK = 44, PLUNGE = 52, IMPACT = 60;
		private final int skip;
		private final boolean finale;
		private Vec3 mark;
		private boolean locked;
		Dive() { this("dive", 0, false); }
		Dive(String name, int skip, boolean finale) {
			super(name, DIVE, 110 - skip, finale ? 0 : 360);
			this.skip = skip;
			this.finale = finale;
		}
		@Override public int animOffset() { return skip; }
		@Override protected int airWeight(LivingEntity t, double d) { return finale ? 0 : d >= 6 ? 16 : 5; }
		@Override public float turnRate(int t) { return t + skip < LAUNCH ? 7 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			mark = null;
			locked = false;
			if (finale) {
				if (!isFlying()) takeoff(level);
				noPhysics = true;
			}
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			super.end(b, level);
			noPhysics = false;
			if (finale) eclipseAt = tickCount + eclipseGap();
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int tick) {
			int t = tick + skip;
			double top = floorY() + 18;
			if (t == 2) sound(level, Dragons.ENDER_GROWL, 3.0F, 0.9F);
			if (t == LAUNCH) takeoff(level);
			if (t > LAUNCH && t < TOP) {
				Vec3 over = target != null ? position().lerp(target.position(), 0.4) : position();
				flyTo(inArena(new Vec3(over.x, top, over.z), 34), 0.14, finale ? 1.8 : 1.1);
				if (t % 8 == 0) sound(level, Dragons.ENDER_WINGS, 4.0F, 0.7F);
			}
			if (t == TOP) {
				roar(level, 6.0F);
				p(level, Dragons.VOID_STAR, at2(2.6, 8.8, 0), 24, 1.0, 0.25);
			}
			if (t >= TOP && t < PLUNGE) {
				if (!locked && target != null) mark = spotAt(new Vec3(target.getX(), floorY(), target.getZ()), 33);
				if (t == LOCK) {
					locked = true;
					sound(level, Dragons.ENDER_CHARGE, 3.0F, 1.2F);
				}
				if (mark != null) {
					flyTo(new Vec3(mark.x, top + Math.sin(t * 0.3) * 0.4, mark.z), finale ? 0.14 : 0.1, finale ? 1.4 : 0.8);
					turnTo(mark, 10);
					if (t % 2 == 0) {
						ring(level, mark, 6.5, 40, locked ? WARN_LOCKED : WARN);
						ring(level, mark, 3.2, 20, locked ? WARN_LOCKED : WARN);
					}
				}
				if (t % 8 == 0) sound(level, Dragons.ENDER_WINGS, 3.5F, 0.7F);
			}
			if (t == PLUNGE) {
				sound(level, Dragons.ENDER_WINGS, 5.0F, 0.55F);
				sound(level, Dragons.ENDER_ROAR, 4.0F, 1.15F);
			}
			if (t >= PLUNGE && t < IMPACT && mark != null) {
				setDeltaMovement(mark.subtract(position()).scale(1.0 / (IMPACT - t)));
				p(level, Dragons.VOID_PUFF, position().add(0, 2.5, 0), 3, 1.5, 0.03);
				p(level, Dragons.VOID_STAR, position().add(0, 2.5, 0), 4, 1.5, 0.1);
			}
			if (t == IMPACT) {
				touchdown(level, 9);
				Vec3 c = position();
				soundAt(level, c, Dragons.ENDER_COLLAPSE, 6.0F, 0.8F);
				p(level, FLASH, c.add(0, 1, 0), 1, 0, 0);
				for (LivingEntity e : near(level, c.add(0, 1, 0), 7)) hit(level, e, dmg(12), 1.6, 0.6, c);
				hole(level, c.add(0, 2.0, 0), 1.8F, 13.0F, 0.07F, 40, 0.0, 0.0F, 6.0, dmg(7), false);
				if (phase() >= 2) {
					int n = 10;
					for (int i = 0; i < n; i++) {
						double a = i * Mth.TWO_PI / n + random.nextDouble() * 0.2;
						starAt(level, new Vec3(c.x + Math.cos(a) * 11, floorY(), c.z + Math.sin(a) * 11), 26, dmg(7), 2.2);
					}
				}
			}
			if (t > IMPACT && t < IMPACT + 30 && t % 5 == 0) p(level, Dragons.VOID_MOTE, position().add(0, 1.5, 0), 4, 2.5, 0.05);
			if (t == IMPACT + 12) sound(level, Dragons.ENDER_GROWL, 3.0F, 0.85F);
		}
	}

	/** Hovers out of reach and spits comets at the players (phase 2: two a spit); they land on marked spots. */
	private class Comets extends AirMove {
		private static final int LAUNCH = 8, SINK = 84, LAND = 100, FLIGHT = 16;
		private static final int[] SPITS = { 32, 48, 64 };
		private Vec3 anchor;
		Comets() { super("comets", COMETS, 108, 320); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 10 ? 14 : 5; }
		@Override public float turnRate(int t) { return t < SINK ? 7 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			Vec3 back = position().subtract(target != null ? target.position() : at(10, 0, 0)).multiply(1, 0, 1);
			back = back.lengthSqr() < 1 ? forward().scale(-1) : back.normalize();
			anchor = spotAt(position().add(back.scale(4)), 33);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == LAUNCH) takeoff(level);
			if (t > LAUNCH && t < SINK) {
				flyTo(new Vec3(anchor.x, floorY() + 9.5 + Math.sin(t * 0.2) * 0.4, anchor.z), 0.15, 0.8);
				if (t % 10 == 0) sound(level, Dragons.ENDER_WINGS, 4.0F, 0.7F);
			}
			for (int s : SPITS) {
				Vec3 mouth = at2(6.4, 7.2, 0);
				if (t > s - 7 && t < s) gather(level, mouth);
				if (t == s) {
					LivingEntity e = target != null ? target : anyone(level, null);
					if (e != null) cometAt(level, mouth, e.position().add(random.nextGaussian() * 0.8, 0, random.nextGaussian() * 0.8), FLIGHT, dmg(7), 2.4);
					if (phase() >= 2) {
						LivingEntity o = anyone(level, e);
						if (o != null) cometAt(level, mouth, o.position().add(random.nextGaussian() * 2, 0, random.nextGaussian() * 2), FLIGHT + 4, dmg(7), 2.4);
					}
				}
			}
			if (t >= SINK && t < LAND) {
				Vec3 land = new Vec3(getX(), floorY(), getZ());
				setDeltaMovement(land.subtract(position()).scale(1.0 / Math.max(1, LAND - t)));
			}
			if (t == LAND) touchdown(level, 4);
		}
	}

	// --- portals (1.22.0) ---------------------------------------------------------------------------------------------

	/** Yaw (Minecraft's: 0 = south) of the way from a to b. */
	private static float yawOf(Vec3 a, Vec3 b) {
		return (float) (Mth.atan2(b.z - a.z, b.x - a.x) * Mth.RAD_TO_DEG) - 90.0F;
	}

	/**
	 * Keeps the chunks round {@code at} loaded and ticking for 2 s (an ender pearl's ticket), for where it goes off the
	 * island (the courses' show): only the island is force-loaded, and a dragon moved into chunks no player has loaded
	 * was unloaded with them, which ended the fight ("lost its dragon").
	 */
	private static void keep(ServerLevel level, Vec3 at) {
		level.getChunkSource().addTicketWithRadius(net.minecraft.server.level.TicketType.ENDER_PEARL,
				net.minecraft.world.level.ChunkPos.containing(BlockPos.containing(at)), 3);
	}

	/**
	 * Wormhole: a portal tears open in front of it and it hurtles in (the zoom); a portal opens over a spot near its
	 * target, its rim marked on the floor, and a second later it bursts out of it with a blast of air that shoves (no
	 * damage). Its way round a pillar or out of a corner, and the way to a climber's pillar.
	 */
	private class Wormhole extends Move implements Cloaking {
		private static final int OPEN = 2, ENTER = 8, EXIT_OPEN = 12, BURST_OUT = 34, LEN = 46;
		private Vec3 dest, exit;
		private float exitYaw;
		Wormhole() { super("wormhole", RIFT, LEN, 100); }
		@Override public int animOffset() { return SINK - ENTER; }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			if (t == null) return 0;
			if (onPillar(t) || pillarBetween(position(), t.position(), KEEP_GROUND)) return 45;
			int w = d >= 16 ? 30 : 10;
			return phase() >= 2 ? w + 6 : w;
		}
		@Override public float turnRate(int t) { return t < OPEN ? 8 : 0; }
		@Override public boolean gone(int t) { return t >= ENTER && t < BURST_OUT; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			dest = null;
			exit = null;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 0) sound(level, Dragons.ENDER_GROWL, 3.0F, 0.75F);
			if (t == OPEN) portal(level, at2(4.0, 3.0, 0), 4.6F, getYRot(), 0.0F, ENTER + 8);
			if (t > OPEN && t < ENTER) setDeltaMovement(forward().scale(0.8).add(0, getDeltaMovement().y, 0));
			if (t == ENTER) {
				zoom(level, at2(3.0, 3.0, 0));
				LivingEntity e = target != null ? target : anyone(level, null);
				Vec3 aim = e != null ? e.position() : home();
				Vec3 to;
				Col c = e != null ? pillarUnder(e) : null;
				if (c != null) {
					// to the foot of the climber's pillar, on the island's side
					Vec3 d = home().subtract(c.x, home().y, c.z).multiply(1, 0, 1);
					d = d.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : d.normalize();
					to = new Vec3(c.x + d.x * (KEEP_GROUND + 2.5), floorY(), c.z + d.z * (KEEP_GROUND + 2.5));
				} else {
					// flanking it: round its target from where it was
					double a = Math.atan2(getZ() - aim.z, getX() - aim.x) + (random.nextBoolean() ? 1 : -1) * (1.6 + random.nextDouble());
					to = aim.add(Math.cos(a) * 9.0, 0, Math.sin(a) * 9.0);
				}
				to = spotAt(to, 32);
				for (int k = 0; k < 4; k++) {
					boolean crowded = false;
					for (LivingEntity o : candidates(level)) if (Math.hypot(o.getX() - to.x, o.getZ() - to.z) < 4.5) crowded = true;
					if (!crowded) break;
					to = spotAt(to.add(random.nextGaussian() * 4, 0, random.nextGaussian() * 4), 32);
				}
				dest = new Vec3(to.x, floorY(), to.z);
				exitYaw = yawOf(dest, aim);
			}
			if (t == ENTER + 2 && dest != null) {
				setPos(dest.x, dest.y, dest.z);
				face(exitYaw);
				setDeltaMovement(Vec3.ZERO);
			}
			if (t == EXIT_OPEN && dest != null) {
				exit = dest.add(0, 3.2, 0);
				portal(level, exit, 4.6F, exitYaw, 0.0F, BURST_OUT - EXIT_OPEN + 8);
			}
			if (t > EXIT_OPEN && t < BURST_OUT && dest != null) {
				if (t % 2 == 0) ring(level, dest, 4.5, 24, t >= BURST_OUT - 8 ? WARN_LOCKED : WARN);
				p(level, Dragons.VOID_MOTE, exit, 2, 2.0, 0.05);
			}
			if (t == BURST_OUT && dest != null) {
				animate(RIFT, OUT - 1);
				zoom(level, exit);
				roar(level, 4.0F);
				radial(level, Dragons.VOID_PUFF, dest.add(0, 0.5, 0), 24, 0.6, 0.05);
				for (LivingEntity o : near(level, dest.add(0, 1, 0), 5.5)) {
					Vec3 dir = new Vec3(o.getX() - dest.x, 0, o.getZ() - dest.z);
					dir = dir.lengthSqr() < 1.0E-4 ? forward() : dir.normalize();
					fling(o, dir.x * 1.1, 0.35, dir.z * 1.1);
					throwNow(o);
				}
			}
			if (t > BURST_OUT && t < BURST_OUT + 5) setDeltaMovement(forward().scale(0.5).add(0, getDeltaMovement().y, 0));
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			dest = null;
			exit = null;
		}
	}

	/**
	 * Coil: someone climbs a pillar, so it takes off and swings round the pillar at their height, breathing the void at
	 * the ramp for 3.5 s; the beam stops at blocks, so the pillar's core is the only cover (keep it between you). It
	 * gathers for a second before it breathes. Then it lands clear of the pillar.
	 */
	private class Coil extends Move {
		private static final int LAUNCH = 4, ARRIVE = 30, BREATHE = 50, SWEEP = 70, LAND = 22;
		private static final float PITCH = 10.0F;
		private static final double ORBIT = VoidArena.RAMP_OUT + 6.87 * SIZE + 2.6;
		private Col col;
		private double a0, dir;
		private LivingEntity climber;
		private Vec3 land;
		private float baseY;
		Coil() { super("coil", SOAR, BREATHE + SWEEP + LAND + 6, 300); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			return t != null && onPillar(t) && t.getY() > floorY() + 4 ? 40 : 0;
		}
		@Override public float turnRate(int t) { return 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			climber = target;
			col = target != null ? pillarUnder(target) : null;
			if (col == null) {
				// nobody up a pillar (forced): the nearest one
				double bd = Double.MAX_VALUE;
				for (Col c : cols()) {
					double d = Math.hypot(c.x - getX(), c.z - getZ());
					if (d < bd) {
						bd = d;
						col = c;
					}
				}
			}
			land = null;
			if (col == null) return;
			double ca = climber != null ? Math.atan2(climber.getZ() - col.z, climber.getX() - col.x) : 0.0;
			dir = random.nextBoolean() ? 1.0 : -1.0;
			// starts well round from the climber and sweeps through where they stand
			a0 = ca - dir * 2.6;
			baseY = (float) (climber != null ? climber.getY() : floorY() + 12);
		}
		private Vec3 orbitAt(double a, double y) {
			return new Vec3(col.x + Math.cos(a) * ORBIT, y, col.z + Math.sin(a) * ORBIT);
		}
		private double height() {
			if (climber != null && climber.isAlive()) baseY += (float) ((climber.getY() - baseY) * 0.06);
			// the beam level with the climber's chest where it meets the pillar
			double drop = (ORBIT - 6.87 * SIZE) * Math.tan(PITCH * Mth.DEG_TO_RAD);
			return Math.max(floorY() + 2.0, baseY + 1.0 + drop - MOUTH_UP);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (col == null) {
				moveTick = length - 1;
				return;
			}
			if (t == 1) sound(level, Dragons.ENDER_GROWL, 3.5F, 0.8F);
			if (t == LAUNCH) {
				takeoff(level);
				noPhysics = true;
			}
			if (t > LAUNCH && t < BREATHE) {
				Vec3 at = orbitAt(a0, height());
				flyTo(at, t < ARRIVE ? 0.16 : 0.3, 1.6);
				turnTo(t < ARRIVE ? at : new Vec3(col.x, at.y, col.z), 12);
				if (t % 8 == 0) sound(level, Dragons.ENDER_WINGS, 4.0F, 0.75F);
			}
			if (t == ARRIVE) {
				soundAt(level, at2(5.8, 4.4, 0), Dragons.ENDER_SWELL, 5.0F, 1.0F);
				sound(level, Dragons.ENDER_CHARGE, 3.5F, 0.8F);
			}
			if (t >= ARRIVE && t < BREATHE) gather(level, at(MOUTH_FWD, MOUTH_UP, 0));
			if (t >= BREATHE && t < BREATHE + SWEEP) {
				double k = (t - BREATHE) / (double) SWEEP;
				double a = a0 + dir * k * Mth.TWO_PI * 0.85;
				Vec3 at = orbitAt(a, height());
				setDeltaMovement(at.subtract(position()));
				face(yawOf(at, new Vec3(col.x, at.y, col.z)));
				breath(MOUTH_FWD, MOUTH_UP, PITCH);
				if (t == BREATHE) sound(level, Dragons.ENDER_BLAST, 4.5F, 0.95F);
				float r = getYRot() * Mth.DEG_TO_RAD, pr = PITCH * Mth.DEG_TO_RAD;
				Vec3 beam = new Vec3(-Mth.sin(r) * Mth.cos(pr), -Mth.sin(pr), Mth.cos(r) * Mth.cos(pr));
				Vec3 mouth = at(MOUTH_FWD, MOUTH_UP, 0);
				Vec3 end = beamEnd(level, mouth, beam, BEAM_MAX);
				if (t % 2 == 0) for (LivingEntity e : alongBeam(level, mouth, end, 1.7)) voidHit(level, e, dmg(3.5F));
				if (t % 6 == 0) p(level, Dragons.VOID_PUFF, end, 2, 0.4, 0.04);
			}
			if (t == BREATHE + SWEEP) {
				stopBreath();
				roar(level, 5.0F);
				Vec3 away = new Vec3(getX() - col.x, 0, getZ() - col.z);
				away = away.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : away.normalize();
				land = spotAt(new Vec3(col.x, floorY(), col.z).add(away.scale(ORBIT + 2.0)).lerp(home(), 0.3), 31);
				land = new Vec3(land.x, floorY(), land.z);
			}
			if (t > BREATHE + SWEEP && land != null) {
				int left = BREATHE + SWEEP + LAND - t;
				setDeltaMovement(land.subtract(position()).scale(1.0 / Math.max(1, left)));
				turnTo(land, 10);
				if (left <= 0) {
					setPos(land.x, land.y, land.z);
					touchdown(level, 5);
					moveTick = length - 1;
				}
			}
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			stopBreath();
			noPhysics = false;
			setFlying(false);
			if (land != null && position().distanceTo(land) > 1.0) setPos(land.x, land.y, land.z);
			col = null;
			climber = null;
		}
	}

	/**
	 * Portal run: it takes off into a portal and bursts out of another low over the island's edge, tearing straight
	 * across the island breathing the void down along a line marked on the floor 1.1 s ahead, and into a portal on the
	 * far side; two passes (phase 2: three), each on a new line between the pillars; then out over a clear spot and down.
	 * No projectiles: the breath and its pools.
	 */
	private class PortalRun extends AirMove implements Cloaking {
		private static final int CLIMB = 6, ENTER = 22, TELL = 22, CROSS = 30, GAP = 10, PASS = TELL + CROSS + GAP, EXIT = 16, DROP = 20;
		private static final float PITCH = 52.0F, FWD = 6.6F * SIZE, UP = 1.8F * SIZE;
		private static final double HALF = 31.0;
		private final int passes;
		private final Vec3[] from, to;
		private Vec3 land;
		PortalRun(int passes) {
			super(passes > 2 ? "portalrun3" : "portalrun", STRAFE, ENTER + passes * PASS + EXIT + DROP + 4, 320);
			this.passes = passes;
			this.from = new Vec3[passes];
			this.to = new Vec3[passes];
		}
		private int finalOut() { return ENTER + passes * PASS + EXIT; }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 8 ? 16 : 9; }
		@Override public float turnRate(int t) { return t < CLIMB ? 7 : 0; }
		@Override public boolean gone(int t) {
			if (t < ENTER || t >= finalOut()) return false;
			int s = (t - ENTER) % PASS;
			return t >= ENTER + passes * PASS || s < TELL || s >= TELL + CROSS;
		}
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			// lines through the middle between the pillars (30 degrees off them), a different one each pass
			int last = -1;
			Vec3 h = home();
			double cruise = floorY() + 7.0;
			for (int i = 0; i < passes; i++) {
				int k;
				do k = random.nextInt(6); while (k == last || last >= 0 && (k + 3) % 6 == last);
				last = k;
				double a = (30 + 60 * k) * Mth.DEG_TO_RAD;
				from[i] = new Vec3(h.x - Math.cos(a) * HALF, cruise, h.z - Math.sin(a) * HALF);
				to[i] = new Vec3(h.x + Math.cos(a) * HALF, cruise, h.z + Math.sin(a) * HALF);
			}
			Vec3 l = spot(level, 0.3);
			l = spotAt(l, 30);
			land = new Vec3(l.x, floorY(), l.z);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 1) sound(level, Dragons.ENDER_GROWL, 3.5F, 0.85F);
			if (t == CLIMB) {
				takeoff(level);
				noPhysics = true;
			}
			if (t > CLIMB && t < ENTER) {
				setDeltaMovement(forward().scale(0.35).add(0, (floorY() + 10 - getY()) * 0.15, 0));
				if (t == ENTER - 8) portal(level, at2(6.0, 3.0, 0).add(0, 1.0, 0), 4.8F, getYRot(), 0.0F, 14);
			}
			if (t == ENTER) zoom(level, at2(4.0, 3.0, 0));
			for (int i = 0; i < passes; i++) {
				int s0 = ENTER + i * PASS, s = t - s0;
				if (s < 0 || s >= PASS) continue;
				Vec3 a = from[i], z = to[i];
				Vec3 dir = z.subtract(a).normalize();
				float yaw = yawOf(a, z);
				if (s == 0) {
					setPos(a.x, a.y, a.z);
					face(yaw);
					setDeltaMovement(Vec3.ZERO);
					portal(level, a.add(0, 2.6, 0), 4.8F, yaw, 0.0F, TELL + 10);
					if (i == 0) chord(level, home().add(0, 8, 0), 5.0F);
				}
				if (s < TELL) {
					// the line it will burn, marked on the floor (white for the last 0.4 s)
					if (s % 3 == 0) {
						boolean lock = s >= TELL - 8;
						for (double d = 4; d < HALF * 2 - 2; d += 2.5) {
							Vec3 q = a.add(dir.scale(d));
							Vec3 g = new Vec3(q.x, floorY() + 0.25, q.z);
							level.sendParticles(lock ? WARN_LOCKED : WARN, true, true, g.x, g.y, g.z, 1, 0.5, 0, 0.5, 0);
						}
					}
					continue;
				}
				if (s == TELL) {
					animate(STRAFE, 26);
					zoom(level, a.add(0, 2.6, 0));
					roar(level, 4.0F);
					sound(level, Dragons.ENDER_BLAST, 4.5F, 1.05F);
				}
				if (s >= TELL && s < TELL + CROSS) {
					double k = (s - TELL + 1) / (double) CROSS;
					Vec3 at = a.lerp(z, k);
					setDeltaMovement(at.subtract(position()));
					face(yaw);
					breathDown(level, t, FWD, UP, PITCH);
					if (s == TELL + CROSS - 8) portal(level, z.add(0, 2.6, 0), 4.8F, yaw, 0.0F, 14);
					if (s % 4 == 0) p(level, Dragons.VOID_STAR, at2(-2, 3.6, 0), 3, 2.0, 0.1);
				}
				if (s == TELL + CROSS) {
					stopBreath();
					zoom(level, z.add(0, 2.6, 0));
					setDeltaMovement(Vec3.ZERO);
				}
			}
			int out = ENTER + passes * PASS;
			if (t == out && land != null) {
				Vec3 over = land.add(0, 9.0, 0);
				setPos(over.x, over.y, over.z);
				setDeltaMovement(Vec3.ZERO);
				LivingEntity e = target != null ? target : anyone(level, null);
				face(e != null ? yawOf(over, e.position()) : getYRot());
				portal(level, over.add(0, 2.5, 0), 4.8F, getYRot(), 75.0F, EXIT + 8);
				ring(level, land, 5.0, 28, WARN);
			}
			if (t > out && t < finalOut() && land != null && t % 2 == 0) ring(level, land, 5.0, 28, t >= finalOut() - 8 ? WARN_LOCKED : WARN);
			if (t == finalOut() && land != null) {
				animate(DIVE, 52);
				zoom(level, position().add(0, 3, 0));
			}
			if (t > finalOut() && land != null) {
				int left = finalOut() + DROP - t;
				setDeltaMovement(land.subtract(position()).scale(1.0 / Math.max(1, left)));
				if (left <= 0) {
					setPos(land.x, land.y, land.z);
					touchdown(level, 6);
					for (LivingEntity e : near(level, land.add(0, 1, 0), 5.0)) hit(level, e, dmg(8), 1.2, 0.4, land);
					moveTick = length - 1;
				}
			}
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			super.end(b, level);
			noPhysics = false;
			if (land != null && position().distanceTo(land) > 1.0 && !isDeadOrDying()) setPos(land.x, land.y, land.z);
		}
	}

	/**
	 * Portal barrage: it climbs high over the island, roars, and portals tear open round it in the air facing in; out of
	 * each comes a volley of void stars at the players, each landing on a spot marked 1.1 s ahead (phase 2: more portals,
	 * more volleys). Then the portals snap shut and it comes down.
	 */
	private class PortalBarrage extends AirMove {
		private static final int LAUNCH = 6, CALL = 20, OPEN = 24, FIRE = 44, STAGGER = 5, VOLLEY = 22, FLIGHT = 22;
		private final List<Vec3> mouths = new ArrayList<>();
		private Vec3 anchor;
		private int volleys;
		PortalBarrage() { super("barrage", COMETS, 170, 340); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 8 ? 14 : 9; }
		@Override public float turnRate(int t) { return t < LAUNCH ? 7 : 0; }
		private int lastShot() { return FIRE + (mouths.size() - 1) * STAGGER + (volleys - 1) * VOLLEY; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			mouths.clear();
			Vec3 s = spotAt(position().lerp(home(), 0.4), 24);
			anchor = new Vec3(s.x, floorY() + 15.0, s.z);
			int n = phase() >= 2 ? 6 : 4;
			volleys = phase() >= 2 ? 3 : 2;
			Vec3 h = home();
			int k0 = random.nextInt(6);
			for (int i = 0; i < n; i++) {
				double a = (30 + 60 * ((k0 + i * (n == 4 ? 1 : 1)) % 6)) * Mth.DEG_TO_RAD + random.nextGaussian() * 0.08;
				double r = 18 + random.nextDouble() * 12;
				mouths.add(new Vec3(h.x + Math.cos(a) * r, floorY() + 10 + random.nextDouble() * 6, h.z + Math.sin(a) * r));
			}
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 1) sound(level, Dragons.ENDER_GROWL, 3.5F, 0.9F);
			if (t == LAUNCH) {
				takeoff(level);
				noPhysics = true;
			}
			int down = lastShot() + 18;
			if (t > LAUNCH && t < down) {
				flyTo(anchor.add(0, Math.sin(t * 0.18) * 0.5, 0), 0.14, 1.0);
				if (target != null) turnTo(target.position(), 6);
				if (t % 9 == 0) sound(level, Dragons.ENDER_WINGS, 4.0F, 0.7F);
			}
			if (t == CALL) {
				animate(SINGULARITY, 0);
				roar(level, 6.0F);
				chord(level, position().add(0, 4, 0), 6.0F);
			}
			for (int i = 0; i < mouths.size(); i++) {
				Vec3 m = mouths.get(i);
				if (t == OPEN + i * 3) portal(level, m, 3.4F, yawOf(m, home()), 0.0F, lastShot() - OPEN + 14);
				for (int v = 0; v < volleys; v++) {
					int at = FIRE + i * STAGGER + v * VOLLEY;
					if (t > at - 6 && t < at) p(level, Dragons.VOID_MOTE, m, 3, 1.6, 0.05);
					if (t != at) continue;
					Vec3 aim;
					if (v % 2 == 0) {
						LivingEntity e = anyone(level, target);
						aim = e != null ? e.position().add(random.nextGaussian() * 0.8, 0, random.nextGaussian() * 0.8) : spot(level, 1.0);
					} else aim = spot(level, 0.3);
					cometAt(level, m, aim, FLIGHT, dmg(6), 2.2);
					p(level, FLASH, m, 1, 0, 0);
					p(level, Dragons.VOID_PUFF, m, 4, 0.8, 0.05);
				}
			}
			if (t == lastShot() + 10) for (Vec3 m : mouths) soundAt(level, m, Dragons.ENDER_PORTAL_CLOSE, 3.5F, 0.9F + random.nextFloat() * 0.2F);
			if (t >= down) {
				Vec3 l = new Vec3(getX(), floorY(), getZ());
				int left = down + 18 - t;
				setDeltaMovement(l.subtract(position()).scale(1.0 / Math.max(1, left)));
				if (left <= 0) {
					touchdown(level, 5);
					moveTick = length - 1;
				}
			}
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			super.end(b, level);
			noPhysics = false;
			mouths.clear();
		}
	}

	// --- the eclipse ----------------------------------------------------------------------------------------------

	/** Roars and climbs over the middle of the island; then the hold, then the dive. */
	private class EclipseStart extends Move {
		private static final int LAUNCH = 6;
		EclipseStart() { super("eclipse", SOAR, 30, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public float turnRate(int t) { return t < LAUNCH ? 7 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			flight.clear();
			flight.addAll(List.of(hold, plunge));
			eclipseAt = Integer.MAX_VALUE; // the next one is timed from the landing
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 1) roar(level, 5.0F);
			if (t == LAUNCH) {
				takeoff(level);
				noPhysics = true;
			}
			if (t > LAUNCH) {
				Vec3 h = home(), goal = new Vec3(h.x, floorY() + 16, h.z);
				flyTo(goal, 0.16, 1.6);
				turnTo(goal.add(0, 0, -1), 10);
				if (t % 8 == 0) sound(level, Dragons.ENDER_WINGS, 4.5F, 0.65F);
			}
		}
	}

	/**
	 * Hangs over the middle and opens a great singularity on the floor below: for 4.7 s it drags the whole island in
	 * (its heart hurts), stars fall round the edge (stay between the two), phase 2 a ring of tears opens across the way;
	 * then it collapses.
	 */
	private class EclipseHold extends Move {
		private static final int OPEN = 6, LIFE = 94;
		EclipseHold() { super("hold", ECLIPSE, 100, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			if (!isFlying()) takeoff(level);
			noPhysics = true;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 h = home();
			flyTo(new Vec3(h.x, floorY() + 16 + Math.sin(t * 0.15) * 0.5, h.z), 0.12, 0.6);
			if (target != null) turnTo(target.position(), 4);
			Vec3 core = new Vec3(h.x, floorY() + 3.0, h.z);
			if (t == 1) {
				roar(level, 7.0F);
				soundAt(level, core, Dragons.ENDER_HUM, 6.0F, 0.5F);
			}
			if (t < OPEN) for (int i = 0; i < 4; i++) {
				Vec3 from = core.add(random.nextGaussian() * 6, random.nextGaussian() * 2, random.nextGaussian() * 6);
				pv(level, Dragons.VOID_MOTE, from, core.subtract(from).scale(0.12));
			}
			if (t == OPEN) hole(level, core, 4.6F, 45.0F, 0.075F, LIFE, 3.8, dmg(5), 8.5, dmg(10), false);
			int every = phase() >= 2 ? 3 : 5;
			if (t >= 20 && t <= 84 && (t - 20) % every == 0) {
				double a = random.nextDouble() * Mth.TWO_PI, r = 22 + random.nextDouble() * 12;
				Vec3 s = inArena(h.add(Math.cos(a) * r, 0, Math.sin(a) * r), 35);
				starAt(level, s, STAR_WARN, dmg(7), 2.4);
			}
			if (t == 14 && phase() >= 2) {
				List<Vec3> ring = new ArrayList<>();
				double off = random.nextDouble() * Mth.TWO_PI;
				for (int i = 0; i < 26; i++) {
					if (i % 4 == 3) continue; // gaps to cross by
					double a = off + i * Mth.TWO_PI / 26;
					ring.add(h.add(Math.cos(a) * 14, 0, Math.sin(a) * 14));
				}
				tear(level, ring, 1.6, 30, 80);
			}
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			stopBreath();
		}
	}

	// --- crystal trials: waiting while the players are away ----------------------------------------------------------

	/** A Leap or Archer trial began: it breaks off whatever it was doing and rises to wait over the island. */
	void beginTrialWait(ServerLevel level) {
		flight.clear();
		if (current != null) current.end(this, level);
		play(level, trialWait, null);
	}

	/**
	 * While everyone is out on a trial course (1.22.0: a show for them; untouchable and harmless all the while): it rises,
	 * goes through a portal and comes out beside the course, circles it well clear of the jumps and the targets (a slow
	 * climb and dip, a swoop now and then), and tears a great rift open in the sky beyond the course that stays open while
	 * they run; then roars at the sky, breathes the void upward, blinks through portals from one side to the other. When
	 * they are back it closes the tear, goes through a portal and comes out over the island, glides down and roars.
	 */
	private class TrialWait extends Move implements Cloaking {
		private static final int RISE = 26, TEAR_AT = 130, TRICK = 160, LAND_TICKS = 34;
		/** How far out it circles the runners on the Leap. */
		private static final double LEAP_ORBIT = 30.0;
		private int stage, stageAt;
		private boolean gone, torn, archer;
		private Vec3 centre, tearAt, island;
		private double rx, rz, ang, spin;
		private float tearYaw;
		TrialWait() { super("trialwait", SOAR, 20 * 60 * 10, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public float turnRate(int t) { return 0; }
		@Override public boolean gone(int t) { return gone; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			stopBreath();
			stage = 0;
			stageAt = 0;
			gone = false;
			torn = false;
			island = null;
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			roar(level, 5.0F);
			BlockPos o = fight != null ? fight.origin() : BlockPos.containing(home());
			archer = trials.active() != null && trials.active().kind == net.season6.dragons.arena.Trial.Kind.ARCHER;
			net.minecraft.world.phys.AABB box = archer ? TrialCourses.archerBounds(o) : TrialCourses.leapBounds(o);
			double cx = (box.minX + box.maxX) / 2, cz = (box.minZ + box.maxZ) / 2;
			if (archer) {
				// out beyond the targets, never in the line of fire; the tear behind it
				centre = new Vec3(cx, box.maxY + 14, box.minZ - 40);
				rx = 30;
				rz = 20;
				tearAt = new Vec3(cx, box.maxY + 26, box.minZ - 72);
				tearYaw = 0.0F;
			} else {
				// round the runners (it follows them along the course, see show); the tear to the west of the course's middle,
				// facing it, so it stays in sight from the start to the finish
				BlockPos s = TrialCourses.leapStart(o);
				centre = new Vec3(s.getX() + 0.5, s.getY() + 12, s.getZ() - 6.5);
				rx = rz = LEAP_ORBIT;
				tearAt = new Vec3(box.minX - 42, box.maxY + 22, cz);
				tearYaw = 90.0F;
			}
			ang = random.nextDouble() * Mth.TWO_PI;
			spin = random.nextBoolean() ? 1.0 : -1.0;
		}
		private Vec3 orbit(double a, double y) {
			return new Vec3(centre.x + Math.cos(a) * rx, y, centre.z + Math.sin(a) * rz);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 h = home();
			boolean waiting = trials.waiting();
			int k = t - stageAt;
			switch (stage) {
				case 0 -> {
					flyTo(new Vec3(h.x, floorY() + 18, h.z), 0.1, 0.9);
					face(getYRot() + 1.5F);
					if (t % 10 == 0) sound(level, Dragons.ENDER_WINGS, 3.0F, 0.6F);
					if (t == RISE - 8) portal(level, at2(5.0, 3.5, 0).add(0, 1.0, 0), 5.0F, getYRot(), 0.0F, 16);
					if (t >= RISE || !waiting && t > 2) {
						zoom(level, at2(3.0, 3.0, 0));
						gone = true;
						stage = waiting ? 1 : 3;
						stageAt = t;
					}
				}
				case 1 -> {
					if (!waiting) {
						stage = 3;
						stageAt = t;
						break;
					}
					if (k == 0) keep(level, orbit(ang, centre.y));
					if (k == 10) {
						Vec3 p = orbit(ang, centre.y);
						setPos(p.x, p.y, p.z);
						setDeltaMovement(Vec3.ZERO);
						face(yawOf(p, orbit(ang + spin * 0.3, centre.y)));
						portal(level, p.add(0, 3.0, 0), 5.5F, getYRot() + 180.0F, 0.0F, 30);
					}
					if (k >= 24) {
						gone = false;
						animate(SOAR, 0);
						zoom(level, position().add(0, 3.0, 0));
						roar(level, 6.0F);
						stage = 2;
						stageAt = t;
					}
				}
				case 2 -> {
					if (k % 10 == 0) keep(level, position());
					show(level, k);
					if (!waiting) {
						stopBreath();
						if (torn) fx(level, new VoidPayload(VoidPayload.TEAR, tearAt.x, tearAt.y, tearAt.z, 0.0F, 0.0F, 0.0F, 1, 0));
						if (!gone) {
							portal(level, at2(5.0, 3.5, 0).add(0, 1.0, 0), 5.0F, getYRot(), 0.0F, 14);
							zoom(level, at2(3.0, 3.0, 0));
						}
						gone = true;
						stage = 3;
						stageAt = t;
					}
				}
				case 3 -> {
					if (k == 8) {
						Vec3 s = spotAt(h.add(random.nextGaussian() * 6, 0, random.nextGaussian() * 6), 14);
						island = new Vec3(s.x, floorY(), s.z);
						Vec3 over = island.add(0, 16.0, 0);
						setPos(over.x, over.y, over.z);
						setDeltaMovement(Vec3.ZERO);
						LivingEntity e = anyone(level, null);
						face(e != null ? yawOf(over, e.position()) : getYRot());
						portal(level, over.add(0, 3.0, 0), 5.5F, getYRot(), 60.0F, 26);
					}
					if (k >= 22 && island != null) {
						gone = false;
						animate(SOAR, 0);
						zoom(level, position().add(0, 3.0, 0));
						stage = 4;
						stageAt = t;
					}
				}
				default -> {
					if (island == null) island = new Vec3(h.x, floorY(), h.z);
					int left = LAND_TICKS - k;
					setDeltaMovement(island.subtract(position()).scale(1.0 / Math.max(1, left)));
					if (k % 8 == 0) sound(level, Dragons.ENDER_WINGS, 4.0F, 0.6F);
					if (left <= 0) {
						setPos(island.x, island.y, island.z);
						touchdown(level, 6);
						roar(level, 6.0F);
						moveTick = length - 1;
					}
				}
			}
		}
		/**
		 * The show over the course: circling (round the runners on the Leap, following them along, eased so it glides; beyond
		 * the targets on the Archer), the tear, then a trick every 8 s (a roar at the sky, breath at the sky, a blink).
		 */
		private void show(ServerLevel level, int k) {
			if (!archer) {
				Vec3 runners = trials.runnersAt(level);
				if (runners != null) {
					Vec3 want = new Vec3(runners.x, runners.y + 12.0, runners.z - 6.0);
					centre = centre.add(want.subtract(centre).scale(0.025));
				}
			}
			double r = (rx + rz) / 2;
			ang += spin * 0.85 / r;
			double y = centre.y + 5.0 * Math.sin(k * 0.025);
			int sw = k % 420;
			if (sw > 300) y -= 9.0 * Math.sin((sw - 300) / 120.0 * Math.PI); // a swoop down past the course
			Vec3 at = orbit(ang, y);
			if (!gone) {
				flyTo(at, 0.35, 1.4);
				turnTo(orbit(ang + spin * 0.3, y), 6);
				if (k % 10 == 0) sound(level, Dragons.ENDER_WINGS, 4.0F, 0.65F);
				if (k % 3 == 0) p(level, Dragons.VOID_STAR, at2(-3, 3.6, 0), 2, 3.0, 0.05);
			}
			if (!torn && k == TEAR_AT - 36) {
				animate(SINGULARITY, 0);
				roar(level, 7.0F);
			}
			if (!torn && k == TEAR_AT) {
				torn = true;
				fx(level, new VoidPayload(VoidPayload.TEAR, tearAt.x, tearAt.y, tearAt.z, 64.0F, tearYaw, 28.0F, 20 * 60 * 6, random.nextInt()));
				soundAt(level, tearAt, Dragons.ENDER_SKY_TEAR, 12.0F, 1.0F);
				chord(level, tearAt, 8.0F);
			}
			if (k == TEAR_AT + 30) animate(SOAR, 0);
			if (!torn || k < TEAR_AT + 60) return;
			int c = (k - TEAR_AT - 60) % TRICK, which = (k - TEAR_AT - 60) / TRICK % 3;
			switch (which) {
				case 0 -> {
					if (c == 0) {
						animate(SINGULARITY, 0);
						roar(level, 6.0F);
						p(level, Dragons.VOID_STAR, at2(3.5, 8.2, 0), 20, 1.2, 0.3);
					}
					if (c == 40) animate(SOAR, 0);
				}
				case 1 -> {
					if (c == 0) {
						animate(BREATH, 8);
						sound(level, Dragons.ENDER_CHARGE, 3.5F, 0.85F);
					}
					if (c > 0 && c < 10) gather(level, at(MOUTH_FWD, MOUTH_UP, 0));
					if (c == 10) sound(level, Dragons.ENDER_BLAST, 5.0F, 0.9F);
					if (c >= 10 && c < 46) breath(MOUTH_FWD, MOUTH_UP, -38.0F);
					if (c == 46) {
						stopBreath();
						animate(SOAR, 0);
					}
				}
				default -> {
					if (c == 0) {
						portal(level, at2(5.0, 3.5, 0).add(0, 1.0, 0), 5.0F, getYRot(), 0.0F, 14);
					}
					if (c == 6) {
						zoom(level, at2(3.0, 3.0, 0));
						gone = true;
					}
					if (c == 14) {
						ang += Math.PI * (0.6 + random.nextDouble() * 0.5);
						Vec3 p = orbit(ang, centre.y);
						keep(level, p);
						setPos(p.x, p.y, p.z);
						setDeltaMovement(Vec3.ZERO);
						face(yawOf(p, orbit(ang + spin * 0.3, centre.y)));
						portal(level, p.add(0, 3.0, 0), 5.5F, getYRot() + 180.0F, 0.0F, 20);
					}
					if (c == 26) {
						gone = false;
						animate(SOAR, 0);
						zoom(level, position().add(0, 3.0, 0));
						roar(level, 5.0F);
					}
				}
			}
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			stopBreath();
			if (torn) fx(level, new VoidPayload(VoidPayload.TEAR, tearAt.x, tearAt.y, tearAt.z, 0.0F, 0.0F, 0.0F, 1, 0));
			torn = false;
			gone = false;
			noPhysics = false;
			setFlying(false);
			Vec3 h = home();
			if (stage < 4 || island == null) setPos(h.x, floorY(), h.z);
			// the eclipse and its air attacks not straight away after it lands
			eclipseAt = Math.max(eclipseAt, tickCount + 240);
			airReadyAt = Math.max(airReadyAt, tickCount + 100);
		}
	}

	// --- phase change: the collapse ------------------------------------------------------------------------------

	private class PhaseChange extends Move {
		PhaseChange() { super("phase", PHASE, PHASE_TICKS, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			stopBreath();
			stars.clear();
			patches.clear();
			for (Iterator<Hole> it = holes.iterator(); it.hasNext(); ) {
				it.next();
				it.remove();
			}
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 h = home();
			Vec3 sky = new Vec3(h.x, floorY() + 12, h.z);
			Vec3 chest = at2(1.2, 3.4, 0);
			if (t == 4) {
				takeoff(level);
				noPhysics = true;
			}
			if (t > 4 && t < DIVE_AT) {
				flyTo(sky.add(0, t >= CHANNEL_START && t < BURST ? Math.sin(t * 0.25) * 0.3 : 0, 0), 0.12, 1.0);
				turnTo(target != null ? target.position() : h, 3);
			}
			if (t == SUMMON) {
				roar(level, 8.0F);
				soundAt(level, sky, Dragons.ENDER_CHIME, 6.0F, 0.5F);
			}
			if (t == CHANNEL_START) {
				hole(level, chest, 3.2F, 60.0F, 0.05F, BURST - CHANNEL_START, 3.6, dmg(4), 0, 0, true);
				soundAt(level, chest, Dragons.ENDER_HUM, 8.0F, 0.45F);
			}
			if (t > CHANNEL_START && t < CHANNEL_END) {
				// the light of the island drawn into it
				for (int i = 0; i < 3; i++) {
					double a = random.nextDouble() * Mth.TWO_PI, r = 10 + random.nextDouble() * 26;
					Vec3 from = new Vec3(h.x + Math.cos(a) * r, floorY() + 0.5 + random.nextDouble() * 3, h.z + Math.sin(a) * r);
					pv(level, Dragons.VOID_STAR, from, chest.subtract(from).scale(0.05));
				}
				if (t % 8 == 0) starAt(level, spot(level, 0.4), STAR_WARN, dmg(6), 2.2);
				if (t % 20 == 0) soundAt(level, chest, Dragons.ENDER_CHIME, 4.0F, 0.5F + (t - CHANNEL_START) / 220.0F);
			}
			for (int i = 0; i < TEARS.length; i++) {
				if (t != TEARS[i]) continue;
				// two arcs of the rim break away into the void, for good
				List<Vec3> arc = new ArrayList<>();
				for (int k = 0; k < 2; k++) {
					double a0 = (i * 2 + k) * Mth.TWO_PI / 6 + random.nextDouble() * 0.5;
					if (Math.abs(Mth.wrapDegrees((a0 - Math.PI / 2) * Mth.RAD_TO_DEG)) < 20) a0 += 0.6; // not the way in
					for (double a = a0; a < a0 + 0.42; a += 0.06) arc.add(h.add(Math.cos(a) * 33.5, 0, Math.sin(a) * 33.5));
				}
				tear(level, arc, 1.6, 20, Long.MAX_VALUE);
				soundAt(level, sky, Dragons.ENDER_COLLAPSE, 6.0F, 0.6F);
			}
			if (t == CHANNEL_END) soundAt(level, chest, Dragons.ENDER_HUM, 6.0F, 0.35F);
			if (t > CHANNEL_END && t < BURST) {
				// the hush: everything held still, one last breath in
				if (t % 2 == 0) for (LivingEntity e : candidates(level)) pv(level, Dragons.VOID_MOTE, mid(e).add(random.nextGaussian() * 0.4, 0.4, random.nextGaussian() * 0.4), new Vec3(0, 0.06, 0));
			}
			if (t == BURST) {
				enterPhase(2);
				fx(level, new VoidPayload(VoidPayload.NOVA, chest.x, chest.y, chest.z, 42.0F, 0, 0, 34, random.nextInt()));
				p(level, FLASH, chest, 3, 1.0, 0);
				radial(level, Dragons.VOID_PUFF, new Vec3(h.x, floorY() + 0.5, h.z), 70, 1.3, 0.05);
				radial(level, Dragons.VOID_STAR, chest, 60, 1.6, 0.4);
				soundAt(level, chest, Dragons.ENDER_COLLAPSE, 10.0F, 0.5F);
				roar(level, 9.0F);
				for (LivingEntity e : victims(level)) {
					double d = horizontalDistance(e);
					if (d < 12) voidHit(level, e, dmg(6));
					if (d < 24) {
						Vec3 dir = new Vec3(e.getX() - h.x, 0, e.getZ() - h.z);
						dir = dir.lengthSqr() < 1.0E-4 ? forward() : dir.normalize();
						double push = 2.3 * (1.0 - d / 28.0);
						fling(e, dir.x * push, 0.6, dir.z * push);
						throwNow(e);
					}
				}
				for (int i = 0; i < 12; i++) {
					double a = i * Mth.TWO_PI / 12 + random.nextDouble() * 0.2;
					starAt(level, new Vec3(h.x + Math.cos(a) * 19, floorY(), h.z + Math.sin(a) * 19), 30, dmg(7), 2.4);
				}
			}
			if (t > BURST && t < DIVE_AT && t % 4 == 0) p(level, Dragons.VOID_PUFF, position().add(0, 3, 0), 3, 2.0, 0.04);
			if (t >= DIVE_AT && t < CRASH) {
				Vec3 land = new Vec3(h.x, floorY(), h.z);
				setDeltaMovement(land.subtract(position()).scale(1.0 / Math.max(1, CRASH - t)));
				if (t == DIVE_AT) sound(level, Dragons.ENDER_WINGS, 5.0F, 0.5F);
			}
			if (t == CRASH) {
				Vec3 c = new Vec3(h.x, floorY(), h.z);
				setPos(c.x, c.y, c.z);
				touchdown(level, 12);
				soundAt(level, c, Dragons.ENDER_COLLAPSE, 8.0F, 0.7F);
				p(level, FLASH, c.add(0, 1, 0), 1, 0, 0);
				for (LivingEntity e : near(level, c.add(0, 1, 0), 12)) hit(level, e, dmg(10), 1.8, 0.6, c);
			}
			if (t == CRASH + 14) roar(level, 8.0F);
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			noPhysics = false;
			setFlying(false);
			if (phase() < 2) enterPhase(2); // cut short (a forced move): still phase 2
			holes.removeIf(Hole::quiet);
			Vec3 h = home();
			if (position().distanceTo(new Vec3(h.x, floorY(), h.z)) > 1 && level.getBlockState(blockPosition().below()).isAir()) setPos(h.x, floorY(), h.z);
			eclipseAt = tickCount + 300;
			nextStar = level.getGameTime() + 100;
		}
	}

	// --- death --------------------------------------------------------------------------------------------------------

	/** It falls into a singularity at its own heart, shrinking to nothing, and the hole bursts. */
	@Override
	protected void onDeathStart(ServerLevel level) {
		roar(level, 8.0F);
		stars.clear();
		holes.clear();
		patches.clear();
		closeAllTears(level);
		trials.onDeath(level);
		Vec3 c = at2(0.5, 3.0, 0);
		fx(level, new VoidPayload(VoidPayload.HOLE, c.x, c.y, c.z, 2.4F, 0.0F, 0.0F, 104, random.nextInt()));
		soundAt(level, c, Dragons.ENDER_SINGULARITY, 6.0F, 0.6F);
	}

	@Override
	protected void onDeathTick(ServerLevel level, int t) {
		trials.deathTick(level);
		Vec3 c = at2(0.5, 3.0, 0);
		if (t % 4 == 0) {
			p(level, ParticleTypes.REVERSE_PORTAL, c, 20, 3.0, 0.3);
			p(level, OBSIDIAN_BITS, at2(random.nextDouble() * 8 - 4, 1 + random.nextDouble() * 3, random.nextDouble() * 4 - 2), 4, 0.6, 0.1);
		}
		if (t % 20 == 0) soundAt(level, c, Dragons.ENDER_CHIME, 4.0F, 0.5F + t * 0.008F);
		if (t == DEATH_TICKS - 5) {
			fx(level, new VoidPayload(VoidPayload.NOVA, c.x, c.y, c.z, 26.0F, 0, 0, 30, random.nextInt()));
			radial(level, Dragons.VOID_STAR, c, 60, 1.2, 0.3);
			radial(level, Dragons.VOID_PUFF, position().add(0, 0.6, 0), 40, 1.0, 0.05);
			p(level, FLASH, c, 2, 0.5, 0);
			soundAt(level, c, Dragons.ENDER_COLLAPSE, 10.0F, 0.6F);
		}
	}
}
