package net.season6.dragons.boss;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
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

	private final List<Move> phase1 = new ArrayList<>(), phase2 = new ArrayList<>();
	private final Move wake = new Wake(), phaseChange = new PhaseChange();
	private final Move eclipse = new EclipseStart(), hold = new EclipseHold(), plunge = new Dive("plunge", 16, true);
	private final TrialWait trialWait = new TrialWait();
	/** The crystal trials of its arena (1.19.0). */
	final EnderTrials trials = new EnderTrials(this);
	private int eclipseAt = Integer.MAX_VALUE;
	private long nextStar;
	/** Sunk into a rift: nothing can touch it. */
	private boolean cloaked;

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
				starfall = new Starfall(), strafe = new Strafe(), dive = new Dive(), comets = new Comets();
		phase1.addAll(List.of(bite, claw, tail, breath, rift, sing, starfall, strafe, dive, comets));
		phase2.addAll(List.of(new Bite(true), claw, tail, breath, new Rift(true), sing, starfall, strafe, dive, comets, new TearMove()));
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
		return tickCount >= eclipseAt ? eclipse : null;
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
		if (hidden(clientAction, actionTicks())) return;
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
		cloaked = current instanceof Rift r && r.isGone(moveTick);
		super.customServerAiStep(level);
		if (isRemoved()) return;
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
			if (d > 13) return 0;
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
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d <= 9.5 && angleTo(t) < 60 ? 24 : 0; }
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
			return d < 6 ? 12 : 0;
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
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 5 && d <= 24 && angleTo(t) < 50 ? 25 : 0; }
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
	private class Rift extends Move {
		private final int count;
		private Vec3 dest;
		Rift(boolean chain) {
			super(chain ? "rift3" : "rift", RIFT, chain ? 2 * RIFT_STEP + RIFT_TICKS : RIFT_TICKS, chain ? 260 : 120);
			this.count = chain ? 3 : 1;
		}
		/** Gone (inside the void) at tick t of the move. */
		boolean isGone(int t) {
			for (int i = 0; i < count; i++) {
				int s = t - i * RIFT_STEP;
				if (s >= SINK && s < OUT) return true;
			}
			return false;
		}
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 10 ? 22 : 12; }
		@Override public float turnRate(int t) { return 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			for (int i = 0; i < count; i++) {
				int s = t - i * RIFT_STEP;
				if (s < 0 || s > RIFT_TICKS) continue;
				if (s == 0) {
					if (i > 0) animate(RIFT, 0);
					sound(level, Dragons.ENDER_GROWL, 3.0F, 0.8F);
				}
				if (s == 3) rift(level, position(), 9.5F, getYRot(), SINK + 10);
				if (s < SINK) {
					setDeltaMovement(0, getDeltaMovement().y, 0);
					p(level, Dragons.VOID_PUFF, at2(0, 2.5, 0), 2, 1.5, 0.03);
				}
				if (s == SINK) {
					p(level, ParticleTypes.REVERSE_PORTAL, at2(0, 3, 0), 60, 2.0, 0.6);
					p(level, Dragons.VOID_PUFF, at2(0, 2.5, 0), 10, 1.8, 0.04);
					soundAt(level, position(), Dragons.ENDER_RIFT, 4.0F, 0.6F);
					// behind its target, facing it
					LivingEntity e = target != null ? target : anyone(level, null);
					Vec3 aim = e != null ? e.position() : home();
					Vec3 d = aim.subtract(position()).multiply(1, 0, 1);
					d = d.lengthSqr() < 1 ? forward() : d.normalize();
					Vec3 to = inArena(aim.add(d.scale(4.0 + random.nextDouble() * 2.0)), 32);
					dest = new Vec3(to.x, floorY(), to.z);
				}
				if (s == SINK + 2 && dest != null) {
					setPos(dest.x, dest.y, dest.z);
					LivingEntity e = target != null ? target : anyone(level, null);
					face(yawTo(e != null ? e.position() : home()));
				}
				if (s == OUT - 12 && dest != null) rift(level, dest, 9.5F, getYRot() + 180.0F, 24);
				if (s > OUT - 12 && s < OUT && dest != null) {
					if (s % 2 == 0) ring(level, dest, 3.5, 20, s >= OUT - 5 ? WARN_LOCKED : WARN);
					p(level, Dragons.VOID_MOTE, dest.add(0, 2, 0), 3, 1.5, 0.05);
				}
				if (s == OUT && dest != null) {
					LivingEntity e = target != null ? target : anyone(level, null);
					if (e != null) face(yawTo(e.position()));
					roar(level, 4.0F);
					soundAt(level, dest, Dragons.ENDER_RIFT, 5.0F, 1.1F);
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
				Vec3 end = inArena(aim.add(d.scale(16)), 33);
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
				if (!locked && target != null) mark = inArena(new Vec3(target.getX(), floorY(), target.getZ()), 33);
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
			anchor = inArena(position().add(back.scale(4)), 33);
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
	 * While everyone is out on a trial course it hangs over the middle of the island, untouchable and harmless, turning
	 * slowly with the crystals' light on it; when they come back it glides down and the fight goes on.
	 */
	private class TrialWait extends Move {
		private static final int LAND_TICKS = 30;
		private int landAt = -1;
		TrialWait() { super("trialwait", SOAR, 20 * 60 * 10, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public float turnRate(int t) { return 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			stopBreath();
			landAt = -1;
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			roar(level, 5.0F);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 h = home();
			if (landAt < 0) {
				flyTo(new Vec3(h.x, floorY() + 17 + Math.sin(t * 0.06) * 0.6, h.z), 0.06, 0.7);
				face(getYRot() + 0.6F);
				if (t % 10 == 0) sound(level, Dragons.ENDER_WINGS, 3.0F, 0.6F);
				if (t % 3 == 0) p(level, Dragons.VOID_MOTE, at2(0, 3.2, 0), 2, 2.5, 0.02);
				if (!trials.waiting() && t > 2) landAt = t;
				return;
			}
			int k = t - landAt;
			Vec3 land = new Vec3(h.x, floorY(), h.z);
			flyTo(land, 0.12, 1.1);
			if (k >= LAND_TICKS || position().distanceTo(land) < 0.5) {
				setPos(land.x, land.y, land.z);
				touchdown(level, 6);
				roar(level, 6.0F);
				moveTick = length - 1;
			}
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			noPhysics = false;
			setFlying(false);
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
