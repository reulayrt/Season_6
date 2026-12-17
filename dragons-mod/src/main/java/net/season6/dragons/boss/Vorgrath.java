package net.season6.dragons.boss;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.joml.Vector3fc;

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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.arena.ArenaFire;
import net.season6.dragons.arena.AshArena;
import net.season6.dragons.block.DragonFireBlock;
import net.season6.dragons.block.FogGateBlock;
import net.season6.dragons.net.FireRingPayload;
import net.season6.dragons.net.ChannelPayload;
import net.season6.dragons.net.ShotPayload;

/**
 * Vorgrath, the Ashen Tyrant. Heavier and more aggressive than Glacius, and her fire lingers on the ground.
 * Phase 1: bite, a wide claw swipe, tail sweep, a long sweeping fire breath that leaves the ground burning, magma
 * bombs lobbed at the target, a full-speed charge across the arena, an eruption slam that sends lines of fire pillars
 * out in every direction, and a roar; air attacks (shared gap {@link #AIR_GAP}): a strafing pass that sets a carpet
 * of fire, a meteor dive onto a marked spot (stuck afterwards: the punish window) with a ring of fire pillars, and a
 * rain of fireballs from a hover. At half health she rises, the obsidian pillars explode, fireballs rain down and she
 * crashes into the floor, which cracks open into magma fissures that flare up one at a time for the rest of the fight.
 * Phase 2 adds a double bite, wider breath, more pillar lines and bombs, rings of fire spreading out from her slams
 * (jump over them) and a meteor shower.
 * <p>
 * Every ~20 s (phase 2: ~14 s) she takes to the sky for a long siege ({@link Siege}): circles high over the arena
 * spitting fireballs, swoops down on fire-breathing runs, clings head-down to the crater wall to sweep the floor with
 * fire, and plunges back down onto a marked spot. Most of that time she is out of reach of swords: bring a bow.
 * From the phase change on, the floor floods: pools of lava well up under the players ({@link #surge}).
 * <p>
 * Fire damage ({@code dragons:dragon_fire}) is only halved by Fire Resistance, and you still catch fire; in her arena
 * that goes for every fire, lava included ({@link ArenaFire}). Her physical hits hurt normally. The breath stream, fire rings and her embers are drawn by clients; bursts and hazards are sent by the
 * server.
 */
public class Vorgrath extends DragonBoss {
	public static final int WAKE = 1, BITE = 2, BITE2 = 3, TAIL = 4, CLAW = 5, BREATH = 6, ERUPTION = 7, CHARGE = 8, ROAR = 9,
			PHASE = 10, STRAFE = 11, RING = 12, METEORS = 13, METEOR = 14, RAIN = 15, BOMBS = 16, SOAR = 17, CLING = 18;
	private static final String[] ANIMS = new String[64];
	static {
		ANIMS[WAKE] = "wake"; ANIMS[BITE] = "bite"; ANIMS[BITE2] = "bite2"; ANIMS[TAIL] = "tail"; ANIMS[CLAW] = "claw";
		ANIMS[BREATH] = "breath"; ANIMS[ERUPTION] = "eruption"; ANIMS[CHARGE] = "charge"; ANIMS[ROAR] = "roar"; ANIMS[PHASE] = "phase";
		ANIMS[STRAFE] = "strafe"; ANIMS[RING] = "ring"; ANIMS[METEORS] = "meteors"; ANIMS[METEOR] = "meteor"; ANIMS[RAIN] = "rain";
		ANIMS[BOMBS] = "bombs"; ANIMS[SOAR] = "soar"; ANIMS[CLING] = "cling"; ANIMS[ACTION_DEATH] = "death";
	}

	/** Radius (blocks) of the orb of fire at her chest t ticks into the phase change; 0 = none. Grows while she channels, pressed small in the hush. */
	public static float orbRadius(float t) {
		if (t < CHANNEL_START || t >= BURST) return 0.0F;
		if (t < CHANNEL_END) return 0.3F + 1.9F * (float) Math.pow((t - CHANNEL_START) / (float) (CHANNEL_END - CHANNEL_START), 0.8);
		float f = (t - CHANNEL_END) / (float) (BURST - CHANNEL_END);
		return Mth.lerp(f * f, 2.2F, 0.7F);
	}

	/** White heat of the orb (0 orange - 1 white): hotter as it grows, white-hot when pressed together. */
	public static float orbHeat(float t) {
		if (t >= CHANNEL_END) return 1.0F;
		return Mth.clamp((t - CHANNEL_START) / (float) (CHANNEL_END - CHANNEL_START), 0.0F, 1.0F) * 0.6F;
	}

	/** How far her phase-2 glow has come on t ticks into the phase change (it is fully on from the burst). */
	public static float glowFade(float t) {
		return Mth.clamp((t - CHANNEL_START) / (float) (CHANNEL_END - CHANNEL_START), 0.0F, 1.0F);
	}

	public static String animation(int action) {
		return action >= 0 && action < ANIMS.length ? ANIMS[action] : null;
	}

	private static final ParticleOptions WARN = Dragons.FIRE_MARK, WARN_LOCKED = Dragons.FIRE_MARK_LOCKED;
	private static final ParticleOptions FLASH = ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFB060);
	private static final BlockParticleOption BASALT_BITS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BASALT.defaultBlockState());
	private static final BlockParticleOption MAGMA_BITS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MAGMA_BLOCK.defaultBlockState());
	private static final BlockParticleOption OBSIDIAN_BITS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OBSIDIAN.defaultBlockState());
	private static final BlockState MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState(), LAVA = Blocks.LAVA.defaultBlockState(),
			AIR = Blocks.AIR.defaultBlockState();

	/** Sky siege: circling height above the floor and radius; height of her body's middle when she clings to the wall. */
	private static final double ORBIT_UP = 22.0, ORBIT_R = 30.0, CLING_UP = 19.5;
	/** Ticks of fighting on the ground between two sky sieges (phase 1 / 2), and from waking to the first. */
	private static final int SIEGE_GAP = 380, SIEGE_GAP_2 = 280, FIRST_SIEGE = 400;
	/** Health multiplier ({@link #healthMult}). */
	public static final float HEALTH_MULT = 2.5F;
	/**
	 * Magma eruptions (phase 2): ticks between two, warning (the floor glows); the phase change's lava flood: lava,
	 * cooling crust; how far out from the centre either reaches.
	 */
	private static final int SURGE_GAP = 140, SURGE_WARN = 40, SURGE_COOL = 30;
	private static final double SURGE_MAX_R = 39.0;
	/** Eruptions: damage (base), how fast they throw players up (blocks a tick: ~7 blocks high) and out. */
	private static final float ERUPT_DAMAGE = 6.0F;
	private static final double ERUPT_LIFT = 1.0, ERUPT_PUSH = 0.3;
	/** Eruptions blow lava holes into the floor: at most this many open at once, this far apart, kept this far from players. */
	private static final int MAX_HOLES = 20;
	private static final double HOLE_GAP = 6.0, HOLE_CLEAR = 2.5;

	private final List<Move> phase1 = new ArrayList<>(), phase2 = new ArrayList<>();
	private final Move wake = new Wake(), phaseChange = new PhaseChange();
	// the sky siege's segments
	private final Move siege = new Siege(), orbitLong = new Orbit(90), orbitShort = new Orbit(44), run = new Run(), volley = new Volley(),
			cling = new Cling(), plunge = new MeteorDive("plunge", 16, true);
	private int siegeAt = Integer.MAX_VALUE;
	/** Which way she circles during the current siege (+1 / -1). */
	private double orbitDir = 1;

	/** Burning ground: hurts players standing in it until {@code until}. */
	private record Patch(Vec3 at, double r, long until) {}
	/** A fire pillar about to burst out of the ground at {@code eruptAt}; marked until then. */
	private record Pillar(Vec3 at, long eruptAt, float damage) {}
	/** A falling meteor (phase 2 shower): lands on a marked spot. */
	private record Rock(Vec3 at, long impactAt) {}
	/** A magma bomb or fireball in flight: ballistic, bursts on blocks or players and leaves burning ground. */
	private static final class Bomb {
		Vec3 pos, vel;
		final Vec3 aim;
		final float damage;
		final boolean big;
		int age;
		Bomb(Vec3 pos, Vec3 vel, Vec3 aim, float damage, boolean big) { this.pos = pos; this.vel = vel; this.aim = aim; this.damage = damage; this.big = big; }
	}
	/** A ring of fire spreading along the ground (clients draw it from {@link FireRingPayload}). */
	private static final class Wave {
		final Vec3 c;
		final long start;
		final Set<LivingEntity> hit = new HashSet<>();
		Wave(Vec3 c, long start) { this.c = c; this.start = start; }
	}
	/** A crack of magma blocks from the phase change; flares up now and then. */
	private static final class Fissure {
		final List<BlockPos> blocks = new ArrayList<>();
		long warnUntil, flareUntil;
	}
	/**
	 * Phase change timeline (ticks into the move, matching its animation): the summoning roar, the channel, the burst
	 * (the hush is between the channel's end and it), the dive, the crash, the end.
	 */
	public static final int SUMMON = 33, CHANNEL_START = 40, CHANNEL_END = 150, BURST = 164, DIVE = 200, CRASH = 216, PHASE_TICKS = 250;
	/** The orb of fire she gathers at her chest during the channel (forward, up from her feet, as drawn). */
	public static final double ORB_FWD = 3.2, ORB_UP = 4.2;
	/** Client: where the phase change's fire streams come from, and the floor height ({@link ChannelPayload}). */
	public List<Vec3> channelFrom = List.of();
	public double channelFloor = Double.NaN;
	/** Client effects of the phase change (fire streams, tremors), set by the client entrypoint; nothing on a server. */
	public static java.util.function.Consumer<Vorgrath> phaseFx = v -> {};
	/** Pillar stumps after the burst (they keep spouting fire for a moment). */
	private final List<Vec3> stumps = new ArrayList<>();

	private static final double BOMB_GRAVITY = 0.04, BOMB_SPEED = 0.85;
	/** A fireball still flying after this many ticks bursts where it is. */
	private static final int BOMB_LIFE = 100;
	public static final double WAVE_SPEED = 0.45, WAVE_MAX = 30;
	private static final int FISSURE_WARN = 30, FISSURE_FLARE = 34;

	private final List<Patch> patches = new ArrayList<>();
	private final List<Pillar> pillars = new ArrayList<>();
	private final List<Rock> rocks = new ArrayList<>();
	private final List<Bomb> bombs = new ArrayList<>();
	private final List<Wave> waves = new ArrayList<>();
	private final List<Fissure> fissures = new ArrayList<>();
	/** Blocks the fissures replaced, put back when she goes (the arena is rebuilt anyway; test bosses fight in the world). */
	private final Map<BlockPos, BlockState> replaced = new LinkedHashMap<>();
	private long nextFlare;
	/**
	 * The floor heating up: a glowing crust (get off), then either a pool of lava, a cooling crust and the floor again
	 * (the phase change's flood) or, for an {@code erupt}ion (phase 2), a blast of fire and magma straight up.
	 */
	private static final class Surge {
		final Vec3 c;
		final double r;
		final Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
		final long floodAt, coolAt, endAt;
		boolean flooded, cooled, erupt;
		Surge(Vec3 c, double r, long floodAt, long coolAt, long endAt) { this.c = c; this.r = r; this.floodAt = floodAt; this.coolAt = coolAt; this.endAt = endAt; }
	}
	private final List<Surge> surges = new ArrayList<>();
	private long nextSurge;
	/** Lava holes the eruptions blew into the floor (the top block of each; filled ones are dropped when counting). */
	private final List<BlockPos> holes = new ArrayList<>();

	public Vorgrath(EntityType<? extends DragonBoss> type, Level level) {
		super(type, level);
		Move bite = new Bite(false), claw = new Claw(), tail = new Tail(), breath = new Breath(), bombsMove = new Bombs(), charge = new Charge(),
				eruption = new Eruption(), roar = new Roar(), strafe = new Strafe(), dive = new MeteorDive(), rain = new Rain();
		phase1.addAll(List.of(bite, claw, tail, breath, bombsMove, charge, eruption, roar, strafe, dive, rain));
		phase2.addAll(List.of(new Bite(true), claw, tail, breath, bombsMove, charge, eruption, roar, strafe, dive, rain, new RingMove(), new Meteors()));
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
		return List.of(siege, orbitLong, run, volley, cling, plunge);
	}

	@Override
	protected double approachRange() {
		return 6.5;
	}

	/** Shorter gaps between moves than Glacius. */
	@Override
	protected int recoverTicks() {
		return phase() >= 2 ? 8 + random.nextInt(12) : 16 + random.nextInt(18);
	}

	@Override
	protected float damageMult() {
		return phase() >= 2 ? 1.4F : 1.2F;
	}

	/** An end-game fight: 2,500 health (Logan, 1.5.0: Protection IV netherite + Sharpness V chipped through 1,000 too easily). */
	@Override
	protected float healthMult() {
		return HEALTH_MULT;
	}

	@Override
	public void wake(int players) {
		super.wake(players);
		siegeAt = tickCount + FIRST_SIEGE;
	}

	private int siegeGap() {
		return (phase() >= 2 ? SIEGE_GAP_2 : SIEGE_GAP) + random.nextInt(60);
	}

	/** The sky siege comes on a timer, not by chance. */
	@Override
	protected Move scheduled(ServerLevel level, LivingEntity target) {
		if (siegeAt == Integer.MAX_VALUE) siegeAt = tickCount + siegeGap(); // a siege was cut short
		return tickCount >= siegeAt ? siege : null;
	}

	/** {@code /dragons act <segment>}: she comes down again afterwards. */
	@Override
	protected void forced(ServerLevel level, Move m) {
		if (m == orbitLong || m == orbitShort || m == run || m == volley || m == cling) flight.add(plunge);
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	/** Walks over lava like a strider (the cracks, the surges). */
	@Override
	public boolean canStandOnFluid(FluidState fluid) {
		return fluid.is(FluidTags.LAVA);
	}

	/** Faces yaw (body and head). */
	private void face(float yaw) {
		setYRot(yaw);
		yBodyRot = yaw;
		yHeadRot = yaw;
	}

	// --- fire damage --------------------------------------------------------------------------------------------

	/**
	 * Fire damage {@code dragons:dragon_fire} (in {@code #minecraft:is_fire}, so Fire Protection counts; Fire
	 * Resistance halves it, {@link ArenaFire}), and sets the target alight for {@code fireTicks}.
	 */
	public void burn(ServerLevel level, LivingEntity e, float amount, int fireTicks) {
		Holder<DamageType> type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(Dragons.DRAGON_FIRE);
		e.hurtServer(level, new DamageSource(type, this), amount);
		scorch(e, fireTicks);
	}

	/**
	 * Sets e alight (her fire, physical hits from a burning dragon), Fire Resistance or not (1.6.0: in her arena burning
	 * still hurts through it, {@link ArenaFire}; up to 1.5.0 a resisted player never caught fire).
	 */
	private void scorch(LivingEntity e, int ticks) {
		if (ticks > 0 && e.getRemainingFireTicks() < ticks) e.igniteForTicks(ticks);
	}

	/** Burning ground: real dragon fire on the floor (lights it up) that hurts players standing in it for {@code ticks}. */
	private void patch(ServerLevel level, Vec3 at, double r, int ticks) {
		patches.add(new Patch(at, r, level.getGameTime() + ticks));
		DragonFireBlock.igniteDisc(level, at, r, ticks, random);
	}

	/** Throws e up at {@code vy} (see {@link DragonBoss#fling}: pillars or flares landing together don't stack). */
	private static void lift(LivingEntity e, double vy) {
		fling(e, 0, vy, 0);
	}

	private void push(LivingEntity e, Vec3 from, double push, double lift) {
		Vec3 d = new Vec3(e.getX() - from.x, 0, e.getZ() - from.z);
		d = d.lengthSqr() < 1.0E-4 ? forward() : d.normalize();
		fling(e, d.x * push, lift, d.z * push);
	}

	// --- sounds ------------------------------------------------------------------------------------------------

	/** One roar (layered offline, tools/make_roars.js) with a deep chest rumble rolling under it. */
	private void roar(ServerLevel level, float volume) {
		sound(level, Dragons.VORGRATH_ROAR, volume, 1.0F);
		sound(level, Dragons.VORGRATH_ROAR_DEEP, volume * 0.8F, 1.0F);
	}

	private void soundAt(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.HOSTILE, volume, pitch);
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return phase() == 0 ? null : Dragons.VORGRATH_GROWL;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource src) {
		return Dragons.VORGRATH_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Dragons.VORGRATH_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 5.0F;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 140;
	}

	// --- client: breath stream and embers ---------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide() && !isRemoved()) clientFire();
	}

	private void clientFire() {
		if (isDeadOrDying()) return;
		if (clientAction == PHASE) phaseFx.accept(this);
		int ph = phase();
		if (ph == 0) {
			// asleep: smoke curling from the nostrils, a few embers off the back
			if (tickCount % 40 == 0) for (int s = -1; s <= 1; s += 2) add(Dragons.CINDER, body(5.9, 0.5, s * 0.35), jitter(0.01, 0.0).add(0, 0.035, 0));
			if (tickCount % 9 == 0) add(Dragons.EMBER, body(random.nextDouble() * 6 - 3, 1.6 + random.nextDouble(), (random.nextDouble() - 0.5) * 2), jitter(0.01, 0.0).add(0, 0.05, 0));
			// asleep, she still smoulders: small flames along the spine now and then
			if (tickCount % 7 == 0) add(Dragons.FLAME, body(-3 + random.nextDouble() * 5, 2.2 + random.nextDouble() * 0.4, (random.nextDouble() - 0.5) * 0.8), new Vec3(0, 0.02, 0));
			return;
		}
		Vector3fc b = breathState();
		if (b.x() > 0.0F) fireStream(b);
		bodyFlames(ph);
		// embers rising off the glowing cracks, more in phase 2
		for (int i = 0; i < (ph >= 2 ? 2 : 1); i++)
			if (ph >= 2 || tickCount % 2 == 0)
				add(Dragons.EMBER, body(-5 + random.nextDouble() * 10, 2.6 + random.nextDouble() * 2.2, (random.nextDouble() - 0.5) * 3.5), jitter(0.02, 0.01).add(0, 0.07, 0));
		if (ph >= 2 && tickCount % 3 == 0)
			add(ParticleTypes.SMALL_FLAME, body(-4 + random.nextDouble() * 8, 4.3 + random.nextDouble() * 0.6, (random.nextDouble() - 0.5) * 1.2), new Vec3(0, 0.03, 0));
		if (tickCount % 6 == 0)
			add(Dragons.CINDER, body(-3 + random.nextDouble() * 6, 4.6 + random.nextDouble(), (random.nextDouble() - 0.5) * 2), jitter(0.01, 0.0).add(0, 0.05, 0));
		if (isFlying()) {
			// sparks and ash streaming from the wings
			for (int s = -1; s <= 1; s += 2) {
				add(Dragons.EMBER, body(-1 + random.nextDouble() * 2, 3.6, s * (4 + random.nextDouble() * 7)), jitter(0.04, 0.03).add(0, -0.04, 0));
				if (tickCount % 2 == 0) add(ParticleTypes.ASH, body(-1, 3.6, s * (3 + random.nextDouble() * 8)), jitter(0.05, 0.05));
			}
		} else if (b.x() == 0.0F && tickCount % 45 == 0) {
			for (int s = -1; s <= 1; s += 2) add(Dragons.CINDER, body(6.6, 4.7, s * 0.4), forward().scale(0.04).add(0, 0.04, 0));
		}
	}

	/**
	 * Her body burns: tongues of flame lick up from the plates along her spine and neck, flames drip from her jaws,
	 * her steps leave flames behind; in phase 2 she is ablaze from head to tail. Flying, her wings stream fire.
	 */
	private void bodyFlames(int ph) {
		int n = ph >= 2 ? 4 : 2;
		for (int i = 0; i < n; i++) {
			double f = -5.5 + random.nextDouble() * 10.5; // tail club to the back of the head
			double up = f > 3 ? 4.4 + (f - 3) * 0.25 : f < -2 ? 3.4 + (f + 2) * 0.3 : 4.3;
			add(Dragons.FLAME, body(f, up + random.nextDouble() * 0.3, (random.nextDouble() - 0.5) * 0.9), new Vec3(0, 0.03 + random.nextDouble() * 0.03, 0));
		}
		// big tongues of flame off her back: now and then in phase 1, all the time in phase 2
		if (ph >= 2 || tickCount % 4 == 0)
			add(Dragons.BIG_FLAME, body(-3 + random.nextDouble() * 6, 3.9, (random.nextDouble() - 0.5) * 1.2), new Vec3(0, 0.05, 0));
		if (ph >= 2 && tickCount % 4 == 0) add(Dragons.FLAME, body(-8.6 + random.nextDouble(), 1.0, (random.nextDouble() - 0.5) * 0.8), new Vec3(0, 0.03, 0)); // the tail club
		// licks of flame at the corners of her jaws
		if (!clinging() && tickCount % (ph >= 2 ? 3 : 5) == 0) {
			double s = random.nextBoolean() ? 0.45 : -0.45;
			add(Dragons.FLAME, body(6.4, 3.9, s), forward().scale(0.02).add(0, 0.01, 0));
		}
		if (isFlying()) {
			for (int s = -1; s <= 1; s += 2) {
				add(ph >= 2 ? Dragons.BIG_FLAME : Dragons.FLAME, body(-1.5 + random.nextDouble() * 2.5, 3.3, s * (3.5 + random.nextDouble() * 7.5)), forward().scale(-0.12).add(0, -0.02, 0));
			}
		} else if (getDeltaMovement().horizontalDistanceSqr() > 0.004 && tickCount % 3 == 0) {
			// flames where her feet come down
			double side = random.nextBoolean() ? 1.6 : -1.6, fwd = random.nextBoolean() ? 2.6 : -1.8;
			add(Dragons.FLAME, body(fwd, 0.05, side), new Vec3(0, 0.02, 0));
		}
	}

	/** The fire breath: the jet itself is drawn by the renderer; here the flames, sparks and smoke around it, and the splash where it hits. */
	private void fireStream(Vector3fc b) {
		float yaw = getYRot() * Mth.DEG_TO_RAD, pitch = b.z() * Mth.DEG_TO_RAD;
		Vec3 dir = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
		Vec3 mouth = at(b.x(), b.y(), 0);
		for (int i = 0; i < 10; i++) {
			Vec3 v = dir.add(jitter(0.07, 0.05)).scale(1.1 + random.nextDouble() * 0.8);
			add(Dragons.FIRE_BLAST, mouth.add(v.scale(random.nextDouble())), v);
		}
		for (int i = 0; i < 4; i++) add(Dragons.EMBER, mouth.add(jitter(0.2, 0.2)), dir.add(jitter(0.16, 0.1)).scale(0.8 + random.nextDouble() * 0.7));
		for (int i = 0; i < 2; i++) add(Dragons.CINDER, mouth.add(dir.scale(5 + random.nextDouble() * 9)).add(jitter(0.6, 0.3)), dir.scale(0.12).add(0, 0.07, 0));
		BlockHitResult hit = level().clip(new ClipContext(mouth, mouth.add(dir.scale(20)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		if (hit.getType() == HitResult.Type.BLOCK) {
			Vec3 h = hit.getLocation();
			for (int i = 0; i < 3; i++) add(Dragons.FIRE_BLAST, h.add(jitter(0.5, 0.0)).add(0, 0.3, 0), jitter(0.12, 0.0).add(dir.x * 0.15, 0.12, dir.z * 0.15));
			// flames splashing up where the stream lands
			for (int i = 0; i < 3; i++) add(Dragons.BIG_FLAME, h.add(jitter(1.0, 0.0)), new Vec3(dir.x * 0.12, 0.06, dir.z * 0.12));
			for (int i = 0; i < 2; i++) add(Dragons.EMBER, h.add(0, 0.3, 0), jitter(0.15, 0.0).add(0, 0.2 + random.nextDouble() * 0.2, 0));
			add(Dragons.CINDER, h.add(jitter(0.8, 0.2)).add(0, 1.0, 0), new Vec3(0, 0.06, 0));
			if (random.nextInt(4) == 0) add(ParticleTypes.LAVA, h.add(0, 0.2, 0), Vec3.ZERO);
		}
	}

	// --- ticking hazards -----------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (isRemoved()) return;
		tickHazards(level);
		if (!isFlying() && onGround() && getDeltaMovement().horizontalDistanceSqr() > 0.004 && tickCount % 10 == 0)
			sound(level, Dragons.VORGRATH_STEP, 2.5F, 0.75F + random.nextFloat() * 0.2F);
	}

	private void tickHazards(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Patch> it = patches.iterator(); it.hasNext(); ) {
			Patch pt = it.next();
			if (now >= pt.until) {
				it.remove();
				continue;
			}
			if (now % 5 == 0) {
				// the fire blocks are the patch; taller tongues of flame leap up between them
				level.sendParticles(Dragons.FLAME, true, true, pt.at.x, pt.at.y + 0.05, pt.at.z, 2, pt.r * 0.4, 0.0, pt.r * 0.4, 0.0);
				level.sendParticles(Dragons.EMBER, true, true, pt.at.x, pt.at.y + 0.6, pt.at.z, 1, pt.r * 0.45, 0.1, pt.r * 0.45, 0.02);
			}
			if (now % 16 == 0) level.sendParticles(Dragons.CINDER, true, true, pt.at.x, pt.at.y + 1.8, pt.at.z, 1, pt.r * 0.4, 0.1, pt.r * 0.4, 0.01);
			if (now % 10 == 0) {
				for (LivingEntity e : near(level, pt.at, pt.r + 0.5)) {
					if (Math.abs(e.getY() - pt.at.y) > 2) continue;
					burn(level, e, 3.0F, 40);
				}
			}
		}
		for (Iterator<Pillar> it = pillars.iterator(); it.hasNext(); ) {
			Pillar pl = it.next();
			long left = pl.eruptAt - now;
			if (left > 0) {
				if (left % 2 == 0) {
					p(level, WARN, pl.at.add(0, 0.25, 0), 2, 0.35, 0.0);
					if (random.nextInt(3) == 0) p(level, ParticleTypes.LAVA, pl.at.add(0, 0.2, 0), 1, 0.2, 0.0);
				}
				continue;
			}
			it.remove();
			firePillar(level, pl.at, pl.damage);
		}
		for (Iterator<Rock> it = rocks.iterator(); it.hasNext(); ) {
			Rock r = it.next();
			long left = r.impactAt - now;
			if (left > 0) {
				if (left % 3 == 0) ring(level, r.at, 2.0, 10, left <= 9 ? WARN_LOCKED : WARN);
				if (left <= 14) {
					Vec3 fall = new Vec3(r.at.x + left * 0.35, r.at.y + left * 1.6, r.at.z + left * 0.2);
						p(level, Dragons.FIREBALL, fall, 2, 0.15, 0.0);
					p(level, Dragons.FIRE_BLAST, fall.add(0.3, 0.9, 0.2), 1, 0.2, 0.0);
					p(level, Dragons.MAGMA_CHUNK, fall, 1, 0.15, 0.0);
					p(level, Dragons.CINDER, fall.add(0.4, 1.2, 0.2), 1, 0.3, 0.0);
				}
				continue;
			}
			it.remove();
			Vec3 c = r.at.add(0, 0.3, 0);
			radial(level, Dragons.FIRE_BLAST, c.add(0, 0.3, 0), 10, 0.35, 0.15);
			radial(level, Dragons.FLAME, r.at, 10, 0.16, 0.0);
			column(level, r.at, 3.0);
			p(level, Dragons.MAGMA_CHUNK, c, 12, 0.4, 0.3);
			p(level, Dragons.EMBER, c, 14, 0.6, 0.15);
			p(level, Dragons.CINDER, c.add(0, 1, 0), 3, 0.6, 0.03);
			p(level, BASALT_BITS, c, 10, 0.5, 0.2);
			soundAt(level, r.at, Dragons.VORGRATH_IMPACT, 1.8F, 1.2F + random.nextFloat() * 0.3F);
			for (LivingEntity e : near(level, r.at.add(0, 0.9, 0), 2.4)) {
				burn(level, e, dmg(10), 60);
				push(e, r.at, 0.4, 0.3);
			}
			patch(level, r.at, 1.6, 50);
		}
		for (Iterator<Bomb> it = bombs.iterator(); it.hasNext(); ) {
			Bomb b = it.next();
			if (b.age++ % 3 == 0) ring(level, b.aim, b.big ? 3.0 : 2.4, b.big ? 16 : 12, WARN);
			b.vel = b.vel.add(0, -BOMB_GRAVITY, 0);
			Vec3 next = b.pos.add(b.vel);
			Vec3 burst = null;
			BlockHitResult hit = level.clip(new ClipContext(b.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
			if (hit.getType() != HitResult.Type.MISS) burst = hit.getLocation();
			for (LivingEntity e : candidates(level))
				if (burst == null && e.getBoundingBox().inflate(0.5).clip(b.pos, next).isPresent()) burst = e.position().add(0, 0.6, 0);
			if (burst == null && b.age > BOMB_LIFE) burst = b.pos;
			if (burst != null) {
				it.remove();
				bombBurst(level, burst, b);
				continue;
			}
			b.pos = next; // clients fly and draw it themselves (ShotPayload, sent at launch)
		}
		for (Iterator<Wave> it = waves.iterator(); it.hasNext(); ) {
			Wave w = it.next();
			double r = (now - w.start) * WAVE_SPEED;
			if (r > WAVE_MAX + 1) {
				it.remove();
				continue;
			}
			for (LivingEntity e : candidates(level)) {
				if (w.hit.contains(e)) continue;
				double dx = e.getX() - w.c.x, dz = e.getZ() - w.c.z, d = Math.sqrt(dx * dx + dz * dz);
				// one block of flame: jump over it
				if (Math.abs(d - r) < 0.9 && e.getY() - w.c.y < 0.9 && e.getY() - w.c.y > -2) {
					w.hit.add(e);
					burn(level, e, dmg(8), 60);
					push(e, w.c, 0.5, 0.35);
				}
			}
		}
		tickFissures(level, now);
		// phase 2: the floor erupts under the players again and again
		if (phase() >= 2 && current != phaseChange && !isDeadOrDying() && now >= nextSurge) {
			List<? extends LivingEntity> c = candidates(level);
			if (!c.isEmpty() && surges.size() < 3) {
				LivingEntity e = c.get(random.nextInt(c.size()));
				double a = random.nextDouble() * Mth.TWO_PI, off = random.nextDouble() * 3.0;
				Surge sg = surge(level, new Vec3(e.getX() + Math.cos(a) * off, floorY(), e.getZ() + Math.sin(a) * off), 4.0 + random.nextDouble() * 2.0, SURGE_WARN, 0);
				if (sg != null) sg.erupt = true;
			}
			nextSurge = now + SURGE_GAP + random.nextInt(80);
		}
		tickSurges(level, now);
	}

	// --- lava surges -------------------------------------------------------------------------------------------------

	/**
	 * The floor heats up around c: it turns to glowing magma (warning for {@code warn} ticks), then to lava (flush with
	 * the floor, a block deep) for {@code lava} ticks, then a cooling crust, then the floor again (or it erupts: set
	 * {@link Surge#erupt} on the result). Pillars, the gate and anything built on the floor are left alone; the floor
	 * blocks are put back exactly. Null if there was no floor to heat.
	 */
	private Surge surge(ServerLevel level, Vec3 c, double r, int warn, int lava) {
		long now = level.getGameTime();
		Surge sg = new Surge(c, r, now + warn, now + warn + lava, now + warn + lava + SURGE_COOL);
		int y = Mth.floor(floorY()) - 1;
		Vec3 h = home();
		int rr = (int) Math.ceil(r + 1);
		for (int dx = -rr; dx <= rr; dx++) {
			for (int dz = -rr; dz <= rr; dz++) {
				double x = Math.floor(c.x) + dx + 0.5, z = Math.floor(c.z) + dz + 0.5;
				if (Math.hypot(x - c.x, z - c.z) > r + (random.nextDouble() - 0.5) * 1.4) continue; // a ragged edge
				if (Math.hypot(x - h.x, z - h.z) > SURGE_MAX_R) continue;
				BlockPos pos = BlockPos.containing(x, y, z);
				if (inAnySurge(pos)) continue;
				BlockState was = level.getBlockState(pos), above = level.getBlockState(pos.above());
				if (was.getBlock() instanceof FogGateBlock || was.is(Blocks.BARRIER) || was.is(Blocks.BEDROCK) || was.is(Blocks.LAVA)) continue;
				if (!above.isAir() && !(above.getBlock() instanceof DragonFireBlock) && !above.is(Blocks.FIRE)) continue; // a pillar stands here
				if (was.isAir() && !level.getBlockState(pos.below()).is(Blocks.LAVA)) continue; // a hole, not a crack
				sg.cells.put(pos.immutable(), was);
			}
		}
		if (sg.cells.isEmpty()) return null;
		surges.add(sg);
		for (Map.Entry<BlockPos, BlockState> en : sg.cells.entrySet())
			if (!en.getValue().isAir()) level.setBlock(en.getKey(), MAGMA, Block.UPDATE_CLIENTS);
		soundAt(level, c, Dragons.VORGRATH_LAVA, 3.0F, 0.5F);
		soundAt(level, c, SoundEvents.LAVA_AMBIENT, 2.0F, 0.6F);
		return sg;
	}

	private boolean inAnySurge(BlockPos pos) {
		for (Surge sg : surges) if (sg.cells.containsKey(pos)) return true;
		return false;
	}

	/** Standing in (or on) the surge's lava. */
	private boolean inSurge(Surge sg, LivingEntity e) {
		return e.getY() < floorY() + 0.4 && sg.cells.containsKey(BlockPos.containing(e.getX(), floorY() - 0.5, e.getZ()));
	}

	private void tickSurges(ServerLevel level, long now) {
		for (Iterator<Surge> it = surges.iterator(); it.hasNext(); ) {
			Surge sg = it.next();
			if (now < sg.floodAt) {
				// the floor glows and bubbles: get off
				if (now % 3 == 0) {
					int i = 0;
					for (BlockPos p : sg.cells.keySet()) {
						if ((i++ + now) % 4 != 0) continue;
						Vec3 at = Vec3.atBottomCenterOf(p.above());
						p(level, WARN, at.add(0, 0.25, 0), 1, 0.3, 0.0);
						if (random.nextInt(5) == 0) p(level, ParticleTypes.LAVA, at, 1, 0.2, 0.0);
					}
				}
				if (sg.erupt && now % 3 == 0) {
					// a ring of marks round the edge (seen over anything built), white-gold just before it blows
					long left = sg.floodAt - now;
					ring(level, new Vec3(sg.c.x, floorY(), sg.c.z), sg.r + 0.5, (int) (sg.r * 5), left <= 12 ? WARN_LOCKED : WARN);
					if (left <= 12) p(level, Dragons.EMBER, new Vec3(sg.c.x, floorY() + 0.3, sg.c.z), 6, sg.r * 0.4, 0.12);
				}
				if ((sg.floodAt - now) % 15 == 0) soundAt(level, sg.c, Dragons.VORGRATH_LAVA, 2.5F, 0.55F + (float) (sg.floodAt - now) * 0.004F);
				continue;
			}
			if (sg.erupt) {
				erupt(level, sg);
				it.remove();
				continue;
			}
			if (!sg.flooded) {
				sg.flooded = true;
				flood(level, sg);
			}
			if (now < sg.coolAt) {
				if (now % 4 == 0) {
					int i = 0;
					for (BlockPos p : sg.cells.keySet()) {
						if ((i++ + now / 4) % 7 != 0) continue;
						Vec3 at = Vec3.atBottomCenterOf(p).add(0, 0.9, 0);
						if (random.nextInt(3) == 0) p(level, ParticleTypes.LAVA, at, 1, 0.2, 0.0);
						if (random.nextInt(4) == 0) p(level, Dragons.FLAME, at, 1, 0.3, 0.0);
						if (random.nextInt(3) == 0) p(level, Dragons.EMBER, at.add(0, 0.4, 0), 1, 0.3, 0.06);
					}
				}
				if (now % 10 == 0) for (LivingEntity e : candidates(level)) if (inSurge(sg, e)) burn(level, e, dmg(3), 100);
				if (now % 40 == 0) soundAt(level, sg.c, SoundEvents.LAVA_AMBIENT, 2.5F, 0.7F);
				continue;
			}
			if (!sg.cooled) {
				sg.cooled = true;
				cool(level, sg);
			}
			if (now < sg.endAt) {
				if (now % 6 == 0) {
					int i = 0;
					for (BlockPos p : sg.cells.keySet()) if ((i++ + now) % 9 == 0) p(level, ParticleTypes.SMOKE, Vec3.atBottomCenterOf(p.above()), 1, 0.3, 0.02);
				}
				continue;
			}
			restore(level, sg);
			it.remove();
		}
	}

	/**
	 * The glowing floor blows (phase 2): fire and magma blast straight up out of it, anyone on it is burnt and thrown
	 * into the air (about 7 blocks), and the floor comes back at once, with a lava hole or two blown into it.
	 */
	private void erupt(ServerLevel level, Surge sg) {
		Vec3 c = new Vec3(sg.c.x, floorY(), sg.c.z);
		restore(level, sg);
		if (DragonKind.isArena(level)) blowHoles(level, sg); // a test boss in the world leaves the ground alone
		// pillars of flame across the whole patch, magma flung high, a burst of sparks and smoke
		column(level, c, 9.0);
		int n = 5 + (int) sg.r;
		for (int i = 0; i < n; i++) {
			double a = i * Mth.TWO_PI / n + random.nextDouble() * 0.6, rr = sg.r * (0.35 + random.nextDouble() * 0.55);
			column(level, c.add(Math.cos(a) * rr, 0, Math.sin(a) * rr), 4.5 + random.nextDouble() * 3.0);
		}
		for (int i = 0; i < 22; i++)
			pv(level, Dragons.FIRE_BLAST, c.add(jitter(sg.r * 0.55, 0.0)).add(0, 0.3, 0), new Vec3(random.nextGaussian() * 0.06, 0.55 + random.nextDouble() * 0.55, random.nextGaussian() * 0.06));
		for (int i = 0; i < 24; i++)
			pv(level, Dragons.MAGMA_CHUNK, c.add(jitter(sg.r * 0.5, 0.0)).add(0, 0.5, 0), new Vec3(random.nextGaussian() * 0.2, 0.6 + random.nextDouble() * 0.55, random.nextGaussian() * 0.2));
		p(level, ParticleTypes.LAVA, c.add(0, 0.5, 0), 30, sg.r * 0.5, 0.0);
		p(level, Dragons.EMBER, c.add(0, 2.0, 0), 36, sg.r * 0.5, 0.3);
		p(level, Dragons.CINDER, c.add(0, 7.0, 0), 8, sg.r * 0.4, 0.05);
		p(level, MAGMA_BITS, c.add(0, 0.4, 0), 40, sg.r * 0.5, 0.35);
		p(level, FLASH, c.add(0, 1.0, 0), 1, 0.0, 0.0);
		soundAt(level, c, Dragons.VORGRATH_ERUPT, 4.0F, 0.75F);
		soundAt(level, c, SoundEvents.GENERIC_EXPLODE.value(), 3.0F, 0.55F);
		soundAt(level, c, SoundEvents.LAVA_POP, 3.0F, 0.5F);
		// scorched for a moment (looks only)
		DragonFireBlock.igniteDisc(level, c, sg.r * 0.6, 30, random);
		for (LivingEntity e : candidates(level)) {
			double dx = e.getX() - c.x, dz = e.getZ() - c.z, d = Math.sqrt(dx * dx + dz * dz);
			if (d > sg.r + 0.8 || e.getY() < c.y - 2.5 || e.getY() > c.y + 3.0) continue; // down in a crack or hole too: thrown out
			burn(level, e, dmg(ERUPT_DAMAGE), 80);
			// blown out of a crack or hole: put on the floor first, or its walls stop the sideways throw and you drop back in
			if (e.getY() < c.y - 0.1) e.teleportTo(e.getX(), c.y + 0.05, e.getZ());
			double ox = d < 0.01 ? 0 : dx / d * ERUPT_PUSH, oz = d < 0.01 ? 0 : dz / d * ERUPT_PUSH;
			e.setDeltaMovement(e.getDeltaMovement().x * 0.2 + ox, ERUPT_LIFT, e.getDeltaMovement().z * 0.2 + oz);
			throwNow(e);
		}
	}

	/**
	 * One or two small lava holes in the patch the eruption blew (lava a block down, like the cracks): never next to a
	 * player (nobody is thrown up and lands in one), {@link #HOLE_GAP} apart, at most {@link #MAX_HOLES} open. Players'
	 * own floor blocks (filled cracks and holes) blow open too.
	 */
	private void blowHoles(ServerLevel level, Surge sg) {
		holes.removeIf(h -> !level.getBlockState(h).isAir()); // filled in again
		List<BlockPos> cells = new ArrayList<>();
		for (Map.Entry<BlockPos, BlockState> en : sg.cells.entrySet()) if (!en.getValue().isAir()) cells.add(en.getKey());
		java.util.Collections.shuffle(cells, new java.util.Random(random.nextLong()));
		int want = random.nextInt(3) == 0 ? 2 : 1;
		for (BlockPos p : cells) {
			if (want == 0 || holes.size() >= MAX_HOLES) break;
			if (!clearForHole(level, p)) continue;
			hole(level, p);
			int extra = random.nextInt(4); // 1-4 blocks
			for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL.shuffledCopy(random)) {
				if (extra == 0) break;
				BlockPos q = p.relative(d);
				if (sg.cells.containsKey(q) && !sg.cells.get(q).isAir() && clearForHole(level, q)) {
					hole(level, q);
					extra--;
				}
			}
			holes.add(p);
			want--;
		}
	}

	private boolean clearForHole(ServerLevel level, BlockPos p) {
		Vec3 at = Vec3.atBottomCenterOf(p);
		for (BlockPos h : holes) if (h.distSqr(p) < HOLE_GAP * HOLE_GAP) return false;
		for (LivingEntity e : candidates(level)) {
			double dx = e.getX() - at.x, dz = e.getZ() - at.z;
			if (dx * dx + dz * dz < HOLE_CLEAR * HOLE_CLEAR) return false;
		}
		return level.getBlockState(p.above()).isAir() || level.getBlockState(p.above()).getBlock() instanceof DragonFireBlock;
	}

	/** A one-block hole: the floor block gone, lava a block down (stays until the arena is rebuilt, or players fill it). */
	private void hole(ServerLevel level, BlockPos top) {
		level.setBlock(top, AIR, Block.UPDATE_ALL);
		level.setBlock(top.below(), LAVA, Block.UPDATE_ALL);
		p(level, Dragons.FIRE_BLAST, Vec3.atCenterOf(top), 3, 0.3, 0.1);
	}

	/** The crust breaks: lava, a burst of fire in the middle, anyone still on it is burnt and thrown up. */
	private void flood(ServerLevel level, Surge sg) {
		for (BlockPos p : sg.cells.keySet()) {
			BlockState up = level.getBlockState(p.above());
			if (up.getBlock() instanceof DragonFireBlock || up.is(Blocks.FIRE)) level.setBlock(p.above(), AIR, Block.UPDATE_CLIENTS);
			level.setBlock(p, LAVA, Block.UPDATE_ALL);
		}
		Vec3 c = new Vec3(sg.c.x, floorY(), sg.c.z);
		column(level, c, 4.0);
		p(level, Dragons.MAGMA_CHUNK, c.add(0, 0.5, 0), 16, 1.2, 0.35);
		p(level, Dragons.FIRE_BLAST, c.add(0, 0.6, 0), 8, 1.5, 0.08);
		p(level, ParticleTypes.LAVA, c.add(0, 0.5, 0), 20, 2.0, 0.0);
		soundAt(level, c, Dragons.VORGRATH_ERUPT, 3.5F, 0.8F);
		soundAt(level, c, SoundEvents.LAVA_POP, 3.0F, 0.6F);
		for (LivingEntity e : candidates(level)) {
			if (!sg.cells.containsKey(BlockPos.containing(e.getX(), floorY() - 0.5, e.getZ())) || e.getY() > floorY() + 1.5) continue;
			burn(level, e, dmg(6), 100);
			lift(e, 0.55);
		}
	}

	/** The lava crusts over (glowing magma); anyone inside it is lifted onto the crust. */
	private void cool(ServerLevel level, Surge sg) {
		for (LivingEntity e : candidates(level))
			if (e.getY() < floorY() && sg.cells.containsKey(BlockPos.containing(e.getX(), floorY() - 0.5, e.getZ()))) e.teleportTo(e.getX(), floorY(), e.getZ());
		for (BlockPos p : sg.cells.keySet()) if (level.getBlockState(p).is(Blocks.LAVA)) level.setBlock(p, MAGMA, Block.UPDATE_ALL);
		soundAt(level, sg.c, SoundEvents.LAVA_EXTINGUISH, 2.5F, 0.6F);
		p(level, ParticleTypes.LARGE_SMOKE, new Vec3(sg.c.x, floorY() + 0.5, sg.c.z), 10, 2.0, 0.02);
	}

	/** The floor as it was. */
	private void restore(ServerLevel level, Surge sg) {
		for (Map.Entry<BlockPos, BlockState> en : sg.cells.entrySet()) {
			BlockState now = level.getBlockState(en.getKey());
			if (now.is(Blocks.MAGMA_BLOCK) || now.is(Blocks.LAVA)) level.setBlock(en.getKey(), en.getValue(), Block.UPDATE_ALL);
		}
	}

	private void restoreSurges(ServerLevel level) {
		for (Surge sg : surges) restore(level, sg);
		surges.clear();
	}

	/** The phase change: the floor heats up in several places (one under a player) and floods as she comes down. */
	private void lavaFlood(ServerLevel level, int warn) {
		Vec3 h = home();
		List<Vec3> spots = new ArrayList<>();
		List<? extends LivingEntity> c = candidates(level);
		if (!c.isEmpty()) {
			LivingEntity e = c.get(random.nextInt(c.size()));
			spots.add(new Vec3(e.getX(), floorY(), e.getZ()));
		}
		for (int tries = 0; spots.size() < 6 && tries < 80; tries++) {
			double a = random.nextDouble() * Mth.TWO_PI, r = 12 + random.nextDouble() * 24;
			Vec3 p = new Vec3(h.x + Math.cos(a) * r, floorY(), h.z + Math.sin(a) * r);
			boolean ok = true;
			for (Vec3 q : spots) if (q.distanceTo(p) < 15) ok = false;
			if (ok) spots.add(p);
		}
		for (Vec3 p : spots) surge(level, p, 5.5 + random.nextDouble() * 2.5, warn, 260);
	}

	/** A column of fire bursting out of the ground; hurts and throws up players on it. */
	private void firePillar(ServerLevel level, Vec3 at, float damage) {
		column(level, at, 4.5);
		for (int i = 0; i < 3; i++) pv(level, Dragons.FIRE_BLAST, at.add(jitter(0.25, 0.0)).add(0, 0.2, 0), new Vec3(random.nextGaussian() * 0.04, 0.45 + random.nextDouble() * 0.35, random.nextGaussian() * 0.04));
		p(level, Dragons.EMBER, at.add(0, 1.5, 0), 6, 0.4, 0.12);
		patch(level, at, 0.6, 36);
		p(level, Dragons.MAGMA_CHUNK, at.add(0, 0.4, 0), 3, 0.3, 0.25);
		p(level, Dragons.CINDER, at.add(0, 3.5, 0), 1, 0.4, 0.02);
		p(level, BASALT_BITS, at.add(0, 0.3, 0), 6, 0.4, 0.15);
		for (LivingEntity e : near(level, at.add(0, 0.9, 0), 1.6)) {
			burn(level, e, damage, 60);
			lift(e, 0.85);
		}
	}

	/** A pillar of flame {@code height} blocks tall, built by each client from one packet. */
	private void column(ServerLevel level, Vec3 at, double height) {
		level.sendParticles(Dragons.FIRE_COLUMN, true, true, at.x, at.y, at.z, 0, 0.0, 1.0, 0.0, height);
	}

	private void launchBomb(ServerLevel level, Vec3 from, Vec3 aim, float damage, boolean big) {
		Vec3 d = aim.subtract(from);
		double horiz = Math.sqrt(d.x * d.x + d.z * d.z);
		int ticks = Math.max(10, (int) Math.ceil(horiz / BOMB_SPEED));
		Vec3 v = new Vec3(d.x / ticks, (d.y + BOMB_GRAVITY * ticks * (ticks + 1) / 2.0) / ticks, d.z / ticks);
		bombs.add(new Bomb(from, v, aim, damage, big));
		// one packet: each client flies the fireball along the same arc (smooth, no gaps between particle packets)
		ShotPayload shot = new ShotPayload(from.x, from.y, from.z, v.x, v.y, v.z, (float) BOMB_GRAVITY, BOMB_LIFE, big);
		for (ServerPlayer pl : level.players())
			if (pl.distanceToSqr(from) < 160 * 160 && ServerPlayNetworking.canSend(pl, ShotPayload.TYPE)) ServerPlayNetworking.send(pl, shot);
		p(level, Dragons.FIRE_BLAST, from, 8, 0.3, 0.12);
		p(level, Dragons.EMBER, from, 8, 0.4, 0.1);
	}

	private void bombBurst(ServerLevel level, Vec3 c, Bomb b) {
		double r = b.big ? 3.2 : 2.6;
		for (int i = 0; i < 12; i++) {
			double a = i * Mth.TWO_PI / 12;
			pv(level, Dragons.FIRE_BLAST, c.add(0, 0.4, 0), new Vec3(Math.cos(a) * 0.4, 0.12, Math.sin(a) * 0.4));
		}
		pv(level, Dragons.FIRE_BLAST, c.add(0, 0.5, 0), new Vec3(0, 0.6, 0));
		radial(level, Dragons.BIG_FLAME, new Vec3(c.x, Math.max(floorY(), Math.floor(c.y)), c.z), 8, 0.18, 0.0);
		column(level, new Vec3(c.x, Math.max(floorY(), Math.floor(c.y)), c.z), b.big ? 3.5 : 2.5);
		p(level, Dragons.MAGMA_CHUNK, c.add(0, 0.4, 0), 14, 0.3, 0.35);
		p(level, Dragons.EMBER, c.add(0, 0.6, 0), 16, 0.6, 0.18);
		p(level, Dragons.CINDER, c.add(0, 1.2, 0), 4, 0.7, 0.03);
		p(level, FLASH, c.add(0, 0.6, 0), 1, 0, 0);
		soundAt(level, c, Dragons.VORGRATH_IMPACT, 2.4F, 0.9F + random.nextFloat() * 0.3F);
		soundAt(level, c, Dragons.VORGRATH_LAVA, 1.5F, 0.8F);
		for (LivingEntity e : near(level, c.add(0, 0.6, 0), r)) {
			burn(level, e, b.damage, 80);
			push(e, c, 0.6, 0.35);
		}
		Vec3 ground = new Vec3(c.x, Math.max(floorY(), Math.floor(c.y)), c.z);
		patch(level, ground, b.big ? 2.4 : 1.8, phase() >= 2 ? 120 : 70);
	}

	/** Sends a fire ring to nearby clients and starts its hit check. */
	private void wave(ServerLevel level, Vec3 c) {
		waves.add(new Wave(c, level.getGameTime()));
		FireRingPayload ring = new FireRingPayload(c.x, c.y, c.z, (float) WAVE_SPEED, (float) WAVE_MAX);
		for (ServerPlayer pl : level.players())
			if (pl.distanceToSqr(c) < 160 * 160 && ServerPlayNetworking.canSend(pl, FireRingPayload.TYPE)) ServerPlayNetworking.send(pl, ring);
	}

	// --- fissures (phase 2) --------------------------------------------------------------------------------------

	/** The floor cracks open: magma lines out from the crash, starting a few blocks from it. */
	private void openFissures(ServerLevel level, Vec3 c) {
		int lines = 6;
		double start = random.nextDouble() * Mth.TWO_PI;
		int floor = Mth.floor(floorY()) - 1;
		for (int i = 0; i < lines; i++) {
			Fissure f = new Fissure();
			double a = start + i * Mth.TWO_PI / lines + (random.nextDouble() - 0.5) * 0.5;
			double len = 14 + random.nextDouble() * 14, drift = (random.nextDouble() - 0.5) * 0.06;
			for (double r = 5; r <= len; r += 0.5) {
				a += drift;
				BlockPos pos = BlockPos.containing(c.x + Math.cos(a) * r, floor, c.z + Math.sin(a) * r);
				Vec3 h = home();
				if (Math.hypot(pos.getX() + 0.5 - h.x, pos.getZ() + 0.5 - h.z) > 38) break;
				if (f.blocks.contains(pos)) continue;
				BlockState was = level.getBlockState(pos);
				if (was.isAir() || was.getBlock() instanceof FogGateBlock || !level.getBlockState(pos.above()).isAir()) continue;
				replaced.putIfAbsent(pos, was);
				level.setBlock(pos, MAGMA, Block.UPDATE_CLIENTS);
				f.blocks.add(pos);
				if (random.nextInt(3) == 0) p(level, MAGMA_BITS, Vec3.atCenterOf(pos.above()), 4, 0.3, 0.15);
			}
			if (!f.blocks.isEmpty()) fissures.add(f);
		}
		nextFlare = level.getGameTime() + 80;
	}

	private void tickFissures(ServerLevel level, long now) {
		if (fissures.isEmpty() || isDeadOrDying()) return;
		if (now >= nextFlare) {
			Fissure f = fissures.get(random.nextInt(fissures.size()));
			f.warnUntil = now + FISSURE_WARN;
			f.flareUntil = f.warnUntil + FISSURE_FLARE;
			nextFlare = f.flareUntil + 50 + random.nextInt(60);
			soundAt(level, Vec3.atCenterOf(f.blocks.get(f.blocks.size() / 2)), Dragons.VORGRATH_LAVA, 3.0F, 0.6F);
		}
		for (Fissure f : fissures) {
			if (now < f.warnUntil) {
				// bubbling and glowing marks along the crack
				if (now % 3 == 0) for (int i = 0; i < f.blocks.size(); i += 2) {
					Vec3 at = Vec3.atBottomCenterOf(f.blocks.get(i).above());
					p(level, WARN, at.add(0, 0.25, 0), 1, 0.2, 0.0);
					if (random.nextInt(4) == 0) p(level, ParticleTypes.LAVA, at, 1, 0.2, 0.0);
				}
			} else if (now < f.flareUntil) {
				if (now == f.warnUntil) {
					soundAt(level, Vec3.atCenterOf(f.blocks.get(f.blocks.size() / 2)), Dragons.VORGRATH_ERUPT, 4.0F, 0.7F);
					for (int i = 0; i < f.blocks.size(); i++) {
						BlockPos b = f.blocks.get(i).above();
						DragonFireBlock.ignite(level, b, FISSURE_FLARE + random.nextInt(8));
						if (i % 3 == 0) column(level, Vec3.atBottomCenterOf(b), 3.0 + random.nextDouble() * 1.5);
					}
				}
				if (now % 3 == 0) for (int i = 0; i < f.blocks.size(); i += 2) {
					Vec3 at = Vec3.atBottomCenterOf(f.blocks.get(i).above());
					pv(level, Dragons.BIG_FLAME, at.add(jitter(0.2, 0.0)), new Vec3(0, 0.1 + random.nextDouble() * 0.1, 0));
					if (random.nextInt(3) == 0) p(level, Dragons.EMBER, at.add(0, 1, 0), 2, 0.3, 0.08);
				}
				if (now % 8 == 0) {
					Vec3 mid = Vec3.atBottomCenterOf(f.blocks.get(f.blocks.size() / 2).above());
					p(level, Dragons.CINDER, mid.add(0, 3, 0), 3, 3.0, 0.02);
					soundAt(level, mid, Dragons.VORGRATH_BREATH, 2.0F, 0.6F);
				}
				if (now % 5 == 0) {
					for (LivingEntity e : candidates(level)) {
						if (e.getY() - floorY() > 3.5) continue;
						for (BlockPos b : f.blocks) {
							double dx = e.getX() - (b.getX() + 0.5), dz = e.getZ() - (b.getZ() + 0.5);
							if (dx * dx + dz * dz < 1.3 * 1.3) {
								burn(level, e, dmg(6), 60);
								lift(e, 0.5);
								break;
							}
						}
					}
				}
			}
		}
	}

	private void restoreFloor(ServerLevel level) {
		for (Map.Entry<BlockPos, BlockState> en : replaced.entrySet())
			if (level.getBlockState(en.getKey()).is(Blocks.MAGMA_BLOCK)) level.setBlock(en.getKey(), en.getValue(), Block.UPDATE_CLIENTS);
		replaced.clear();
		fissures.clear();
	}

	@Override
	public void remove(RemovalReason reason) {
		if (level() instanceof ServerLevel sl) {
			restoreSurges(sl);
			restoreFloor(sl);
			patches.clear();
			pillars.clear();
			rocks.clear();
			bombs.clear();
			waves.clear();
		}
		super.remove(reason);
	}

	// --- shared effects -------------------------------------------------------------------------------------------

	/** Impact on the ground: ash and fire rolling out in a ring, rock and magma flying, a hot flash. */
	private void shockwave(ServerLevel level, Vec3 c, double r) {
		int n = Math.max(16, (int) (r * 4));
		for (int i = 0; i < n; i++) {
			double a = i * Mth.TWO_PI / n, cx = Math.cos(a), cz = Math.sin(a);
			pv(level, Dragons.CINDER, new Vec3(c.x + cx * 0.8, c.y + 0.4, c.z + cz * 0.8), new Vec3(cx, 0.02, cz).scale(r * 0.06));
			pv(level, Dragons.FIRE_BLAST, new Vec3(c.x + cx, c.y + 0.5, c.z + cz), new Vec3(cx, 0.05, cz).scale(r * 0.09));
			pv(level, Dragons.FLAME, new Vec3(c.x + cx * 1.2, c.y, c.z + cz * 1.2), new Vec3(cx, 0.0, cz).scale(r * 0.07));
		}
		p(level, Dragons.MAGMA_CHUNK, c.add(0, 0.5, 0), (int) (r * 4), r * 0.25, 0.35);
		p(level, BASALT_BITS, c.add(0, 0.4, 0), (int) (r * 5), r * 0.3, 0.25);
		p(level, Dragons.EMBER, c.add(0, 1, 0), (int) (r * 4), r * 0.4, 0.1);
		p(level, FLASH, c.add(0, 0.8, 0), 1, 0, 0);
		soundAt(level, c, Dragons.VORGRATH_IMPACT, 4.0F, 0.75F);
	}

	/** Leaving the ground: ash and sparks blown out from under the wings. */
	private void takeoff(ServerLevel level) {
		setFlying(true);
		sound(level, Dragons.VORGRATH_WINGS, 4.5F, 0.5F);
		Vec3 c = position();
		for (int i = 0; i < 20; i++) {
			double a = i * Mth.TWO_PI / 20;
			pv(level, Dragons.CINDER, c.add(Math.cos(a) * 2, 0.4, Math.sin(a) * 2), new Vec3(Math.cos(a), 0.03, Math.sin(a)).scale(0.45));
		}
		p(level, BASALT_BITS, c.add(0, 0.4, 0), 30, 2.5, 0.2);
		p(level, Dragons.EMBER, c.add(0, 1, 0), 30, 3.0, 0.15);
	}

	private void touchdown(ServerLevel level, double r) {
		noPhysics = false;
		setFlying(false);
		setDeltaMovement(Vec3.ZERO);
		shockwave(level, position(), r);
	}

	/** Fire gathering in the mouth before a breath or a spit. */
	private void gather(ServerLevel level, Vec3 mouth) {
		for (int i = 0; i < 3; i++) {
			Vec3 from = mouth.add(random.nextGaussian() * 2, random.nextGaussian() * 1.5, random.nextGaussian() * 2);
			pv(level, Dragons.EMBER, from, mouth.subtract(from).scale(0.1));
		}
		p(level, Dragons.FLAME, mouth.add(0, -0.4, 0), 1, 0.15, 0.0);
		if (tickCount % 3 == 0) p(level, Dragons.FIRE_BLAST, mouth, 1, 0.1, 0.01);
		if (tickCount % 5 == 0) p(level, Dragons.CINDER, mouth.add(0, 0.5, 0), 1, 0.2, 0.01);
	}

	// --- moves ---------------------------------------------------------------------------------------------------------

	/** Opening roar when the gate seals: a blast of fire into the air. */
	private class Wake extends Move {
		Wake() { super("wake", WAKE, 60, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public float turnRate(int t) { return 4; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 18) {
				roar(level, 7.0F);
				for (LivingEntity e : near(level, position(), 9)) hit(level, e, 0, 1.0, 0.3, position());
				Vec3 head = at(4.9, 7.8, 0);
				for (int i = 0; i < 24; i++) pv(level, Dragons.FIRE_BLAST, head, forward().add(jitter(0.3, 0.2)).add(0, 0.7, 0).scale(0.7 + random.nextDouble() * 0.4));
				column(level, head, 9.0);
				radial(level, Dragons.BIG_FLAME, new Vec3(getX(), floorY(), getZ()), 18, 0.35, 0.0);
				p(level, Dragons.EMBER, head, 40, 2.5, 0.12);
				p(level, Dragons.CINDER, head.add(0, 2, 0), 8, 2.0, 0.04);
			}
		}
	}

	private class Bite extends Move {
		private final boolean twice;
		Bite(boolean twice) { super(twice ? "bite2" : "bite", twice ? BITE2 : BITE, twice ? 54 : 34, 0); this.twice = twice; }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			if (d > 12) return 0;
			return d <= 9 && angleTo(t) < 35 ? 28 : 8;
		}
		@Override public float turnRate(int t) { return t < 10 || twice && t > 18 && t < 30 ? 7 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 2) sound(level, Dragons.VORGRATH_GROWL, 3.0F, 1.0F);
			lunge(level, t, 10);
			if (twice) lunge(level, t, 30);
		}
		private void lunge(ServerLevel level, int t, int at) {
			if (t >= at && t < at + 6) setDeltaMovement(forward().scale(0.55).add(0, getDeltaMovement().y, 0));
			if (t == at + 5) {
				sound(level, Dragons.VORGRATH_BITE, 3.0F, 0.7F);
				Vec3 jaw = at(5.4, 1.2, 0);
				for (LivingEntity e : near(level, jaw, 2.8)) {
					hit(level, e, dmg(10), 0.8, 0.3, position());
					scorch(e, 60);
				}
				p(level, Dragons.FIRE_BLAST, jaw, 5, 0.3, 0.06);
				p(level, Dragons.BIG_FLAME, jaw.add(0, -0.6, 0), 3, 0.3, 0.0);
				p(level, Dragons.EMBER, jaw, 10, 0.4, 0.15);
			}
		}
	}

	/** A wide swipe of the burning foreclaw across the front. */
	private class Claw extends Move {
		Claw() { super("claw", CLAW, 40, 40); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d <= 8.5 && angleTo(t) < 60 ? 24 : 0; }
		@Override public float turnRate(int t) { return t < 10 ? 6 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 4) sound(level, Dragons.VORGRATH_GROWL, 3.0F, 0.85F);
			if (t >= 12 && t <= 17) {
				// the claw's path, right to left in front of her
				double k = (t - 12) / 5.0, a = (-70 + k * 140) * Mth.DEG_TO_RAD, r = 5.5;
				Vec3 tip = at(2 + Math.cos(a) * r, 1.2, Math.sin(a) * r);
				p(level, Dragons.FIRE_BLAST, tip, 3, 0.3, 0.05);
				p(level, Dragons.BIG_FLAME, tip.add(0, -1.2, 0), 2, 0.3, 0.0); // the burning claw rakes a trail of flame
				p(level, Dragons.EMBER, tip, 5, 0.4, 0.12);
			}
			if (t == 16) {
				sound(level, Dragons.VORGRATH_WINGS, 3.0F, 0.9F);
				sound(level, Dragons.VORGRATH_BITE, 2.5F, 0.6F);
				for (LivingEntity e : candidates(level)) {
					if (horizontalDistance(e) > 8.5 || angleTo(e) > 75 || Math.abs(e.getY() - getY()) > 4) continue;
					hit(level, e, dmg(10), 1.3, 0.4, position());
					scorch(e, 60);
				}
			}
		}
	}

	private class Tail extends Move {
		private final Set<LivingEntity> hitOnce = new HashSet<>();
		Tail() { super("tail", TAIL, 46, 60); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			int beside = 0;
			for (LivingEntity e : candidates((ServerLevel) level())) if (horizontalDistance(e) < 9.5 && angleTo(e) > 70) beside++;
			if (beside > 0) return 35;
			return d < 6 ? 12 : 0;
		}
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) { hitOnce.clear(); }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 4) sound(level, Dragons.VORGRATH_GROWL, 3.0F, 0.75F);
			if (t >= 16 && t < 26) {
				setYRot(getYRot() + 30.0F);
				yBodyRot = getYRot();
				yHeadRot = getYRot();
				if (t == 16) sound(level, Dragons.VORGRATH_WINGS, 3.0F, 0.65F);
				Vec3 tip = at(-8, 1.0, 0);
				p(level, Dragons.EMBER, tip, 6, 0.6, 0.15);
				p(level, Dragons.FLAME, tip.add(0, -0.9, 0), 3, 0.6, 0.0);
				p(level, Dragons.CINDER, tip.add(0, -0.4, 0), 1, 0.4, 0.03);
				p(level, BASALT_BITS, tip.add(0, -0.8, 0), 3, 0.6, 0.1);
				for (LivingEntity e : near(level, position().add(0, 1, 0), 9.5)) {
					if (hitOnce.add(e)) hit(level, e, dmg(11), 1.5, 0.45, position());
				}
			}
		}
	}

	/** A long sweeping stream of fire; where it touches the ground it keeps burning. */
	private class Breath extends Move {
		/** Mouth (forward, up) every 4 ticks of the charge, measured from the breath animation (she rears her head up). */
		private static final double[][] CHARGE_MOUTH = { { 6.42, 4.41 }, { 6.25, 4.88 }, { 5.9, 5.56 }, { 5.46, 6.18 }, { 5.16, 6.52 }, { 6.35, 4.98 }, { 6.86, 3.13 } };
		private static final float MOUTH_FWD = 6.87F, MOUTH_UP = 3.0F, PITCH = 12.0F;
		private float baseYaw;
		Breath() { super("breath", BREATH, 80, 90); }
		private Vec3 chargeMouth(int t) {
			double k = Math.min(CHARGE_MOUTH.length - 1.001, t / 4.0);
			int i = (int) k;
			double f = k - i;
			double[] a = CHARGE_MOUTH[i], c = CHARGE_MOUTH[i + 1];
			return at(a[0] + (c[0] - a[0]) * f, a[1] + (c[1] - a[1]) * f, 0);
		}
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 5 && d <= 20 && angleTo(t) < 50 ? 25 : 0; }
		@Override public float turnRate(int t) { return t < 20 ? 5 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 0) sound(level, Dragons.VORGRATH_BREATH_CHARGE, 3.0F, 0.7F);
			if (t < 22) gather(level, chargeMouth(t));
			if (t == 20) baseYaw = getYRot();
			if (t >= 22 && t < 62) {
				float spread = phase() >= 2 ? 40 : 25;
				float yaw = baseYaw - spread + (t - 22) / 40.0F * spread * 2;
				setYRot(yaw);
				yBodyRot = yaw;
				yHeadRot = yaw;
				breath(MOUTH_FWD, MOUTH_UP, PITCH);
				float r = yaw * Mth.DEG_TO_RAD;
				Vec3 dir = new Vec3(-Mth.sin(r) * Mth.cos(PITCH * Mth.DEG_TO_RAD), -Mth.sin(PITCH * Mth.DEG_TO_RAD), Mth.cos(r) * Mth.cos(PITCH * Mth.DEG_TO_RAD));
				Vec3 mouth = at(MOUTH_FWD, MOUTH_UP, 0);
				if (t == 22) sound(level, Dragons.VORGRATH_IGNITE, 3.0F, 0.6F);
				if (t % 7 == 0) sound(level, Dragons.VORGRATH_BREATH, 3.0F, 0.8F + random.nextFloat() * 0.2F);
				if (t % 3 == 0) for (LivingEntity e : inCone(level, mouth, dir, 18, 12)) burn(level, e, dmg(3.5F), 80);
				if (t % 6 == 0) {
					BlockHitResult hit = level.clip(new ClipContext(mouth, mouth.add(dir.scale(20)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, Vorgrath.this));
					if (hit.getType() == HitResult.Type.BLOCK)
						patch(level, hit.getLocation(), 1.8, phase() >= 2 ? 140 : 80);
				}
			}
			if (t == 62) stopBreath();
		}
		@Override public void end(DragonBoss b, ServerLevel level) { stopBreath(); }
	}

	/** Rears back and spits magma bombs that arc onto marked spots around the target (phase 2: more). */
	private class Bombs extends Move {
		Bombs() { super("bombs", BOMBS, 60, 100); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 8 && d <= 30 ? 20 : d >= 5 ? 5 : 0; }
		@Override public float turnRate(int t) { return t < 16 ? 6 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 6) sound(level, Dragons.VORGRATH_BREATH_CHARGE, 2.5F, 1.1F);
			if (t >= 8 && t < 20) {
				// the head rears back (3.5, 7.8) and snaps forward to the spit (6.8, 2.6), measured from the animation
				double k = Math.max(0, (t - 12) / 8.0);
				gather(level, at(3.5 + 3.3 * k, 7.8 - 5.2 * k, 0));
			}
			if (t == 20 && target != null) {
				sound(level, Dragons.VORGRATH_BOMB, 3.5F, 0.7F);
				Vec3 mouth = at(6.84, 2.62, 0);
				Vec3 aim = new Vec3(target.getX(), floorY(), target.getZ());
				launchBomb(level, mouth, inArena(aim.add(target.getDeltaMovement().scale(6)), 38), dmg(9), true);
				int extra = phase() >= 2 ? 4 : 2;
				for (int i = 0; i < extra; i++) {
					double a = random.nextDouble() * Mth.TWO_PI, r = 3.5 + random.nextDouble() * 4;
					launchBomb(level, mouth, inArena(aim.add(Math.cos(a) * r, 0, Math.sin(a) * r), 38), dmg(7), false);
				}
			}
		}
	}

	/** Paws the ground, then charges in a straight line across the arena, trampling and burning what it hits. */
	private class Charge extends Move {
		private static final int RUN = 20, STOP = 48, SKID = 54;
		private final Set<LivingEntity> hitOnce = new HashSet<>();
		private Vec3 dir;
		Charge() { super("charge", CHARGE, 72, 160); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 11 ? 22 : d >= 7 ? 6 : 0; }
		@Override public float turnRate(int t) { return t < RUN - 2 ? 8 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			hitOnce.clear();
			dir = null;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 2) sound(level, Dragons.VORGRATH_ROAR, 3.5F, 1.2F);
			if (t < RUN && t % 5 == 0) {
				sound(level, Dragons.VORGRATH_STEP, 2.5F, 0.6F);
				p(level, BASALT_BITS, at(3.5, 0.2, 1.4), 8, 0.4, 0.15);
				p(level, Dragons.EMBER, at(3.5, 0.4, 1.4), 4, 0.4, 0.1);
			}
			if (t == RUN) {
				dir = forward();
				sound(level, Dragons.VORGRATH_ROAR_DEEP, 4.0F, 1.1F);
			}
			if (t >= RUN && t < SKID && dir != null) {
				double speed = t < STOP ? 0.95 : 0.95 * (SKID - t) / (double) (SKID - STOP);
				Vec3 next = position().add(dir.scale(speed));
				if (t < STOP && home().distanceTo(new Vec3(next.x, home().y, next.z)) > 38) {
					// the cliff: stop short
					setDeltaMovement(Vec3.ZERO);
					return;
				}
				setDeltaMovement(dir.x * speed, getDeltaMovement().y, dir.z * speed);
				if (t % 4 == 0) {
					sound(level, Dragons.VORGRATH_STEP, 3.0F, 0.6F + random.nextFloat() * 0.2F);
					p(level, BASALT_BITS, at(-1, 0.2, 0), 10, 1.5, 0.2);
				}
				p(level, Dragons.EMBER, at(0, 2, 0), 3, 1.5, 0.1);
				p(level, Dragons.BIG_FLAME, at(-1 + random.nextDouble() * 4, 2.6, 0), 2, 0.8, 0.0);
				if (t % 4 == 0 && t < STOP) patch(level, new Vec3(getX(), floorY(), getZ()), 1.6, 60);
				Vec3 front = at(3.5, 1.2, 0);
				for (LivingEntity e : near(level, front, 3.8)) {
					if (!hitOnce.add(e)) continue;
					hit(level, e, dmg(13), 2.0, 0.6, position());
					scorch(e, 60);
				}
			}
			if (t == STOP) sound(level, Dragons.VORGRATH_GROWL, 3.0F, 0.7F);
		}
	}

	/**
	 * The eruption slam's pillars: the first erupts {@link #ERUPT_FIRST} ticks after the slam, each next one 1.7 blocks
	 * further out {@link #ERUPT_STEP} half-ticks later. 1.7.0 (Logan: with Speed I almost impossible to dodge): 14 and
	 * 5 (~13.6 blocks a second, 1.05 s to step off the line 10 blocks out); up to 1.6.0 10 and 4 (17 blocks a second, 0.8 s).
	 */
	private static final int ERUPT_FIRST = 14, ERUPT_STEP = 5;

	/** Slams the ground: lines of fire pillars race out in every direction (one at the target). */
	private class Eruption extends Move {
		Eruption() { super("eruption", ERUPTION, 52, 80); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d <= 22 ? (phase() >= 2 ? 22 : 18) : 0; }
		@Override public float turnRate(int t) { return t < 12 ? 6 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 4) sound(level, Dragons.VORGRATH_GROWL, 3.0F, 0.8F);
			if (t == 16) {
				Vec3 c = at(3.0, 0, 0);
				shockwave(level, c, 4);
				sound(level, Dragons.VORGRATH_ERUPT, 4.0F, 0.6F);
				for (LivingEntity e : near(level, c.add(0, 1, 0), 4.2)) {
					hit(level, e, dmg(9), 1.0, 0.5, c);
					scorch(e, 40);
				}
				int lines = phase() >= 2 ? 10 : 6;
				float base = target != null ? yawTo(target.position()) : getYRot();
				long now = level.getGameTime();
				for (int l = 0; l < lines; l++) {
					float yaw = (base + l * 360.0F / lines) * Mth.DEG_TO_RAD;
					for (int k = 0; k < 12; k++) {
						double dist = 4.5 + k * 1.7;
						Vec3 at = new Vec3(getX() - Mth.sin(yaw) * dist, floorY(), getZ() + Mth.cos(yaw) * dist);
						if (home().distanceTo(new Vec3(at.x, home().y, at.z)) > 40) break;
						pillars.add(new Pillar(at, now + ERUPT_FIRST + k * ERUPT_STEP / 2, dmg(8)));
					}
				}
			}
			if (t > 26 && t <= 48 && t % 4 == 2) sound(level, Dragons.VORGRATH_ERUPT, 2.5F, 0.8F + (t - 26) * 0.01F);
		}
	}

	private class Roar extends Move {
		Roar() { super("roar", ROAR, 40, 300); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			int close = 0;
			for (LivingEntity e : candidates((ServerLevel) level())) if (horizontalDistance(e) < 7) close++;
			return close >= 2 ? 15 : close == 1 && d < 4 ? 6 : 0;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 12) {
				roar(level, 6.0F);
				for (LivingEntity e : near(level, position().add(0, 1, 0), 9.5)) {
					hit(level, e, dmg(2), 1.4, 0.3, position());
					scorch(e, 40);
				}
				radial(level, Dragons.FIRE_BLAST, position().add(0, 2.2, 0), 36, 0.9, 0.05);
				radial(level, Dragons.BIG_FLAME, new Vec3(getX(), floorY(), getZ()), 24, 0.45, 0.0);
				radial(level, Dragons.FLAME, new Vec3(getX(), floorY(), getZ()), 30, 0.7, 0.0);
				radial(level, Dragons.CINDER, position().add(0, 0.6, 0), 20, 0.55, 0.02);
				p(level, Dragons.EMBER, at(6.8, 3.7, 0), 30, 2.0, 0.15);
			}
		}
	}

	/**
	 * Half health (1.6.0; Logan: a build-up where she channels, then bursts with power that sets off every explosion
	 * around her, longer and more iconic; 7.5 s up to 1.5.0): rises over the middle of the arena and roars at the sky
	 * ({@link #SUMMON}), then channels the arena's fire for 5.5 s ({@link #CHANNEL_START} - {@link #CHANNEL_END}):
	 * streams of fire pour from the pillar crowns and the moat into an orb swelling at her chest (clients draw them, from
	 * {@link ChannelPayload}), her phase-2 glow comes on, the pillars crack and roar, the floor starts to glow where it
	 * will flood, a heartbeat quickens and the ground trembles. She wraps her wings round the orb (the hush), then
	 * bursts ({@link #BURST}): every pillar explodes at once throwing burning debris, the floor floods and cracks open,
	 * the moat erupts all round and a ring of fire races out across the floor (jump it). She roars in the inferno, dives
	 * and crashes down ({@link #CRASH}). Invulnerable throughout.
	 */
	private class PhaseChange extends Move {
		private int nextBeat;
		PhaseChange() { super("phase", PHASE, PHASE_TICKS, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public float turnRate(int t) { return t < CHANNEL_START ? 4 : t < BURST ? 0.6F : t < DIVE ? 2 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			takeoff(level);
			setXRot(0.0F);
			siegeAt = Integer.MAX_VALUE;
			stumps.clear();
			nextBeat = CHANNEL_START;
			sound(level, Dragons.VORGRATH_HURT, 5.0F, 0.55F);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 center = home();
			Vec3 hover = new Vec3(center.x, floorY() + 12, center.z);
			if (t < 30) {
				Vec3 d = hover.subtract(position());
				setDeltaMovement(d.scale(0.08).add(0, 0.05, 0));
				if (t % 8 == 0) sound(level, Dragons.VORGRATH_WINGS, 4.0F, 0.55F);
			} else if (t < DIVE) {
				// hangs over the middle, bobbing a little (less while she channels)
				double bob = t < CHANNEL_START || t >= BURST ? 0.05 : 0.015;
				setDeltaMovement(hover.subtract(position()).scale(0.1).add(0, Math.sin(t * 0.15) * bob, 0));
				if ((t < CHANNEL_START || t >= BURST + 20) && t % 10 == 0) sound(level, Dragons.VORGRATH_WINGS, 3.0F, 0.55F);
			}
			if (t == SUMMON) {
				// roars at the sky: the arena's fire answers
				roar(level, 9.0F);
				radial(level, Dragons.FIRE_BLAST, position().add(0, 4, 0), 32, 0.9, 0.1);
				column(level, at(1.0, 5.0, 0), 8.0);
				p(level, FLASH, position().add(0, 4, 0), 1, 0, 0);
			}
			if (t == CHANNEL_START) channelStart(level);
			if (t >= CHANNEL_START && t < CHANNEL_END) channel(level, t, (t - CHANNEL_START) / (float) (CHANNEL_END - CHANNEL_START));
			if (t == CHANNEL_START + 54) lavaFlood(level, BURST - t); // the floor glows for 3.5 s, then floods at the burst
			if (t == CHANNEL_END) {
				// the hush: she wraps herself round the fire, draws one long breath; the heartbeat stops
				sound(level, Dragons.VORGRATH_BREATH_CHARGE, 7.0F, 0.4F);
				soundAt(level, orb(), SoundEvents.RESPAWN_ANCHOR_CHARGE, 6.0F, 0.5F);
			}
			if (t > CHANNEL_END && t < BURST && t % 2 == 0) p(level, Dragons.EMBER, orb(), 6, 2.5, 0.05);
			if (t == BURST) burst(level);
			if (t > BURST && t < DIVE) aftermath(level, t, center);
			if (t >= DIVE && t < CRASH) {
				Vec3 goal = new Vec3(center.x, floorY(), center.z);
				Vec3 d = goal.subtract(position());
				setDeltaMovement(d.scale(1.0 / (CRASH - t)));
				p(level, Dragons.FIRE_BLAST, position().add(0, 2, 0), 4, 1.2, 0.05);
				p(level, Dragons.BIG_FLAME, position().add(0, 1, 0), 4, 1.5, 0.0);
				if (t == DIVE) sound(level, Dragons.VORGRATH_WINGS, 5.0F, 0.45F);
			}
			if (t == CRASH) crash(level);
			if (t == CRASH + 6) roar(level, 7.0F);
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			setFlying(false);
			siegeAt = tickCount + 300;
			nextSurge = level.getGameTime() + 200;
			stumps.clear();
		}

		/** Tells clients where the fire streams come from: the pillar crowns and the moat all round (around her, without an arena). */
		private void channelStart(ServerLevel level) {
			List<Vec3> from = new ArrayList<>();
			Vec3 h = home();
			if (fight() != null && fight().kind().layout() instanceof AshArena arena) {
				BlockPos o = fight().origin();
				for (AshArena.Pillar pl : arena.pillars()) from.add(new Vec3(o.getX() + pl.x() + 0.5, o.getY() + pl.height() + 1.0, o.getZ() + pl.z() + 0.5));
				for (Vec3 m : moat(8, 0.3)) from.add(m.add(0, 1.0, 0));
			} else {
				for (int i = 0; i < 8; i++) {
					double a = i * Mth.TWO_PI / 8;
					from.add(new Vec3(h.x + Math.cos(a) * 18, floorY() + 0.5, h.z + Math.sin(a) * 18));
				}
			}
			ChannelPayload msg = new ChannelPayload(getId(), floorY(), from);
			for (ServerPlayer pl : level.players())
				if (pl.distanceToSqr(Vorgrath.this) < 160 * 160 && ServerPlayNetworking.canSend(pl, ChannelPayload.TYPE)) ServerPlayNetworking.send(pl, msg);
			sound(level, Dragons.VORGRATH_BREATH_CHARGE, 6.0F, 0.5F);
			soundAt(level, orb(), SoundEvents.PORTAL_TRIGGER, 6.0F, 0.5F);
		}

		/** The build-up: ash and embers swirling, the pillars cracking and roaring, a heartbeat quickening. */
		private void channel(ServerLevel level, int t, float k) {
			Vec3 c = home();
			level.sendParticles(ParticleTypes.ASH, true, true, c.x, floorY() + 6, c.z, 15 + (int) (15 * k), 22, 5, 22, 0.1);
			if (t % 2 == 0) level.sendParticles(Dragons.EMBER, true, true, c.x, floorY() + 3, c.z, 4 + (int) (6 * k), 20, 2, 20, 0.05);
			if (t % 4 == 0) level.sendParticles(Dragons.CINDER, true, true, c.x, floorY() + 2, c.z, 3, 20, 1, 20, 0.02);
			if (t >= nextBeat) {
				// a heartbeat, deeper and faster as the fire gathers
				soundAt(level, orb(), SoundEvents.WARDEN_HEARTBEAT, 6.0F, 0.45F + 0.3F * k);
				soundAt(level, orb(), Dragons.VORGRATH_LAVA, 3.0F, 0.5F + 0.2F * k);
				nextBeat = t + (int) (26 - 17 * k);
			}
			if (t == CHANNEL_START + 60) soundAt(level, orb(), SoundEvents.PORTAL_TRIGGER, 6.0F, 0.75F);
			if (!(fight() != null && fight().kind().layout() instanceof AshArena arena)) return;
			BlockPos o = fight().origin();
			int every = Math.max(2, (int) (8 - 6 * k));
			for (AshArena.Pillar pl : arena.pillars()) {
				Vec3 base = new Vec3(o.getX() + pl.x() + 0.5, o.getY(), o.getZ() + pl.z() + 0.5);
				Vec3 crown = base.add(0, pl.height() + 0.5, 0);
				// the burning crown flares higher and higher
				if (t % 3 == 0) pv(level, Dragons.BIG_FLAME, crown.add(jitter(0.6, 0.0)), new Vec3(0, 0.08 + 0.12 * k, 0));
				if (k > 0.4F && t % 5 == 0) column(level, crown.add(0, -0.5, 0), 2.0 + 4.0 * k);
				if (t % 20 == 0) soundAt(level, crown, SoundEvents.FIRE_AMBIENT, 3.0F, 0.5F + 0.3F * k);
				// cracks run up the stone: chips of obsidian, spurts of fire
				if (random.nextInt(every) == 0) {
					double a = random.nextDouble() * Mth.TWO_PI, up = 1 + random.nextDouble() * (pl.height() - 1);
					Vec3 at = base.add(Math.cos(a) * (pl.radius() + 0.6), up, Math.sin(a) * (pl.radius() + 0.6));
					p(level, OBSIDIAN_BITS, at, 4, 0.2, 0.15);
					pv(level, Dragons.FIRE_BLAST, at, new Vec3(Math.cos(a) * 0.15, 0.05, Math.sin(a) * 0.15));
					if (k > 0.5F && random.nextInt(3) == 0) soundAt(level, at, SoundEvents.DEEPSLATE_BREAK, 2.0F, 0.5F);
				}
			}
		}

		/** Everything goes off at once. */
		private void burst(ServerLevel level) {
			enterPhase(2);
			Vec3 o = orb(), c = home(), floor = new Vec3(c.x, floorY(), c.z);
			// the orb bursts: a sphere of fire, a pillar of flame under her, a hot white flash
			for (int i = 0; i < 3; i++) p(level, FLASH, o.add(jitter(2.0, 1.0)), 1, 0, 0);
			for (int i = 0; i < 70; i++) {
				Vec3 d = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.7, random.nextGaussian()).normalize();
				pv(level, Dragons.FIRE_BLAST, o.add(d.scale(1.5)), d.scale(1.1 + random.nextDouble() * 0.7));
			}
			radial(level, Dragons.FIRE_BLAST, o, 48, 1.6, 0.05);
			p(level, Dragons.EMBER, o, 160, 6.0, 0.4);
			p(level, Dragons.CINDER, o.add(0, 2, 0), 24, 5.0, 0.05);
			column(level, floor, 18.0);
			radial(level, Dragons.BIG_FLAME, floor, 36, 0.5, 0.0);
			roar(level, 10.0F);
			sound(level, SoundEvents.GENERIC_EXPLODE.value(), 8.0F, 0.45F);
			sound(level, SoundEvents.LIGHTNING_BOLT_THUNDER, 10.0F, 0.6F);
			sound(level, Dragons.VORGRATH_ERUPT, 8.0F, 0.5F);
			sound(level, SoundEvents.DRAGON_FIREBALL_EXPLODE, 6.0F, 0.5F);
			// the blast shoves everyone near the middle outward (no damage: the ring and the pillars hurt)
			for (LivingEntity e : near(level, floor.add(0, 1, 0), 14)) push(e, floor, 0.5, 0.3);
			// a ring of fire rolls out across the floor
			wave(level, floor);
			explodePillars(level);
			eruptMoat(level);
			openFissures(level, floor);
			nextFlare = level.getGameTime() + 24; // the first crack flares right away
		}

		/** She roars in the inferno; the pillar stumps keep spouting fire, the moat keeps erupting round the walls. */
		private void aftermath(ServerLevel level, int t, Vec3 c) {
			level.sendParticles(ParticleTypes.ASH, true, true, c.x, floorY() + 6, c.z, 25, 22, 6, 22, 0.12);
			if (t % 2 == 0) level.sendParticles(Dragons.EMBER, true, true, c.x, floorY() + 4, c.z, 10, 20, 3, 20, 0.08);
			if (t % 3 == 0) p(level, Dragons.FIRE_BLAST, orb(), 2, 2.0, 0.05);
			int s = t - BURST;
			if (s % 8 == 0 && s <= 32) for (Vec3 st : stumps) column(level, st, 5.0 + random.nextDouble() * 5.0);
			if (s == 14) sound(level, SoundEvents.GENERIC_EXPLODE.value(), 6.0F, 0.6F);
		}

		/** Crashes down in the middle: shockwave, burning floor, a ring of fire pillars round her. */
		private void crash(ServerLevel level) {
			touchdown(level, 16);
			Vec3 c = position();
			sound(level, Dragons.VORGRATH_ERUPT, 6.0F, 0.5F);
			sound(level, SoundEvents.GENERIC_EXPLODE.value(), 6.0F, 0.6F);
			for (LivingEntity e : near(level, c.add(0, 1, 0), 16)) {
				hit(level, e, dmg(10), 1.8, 0.7, c);
				scorch(e, 60);
			}
			patch(level, new Vec3(c.x, floorY(), c.z), 6.0, 100);
			for (int i = 0; i < 12; i++) {
				double a = i * Mth.TWO_PI / 12;
				column(level, new Vec3(c.x + Math.cos(a) * 9, floorY(), c.z + Math.sin(a) * 9), 7.0);
			}
		}
	}

	/** Where the orb of fire she gathers at her phase change sits (as drawn: {@link #ORB_FWD}, {@link #ORB_UP}). */
	private Vec3 orb() {
		return at(ORB_FWD, ORB_UP, 0);
	}

	/** Points on the moat's lava all round the arena (not over the tunnel), n of them, {@code jitter} radians apart at random. */
	private List<Vec3> moat(int n, double jitter) {
		List<Vec3> out = new ArrayList<>();
		if (fight() == null) return out;
		BlockPos o = fight().origin();
		for (int i = 0; i < n; i++) {
			double a = Math.PI / 2 + (i + 0.5) * Mth.TWO_PI / n + (random.nextDouble() - 0.5) * jitter;
			if (Math.abs(Mth.wrapDegrees((a - Math.PI / 2) * Mth.RAD_TO_DEG)) < 22) continue; // the tunnel to the gate
			out.add(new Vec3(o.getX() + 0.5 + Math.cos(a) * (AshArena.R + 4), o.getY() - 2.0, o.getZ() + 0.5 + Math.sin(a) * (AshArena.R + 4)));
		}
		return out;
	}

	/** The burst sets the moat off: geysers of fire racing round the arena's edge. */
	private void eruptMoat(ServerLevel level) {
		if (fight() == null || !(fight().kind().layout() instanceof AshArena)) return;
		List<Vec3> spots = moat(18, 0.15);
		for (int i = 0; i < spots.size(); i++) {
			Vec3 m = spots.get(i);
			column(level, m, 12.0 + random.nextDouble() * 10.0);
			pv(level, Dragons.FIRE_BLAST, m.add(0, 1, 0), new Vec3(0, 0.9, 0));
			p(level, Dragons.MAGMA_CHUNK, m.add(0, 1, 0), 8, 1.0, 0.5);
			if (i % 3 == 0) soundAt(level, m, Dragons.VORGRATH_ERUPT, 4.0F, 0.6F + random.nextFloat() * 0.2F);
		}
	}

	/**
	 * Every pillar explodes at once (the phase change's burst): the stone is gone in a blast of fire and magma, a pillar
	 * of flame shoots up where it stood, burning debris flies out onto marked spots, and anyone close is burnt and thrown.
	 */
	private void explodePillars(ServerLevel level) {
		if (fight() == null || !(fight().kind().layout() instanceof AshArena arena)) return;
		BlockPos o = fight().origin();
		for (BlockPos pos : arena.pillarBlocks(o)) {
			BlockState st = level.getBlockState(pos);
			if (!AshArena.isPillarBlock(st)) continue;
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			// stone crumbs from some of it (vanilla particles: every block at once filled the shared particle group)
			if (random.nextInt(4) == 0)
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), true, true, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 5, 0.4, 0.4, 0.4, 0.5);
		}
		for (AshArena.Pillar pl : arena.pillars()) {
			Vec3 base = new Vec3(o.getX() + pl.x() + 0.5, o.getY(), o.getZ() + pl.z() + 0.5);
			Vec3 mid = base.add(0, pl.height() * 0.5, 0);
			stumps.add(base);
			soundAt(level, mid, Dragons.VORGRATH_IMPACT, 5.0F, 0.55F);
			soundAt(level, mid, Dragons.VORGRATH_ERUPT, 4.0F, 0.7F);
			soundAt(level, mid, SoundEvents.GENERIC_EXPLODE.value(), 4.0F, 0.7F);
			column(level, base, 18.0 + random.nextDouble() * 6.0);
			for (int i = 0; i < 4; i++) radial(level, Dragons.FIRE_BLAST, base.add(0, 1 + i * pl.height() / 4.0, 0), 14, 0.8 + i * 0.1, 0.15);
			radial(level, Dragons.BIG_FLAME, base, 14, 0.35, 0.0);
			p(level, Dragons.MAGMA_CHUNK, mid, 40, 1.8, 0.6);
			p(level, Dragons.EMBER, mid, 50, 2.5, 0.3);
			p(level, Dragons.CINDER, mid.add(0, 3, 0), 10, 2.0, 0.05);
			p(level, OBSIDIAN_BITS, mid, 40, 1.5, 0.5);
			p(level, FLASH, mid, 1, 0, 0);
			// burning debris thrown out onto the floor around it
			for (int i = 0; i < 2; i++) {
				double a = random.nextDouble() * Mth.TWO_PI, r = 7 + random.nextDouble() * 8;
				Vec3 aim = inArena(new Vec3(base.x + Math.cos(a) * r, floorY(), base.z + Math.sin(a) * r), 38);
				launchBomb(level, base.add(0, pl.height() * 0.6, 0), aim, dmg(6), false);
			}
			for (LivingEntity e : near(level, base.add(0, 1, 0), pl.radius() + 4)) {
				burn(level, e, dmg(6), 60);
				push(e, base, 1.0, 0.4);
			}
		}
	}

	// --- air attacks ------------------------------------------------------------------------------------------------------

	/** Takes off, flies a straight pass over the target breathing fire onto the ground: a carpet of fire that keeps burning. */
	private class Strafe extends AirMove {
		private static final float PITCH = 55.0F, MOUTH_FWD = 6.6F, MOUTH_UP = 1.8F;
		private Vec3 from, to;
		Strafe() { super("strafe", STRAFE, 96, 300); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 8 ? 14 : 3; }
		@Override public float turnRate(int t) { return t < 16 ? 6 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			double cruise = floorY() + 8;
			if (t == 6) takeoff(level);
			if (t >= 6 && t < 20) setDeltaMovement(forward().scale(0.15).add(0, (cruise - getY()) * 0.12, 0));
			if (t == 20) {
				from = position();
				Vec3 aim = target != null ? target.position() : at(12, 0, 0);
				Vec3 d = aim.subtract(from).multiply(1, 0, 1);
				d = d.lengthSqr() < 1 ? forward() : d.normalize();
				Vec3 end = inArena(aim.add(d.scale(14)), 34);
				to = new Vec3(end.x, cruise, end.z);
				sound(level, Dragons.VORGRATH_BREATH_CHARGE, 3.0F, 0.9F);
			}
			if (t > 20 && t <= 62 && to != null) {
				double s = (t - 20) / 42.0;
				Vec3 at = from.lerp(to, s);
				setDeltaMovement(new Vec3(at.x, cruise, at.z).subtract(position()));
				turnTo(to.add(to.subtract(from)), 30);
				if (t >= 26 && t <= 60) {
					breath(MOUTH_FWD, MOUTH_UP, PITCH);
					Vec3 mouth = at(MOUTH_FWD, MOUTH_UP, 0);
					double ahead = (mouth.y - floorY()) / Math.tan(PITCH * Mth.DEG_TO_RAD);
					Vec3 ground = new Vec3(mouth.x + forward().x * ahead, floorY(), mouth.z + forward().z * ahead);
					if (t % 7 == 0) sound(level, Dragons.VORGRATH_BREATH, 3.0F, 0.9F);
					if (t % 3 == 0) for (LivingEntity e : near(level, ground.add(0, 1, 0), 3.2)) burn(level, e, dmg(phase() >= 2 ? 4 : 3), 80);
					if (t % 4 == 0) patch(level, ground, 2.0, phase() >= 2 ? 160 : 90);
				}
				if (t > 60) stopBreath();
			}
			if (t > 62 && t < 80 && to != null) {
				Vec3 land = new Vec3(to.x, floorY(), to.z);
				setDeltaMovement(land.subtract(position()).scale(1.0 / Math.max(1, 80 - t)));
			}
			if (t == 80) touchdown(level, 4);
		}
	}

	/**
	 * Meteor dive: climbs high over the target, marks a spot under it (follows the target, then locks), plunges onto
	 * it wreathed in fire; fire pillars burst in a ring around the crater; stuck for two seconds afterwards. As the
	 * end of a sky siege ({@code finale}) it starts in the air, {@code skip} ticks into the dive, flying over from
	 * wherever she is.
	 */
	private class MeteorDive extends AirMove {
		private static final int LAUNCH = 8, TOP = 30, LOCK = 44, PLUNGE = 52, IMPACT = 60, STUCK_UNTIL = 100;
		private final int skip;
		private final boolean finale;
		private Vec3 mark;
		private boolean locked;
		MeteorDive() { this("meteor", 0, false); }
		MeteorDive(String name, int skip, boolean finale) {
			super(name, METEOR, 110 - skip, finale ? 0 : 420);
			this.skip = skip;
			this.finale = finale;
		}
		@Override public int animOffset() { return skip; }
		@Override protected int airWeight(LivingEntity t, double d) { return finale ? 0 : d >= 6 ? 16 : 5; }
		@Override public float turnRate(int t) { return t + skip < LAUNCH ? 6 : 0; }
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
			if (finale) siegeAt = tickCount + siegeGap();
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int tick) {
			int t = tick + skip;
			double top = floorY() + 18;
			if (t == 2) sound(level, Dragons.VORGRATH_GROWL, 3.0F, 0.75F);
			if (t == LAUNCH) takeoff(level);
			if (t > LAUNCH && t < TOP) {
				Vec3 over = target != null ? position().lerp(target.position(), 0.4) : position();
				flyTo(inArena(new Vec3(over.x, top, over.z), 36), 0.12, finale ? 1.7 : 1.0);
				if (t % 8 == 0) sound(level, Dragons.VORGRATH_WINGS, 4.0F, 0.55F);
			}
			if (t == TOP) {
				roar(level, 6.0F);
				radial(level, Dragons.FIRE_BLAST, at(2.6, 8.8, 0), 20, 0.6, 0.3);
			}
			if (t >= TOP && t < PLUNGE) {
				if (!locked && target != null) mark = inArena(new Vec3(target.getX(), floorY(), target.getZ()), 36);
				if (t == LOCK) {
					locked = true;
					sound(level, Dragons.VORGRATH_BREATH_CHARGE, 3.0F, 1.3F);
				}
				if (mark != null) {
					flyTo(new Vec3(mark.x, top + Math.sin(t * 0.3) * 0.4, mark.z), finale ? 0.12 : 0.08, finale ? 1.2 : 0.6);
					turnTo(mark, 8);
					if (t % 2 == 0) {
						ring(level, mark, 6.0, 40, locked ? WARN_LOCKED : WARN);
						ring(level, mark, 3.0, 20, locked ? WARN_LOCKED : WARN);
					}
					if (locked && t % 3 == 0) p(level, Dragons.EMBER, mark.add(0, 0.4, 0), 4, 2.5, 0.02);
				}
				if (t % 8 == 0) sound(level, Dragons.VORGRATH_WINGS, 3.5F, 0.55F);
			}
			if (t == PLUNGE) {
				sound(level, Dragons.VORGRATH_WINGS, 5.0F, 0.4F);
				sound(level, Dragons.VORGRATH_ROAR, 4.0F, 1.2F);
				sound(level, Dragons.VORGRATH_IGNITE, 4.0F, 0.5F);
			}
			if (t >= PLUNGE && t < IMPACT && mark != null) {
				setDeltaMovement(mark.subtract(position()).scale(1.0 / (IMPACT - t)));
				// a falling star: wreathed in fire, trailing smoke
				p(level, Dragons.FIRE_BLAST, position().add(0, 2.5, 0), 8, 1.3, 0.05);
				p(level, Dragons.BIG_FLAME, position().add(0, 1.5, 0), 6, 1.8, 0.0);
				p(level, Dragons.FIREBALL, at(4, 3, 0), 2, 1.0, 0.0);
				p(level, Dragons.CINDER, position().add(0, 5, 0), 2, 1.5, 0.03);
				p(level, Dragons.EMBER, position().add(0, 3, 0), 8, 1.5, 0.1);
			}
			if (t == IMPACT) {
				touchdown(level, 9);
				Vec3 c = position();
				sound(level, Dragons.VORGRATH_ERUPT, 5.0F, 0.55F);
				for (LivingEntity e : near(level, c.add(0, 1, 0), 7)) {
					hit(level, e, dmg(16), 1.7, 0.7, c);
					scorch(e, 80);
				}
				long now = level.getGameTime();
				int n = phase() >= 2 ? 16 : 10;
				for (int i = 0; i < n; i++) {
					double a = i * Mth.TWO_PI / n + random.nextDouble() * 0.2;
					pillars.add(new Pillar(new Vec3(c.x + Math.cos(a) * 8, floorY(), c.z + Math.sin(a) * 8), now + 6, dmg(7)));
					if (phase() >= 2) pillars.add(new Pillar(new Vec3(c.x + Math.cos(a + 0.2) * 12, floorY(), c.z + Math.sin(a + 0.2) * 12), now + 14, dmg(7)));
				}
				patch(level, new Vec3(c.x, floorY(), c.z), 4.5, phase() >= 2 ? 120 : 70);
			}
			if (t > IMPACT && t < STUCK_UNTIL && t % 5 == 0) {
				p(level, Dragons.CINDER, position().add(0, 1.5, 0), 2, 2.5, 0.03);
				p(level, Dragons.EMBER, at(4.5, 0.5, 0), 4, 0.6, 0.12);
			}
			if (t == IMPACT + 12) sound(level, Dragons.VORGRATH_GROWL, 3.0F, 0.65F);
		}
	}

	/** Hovers out of reach and spits six fireballs at the target (phase 2: one at someone else each time), then lands. */
	private class Rain extends AirMove {
		private static final int LAUNCH = 8, SINK = 84, LAND = 100;
		private static final int[] SPITS = { 28, 36, 44, 52, 60, 68 };
		private Vec3 anchor;
		Rain() { super("rain", RAIN, 108, 400); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 9 ? 16 : 6; }
		@Override public float turnRate(int t) { return t < LAUNCH || t >= 20 && t < SINK ? 7 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			Vec3 back = target != null ? position().subtract(target.position()).multiply(1, 0, 1) : forward().scale(-1);
			back = back.lengthSqr() < 1.0E-4 ? forward().scale(-1) : back.normalize();
			anchor = inArena(position().add(back.scale(4)), 34);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == LAUNCH) takeoff(level);
			if (t > LAUNCH && t < SINK) {
				flyTo(new Vec3(anchor.x, floorY() + 9 + Math.sin(t * 0.12) * 0.6, anchor.z), t < 24 ? 0.14 : 0.1, 0.8);
				if (t % 12 == 0) sound(level, Dragons.VORGRATH_WINGS, 3.0F, 0.55F);
			}
			for (int s : SPITS) {
				if (t > s - 4 && t < s) {
					// the head rears back (4.7, 7.8) and snaps forward to the spit (6.5, 4.5), measured from the animation
					double k = (t - (s - 4)) / 4.0;
					gather(level, at(4.7 + 1.8 * k, 7.8 - 3.3 * k, 0));
				}
				if (t == s) spit(level, target);
			}
			if (t >= SINK && t < LAND) flyTo(new Vec3(getX(), floorY(), getZ()), 1.0 / Math.max(1, LAND - t), 1.2);
			if (t == LAND) touchdown(level, 3);
		}
		private void spit(ServerLevel level, LivingEntity target) {
			if (target == null) return;
			Vec3 mouth = at(6.46, 4.47, 0);
			sound(level, Dragons.VORGRATH_BOMB, 3.0F, 1.1F + random.nextFloat() * 0.2F);
			launchBomb(level, mouth, inArena(new Vec3(target.getX() + random.nextGaussian(), floorY(), target.getZ() + random.nextGaussian()), 38), dmg(7), false);
			if (phase() >= 2) {
				List<? extends LivingEntity> c = candidates(level);
				LivingEntity other = c.isEmpty() ? null : c.get(random.nextInt(c.size()));
				Vec3 aim = other != null && other != target ? other.position() : target.position().add(random.nextGaussian() * 5, 0, random.nextGaussian() * 5);
				launchBomb(level, mouth, inArena(new Vec3(aim.x, floorY(), aim.z), 38), dmg(7), false);
			}
		}
	}

	/** Phase 2: three slams, each sending a ring of fire out across the floor (jump over it). */
	private class RingMove extends Move {
		private static final int[] SLAMS = { 18, 38, 58 };
		RingMove() { super("ring", RING, 100, 360); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			for (LivingEntity e : candidates((ServerLevel) level())) if (horizontalDistance(e) < 22) return 14;
			return 0;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			for (int s : SLAMS) {
				if (t == s - 8) sound(level, Dragons.VORGRATH_GROWL, 3.0F, 0.9F);
				if (t == s) {
					Vec3 c = new Vec3(getX(), floorY(), getZ());
					shockwave(level, at(3.0, 0, 0), 3);
					sound(level, Dragons.VORGRATH_ERUPT, 4.0F, 0.7F);
					for (LivingEntity e : near(level, at(3.0, 1, 0), 3.5)) hit(level, e, dmg(8), 1.0, 0.5, c);
					wave(level, c);
				}
			}
			if (t == 66) roar(level, 6.0F);
		}
	}

	/** Phase 2: roars at the sky; meteors fall on marked spots, mostly around players. */
	private class Meteors extends Move {
		Meteors() { super("meteors", METEORS, 90, 400); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 15; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 6) {
				roar(level, 6.0F);
				Vec3 head = at(1.7, 9.2, 0);
				for (int i = 0; i < 16; i++) pv(level, Dragons.FIRE_BLAST, head, new Vec3(random.nextGaussian() * 0.15, 1, random.nextGaussian() * 0.15).scale(1.0 + random.nextDouble() * 0.5));
				p(level, Dragons.EMBER, head, 30, 1.0, 0.3);
			}
			if (t >= 20 && t <= 76 && t % 3 == 0) {
				List<? extends LivingEntity> c = candidates(level);
				Vec3 at;
				if (!c.isEmpty() && random.nextFloat() < 0.6F) {
					LivingEntity e = c.get(random.nextInt(c.size()));
					at = new Vec3(e.getX() + random.nextGaussian() * 2.2, floorY(), e.getZ() + random.nextGaussian() * 2.2);
				} else {
					Vec3 h = home();
					double a = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * 36;
					at = new Vec3(h.x + Math.cos(a) * r, floorY(), h.z + Math.sin(a) * r);
				}
				rocks.add(new Rock(at, level.getGameTime() + 28));
			}
		}
	}

	// --- the sky siege ---------------------------------------------------------------------------------------------------

	/**
	 * The sky siege: roars, takes off and climbs to the circling height; the rest of the flight is queued behind it.
	 * Phase 1 (~22 s): circle, fire run, circle, cling to the wall, plunge. Phase 2 (~28 s): circle, run, circle, run,
	 * fireball volley, cling, circle, plunge.
	 */
	private class Siege extends Move {
		private static final int LAUNCH = 8;
		private Vec3 goal;
		Siege() { super("siege", RAIN, 24, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public float turnRate(int t) { return t < LAUNCH ? 6 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			flight.clear();
			if (phase() >= 2) flight.addAll(List.of(orbitShort, run, orbitShort, run, volley, cling, orbitShort, plunge));
			else flight.addAll(List.of(orbitLong, run, orbitShort, cling, plunge));
			orbitDir = random.nextBoolean() ? 1 : -1;
			siegeAt = Integer.MAX_VALUE; // the next one is timed from the landing
			Vec3 h = home(), d = position().subtract(h).multiply(1, 0, 1);
			d = d.lengthSqr() < 1 ? forward() : d.normalize();
			goal = new Vec3(h.x + d.x * ORBIT_R, floorY() + ORBIT_UP, h.z + d.z * ORBIT_R);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 1) roar(level, 5.0F);
			if (t == LAUNCH) {
				takeoff(level);
				noPhysics = true;
			}
			if (t > LAUNCH) {
				flyTo(goal, 0.12, 1.4);
				turnTo(goal, 10);
				if (t % 8 == 0) sound(level, Dragons.VORGRATH_WINGS, 4.5F, 0.5F);
			}
		}
	}

	/** A fireball from the mouth at e's feet (marked where it will land). */
	private void spitAt(ServerLevel level, LivingEntity e, Vec3 mouth, float damage) {
		if (e == null) return;
		sound(level, Dragons.VORGRATH_BOMB, 3.5F, 1.0F + random.nextFloat() * 0.2F);
		Vec3 aim = new Vec3(e.getX() + random.nextGaussian() * 0.8, floorY(), e.getZ() + random.nextGaussian() * 0.8);
		launchBomb(level, mouth, inArena(aim, 38), damage, false);
	}

	private LivingEntity anyone(ServerLevel level, LivingEntity fallback) {
		List<? extends LivingEntity> c = candidates(level);
		return c.isEmpty() ? fallback : c.get(random.nextInt(c.size()));
	}

	/** Circles high over the arena on spread wings, turning her head to spit fireballs at the players below. */
	private class Orbit extends Move {
		private double angle;
		private int nextSpit;
		private LivingEntity mark;
		Orbit(int length) { super("orbit", SOAR, length, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			Vec3 h = home();
			angle = Math.atan2(getZ() - h.z, getX() - h.x);
			nextSpit = 12;
			mark = target;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 h = home();
			angle += orbitDir * (phase() >= 2 ? 0.55 : 0.45) * slow() / ORBIT_R;
			double up = floorY() + ORBIT_UP + Math.sin(tickCount * 0.05) * 1.5;
			flyTo(new Vec3(h.x + Math.cos(angle) * ORBIT_R, up, h.z + Math.sin(angle) * ORBIT_R), 0.2, 1.2);
			double ahead = angle + orbitDir * 0.35;
			turnTo(new Vec3(h.x + Math.cos(ahead) * ORBIT_R, up, h.z + Math.sin(ahead) * ORBIT_R), 9);
			if (mark != null && mark.isAlive()) {
				// the head turns toward the one she spits at; the body keeps to the circle
				yHeadRot = getYRot() + Mth.clamp(Mth.wrapDegrees(yawTo(mark.position()) - getYRot()), -50.0F, 50.0F);
			}
			if (t % 14 == 0) sound(level, Dragons.VORGRATH_WINGS, 4.0F, 0.5F);
			Vec3 mouth = headMouth(6.2, 3.0);
			if (t > nextSpit - 6 && t < nextSpit) gather(level, mouth);
			if (t == nextSpit) {
				spitAt(level, mark, mouth, dmg(7));
				if (phase() >= 2) spitAt(level, anyone(level, mark), mouth, dmg(7));
				mark = anyone(level, target);
				nextSpit += phase() >= 2 ? 16 : 22;
			}
		}
	}

	/** Her mouth when the head is turned to {@code yHeadRot} (flying). */
	private Vec3 headMouth(double fwd, double up) {
		float r = yHeadRot * Mth.DEG_TO_RAD;
		return new Vec3(getX() - Mth.sin(r) * fwd, getY() + up, getZ() + Mth.cos(r) * fwd);
	}

	/** From the circle: swoops down over a player and flies low across the arena breathing a carpet of fire. */
	private class Run extends Move {
		private static final float PITCH = 55.0F, MOUTH_FWD = 6.6F, MOUTH_UP = 1.8F;
		private Vec3 from, to;
		Run() { super("run", STRAFE, 42, 0); }
		@Override public int animOffset() { return 20; } // the strafe's pass
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			from = position();
			Vec3 aim = target != null ? target.position() : home();
			Vec3 d = aim.subtract(from).multiply(1, 0, 1);
			d = d.lengthSqr() < 1 ? forward() : d.normalize();
			Vec3 end = inArena(aim.add(d.scale(14)), 34);
			to = new Vec3(end.x, floorY() + 7.5, end.z);
			sound(level, Dragons.VORGRATH_ROAR, 4.0F, 1.1F);
			sound(level, Dragons.VORGRATH_BREATH_CHARGE, 3.0F, 0.9F);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			double k = (t + 1) / 42.0, dive = 1.0 - Math.pow(1.0 - Math.min(1.0, k * 3.5), 2); // drops fast, then flies level
			Vec3 at = from.lerp(to, k);
			Vec3 goal = new Vec3(at.x, from.y + (to.y - from.y) * dive, at.z);
			setDeltaMovement(goal.subtract(position()).scale(slow()));
			turnTo(to.add(to.subtract(from)), 30);
			if (t >= 6 && t <= 40) {
				breath(MOUTH_FWD, MOUTH_UP, PITCH);
				Vec3 mouth = at(MOUTH_FWD, MOUTH_UP, 0);
				double ahead = Math.max(0, mouth.y - floorY()) / Math.tan(PITCH * Mth.DEG_TO_RAD);
				Vec3 ground = new Vec3(mouth.x + forward().x * ahead, floorY(), mouth.z + forward().z * ahead);
				if (t % 7 == 0) sound(level, Dragons.VORGRATH_BREATH, 3.5F, 0.9F);
				if (t % 3 == 0) for (LivingEntity e : near(level, ground.add(0, 1, 0), 3.4)) burn(level, e, dmg(phase() >= 2 ? 4 : 3.5F), 80);
				if (t % 4 == 0 && mouth.y - floorY() < 14) patch(level, ground, 2.0, phase() >= 2 ? 160 : 100);
			}
			if (t > 40) stopBreath();
		}
	}

	/** Hangs in the air out of reach and spits fireballs at the players (two at a time in phase 2). */
	private class Volley extends Move {
		private static final int[] SPITS = { 8, 16, 24, 32, 40, 48 };
		private Vec3 anchor;
		Volley() { super("volley", RAIN, 64, 0); }
		@Override public int animOffset() { return 20; } // the rain's hover and spits
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public float turnRate(int t) { return 8; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			Vec3 h = home(), d = position().subtract(h).multiply(1, 0, 1);
			d = d.lengthSqr() < 1 ? forward().scale(-1) : d.normalize();
			anchor = new Vec3(h.x + d.x * 24, floorY() + 15, h.z + d.z * 24);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			flyTo(anchor.add(0, Math.sin(t * 0.12) * 0.6, 0), 0.1, 1.0);
			if (t % 12 == 0) sound(level, Dragons.VORGRATH_WINGS, 3.5F, 0.55F);
			for (int sp : SPITS) {
				if (t > sp - 4 && t < sp) {
					double k = (t - (sp - 4)) / 4.0;
					gather(level, at(4.7 + 1.8 * k, 7.8 - 3.3 * k, 0));
				}
				if (t == sp) {
					Vec3 mouth = at(6.46, 4.47, 0);
					spitAt(level, target, mouth, dmg(7));
					if (phase() >= 2) spitAt(level, anyone(level, target), mouth, dmg(7));
				}
			}
		}
	}

	/**
	 * Flies to the crater wall and clings to it head-down, high out of reach (clients pitch her body from xRot): grabs
	 * the rock, roars, sweeps a long jet of fire across the floor, spits fireballs, then lets go. With no wall (a test
	 * boss in the open) she hangs in the air instead.
	 */
	private class Cling extends Move {
		private static final int GRAB = 22, HOLD = 34, ROAR_AT = 44, FIRE_FROM = 56, FIRE_TO = 110, LET_GO = 150;
		private static final int[] SPITS = { 118, 130, 142 };
		/** Mouth (out from the wall, up from her feet) and breath pitch in the cling pose, measured from the animation. */
		private static final float MOUTH_OUT = 4.64F, MOUTH_UP = -1.81F, PITCH = 38.0F, SPIT_OUT = 5.53F, SPIT_UP = 0.5F;
		private Vec3 anchor, approach, away, out;
		private boolean wall;
		private float baseYaw;
		Cling() { super("cling", CLING, 170, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			Vec3 h = home();
			double ang = Math.atan2(getZ() - h.z, getX() - h.x), face = 0;
			wall = false;
			if (fight() != null && fight().kind().layout() instanceof AshArena arena) {
				// one of the two spots nearest to her
				List<Double> spots = new ArrayList<>(arena.clingAngles());
				double here = ang;
				spots.sort((a, c) -> Double.compare(Math.abs(Mth.wrapDegrees((a - here) * Mth.RAD_TO_DEG)), Math.abs(Mth.wrapDegrees((c - here) * Mth.RAD_TO_DEG))));
				ang = spots.get(spots.size() > 1 && random.nextBoolean() ? 1 : 0);
				double y = floorY() + CLING_UP;
				for (double r = 40; r < 66; r += 0.25) {
					BlockState st = level.getBlockState(BlockPos.containing(h.x + Math.cos(ang) * r, y, h.z + Math.sin(ang) * r));
					if (!st.isAir() && st.getFluidState().isEmpty()) {
						face = r - 0.5;
						wall = true;
						break;
					}
				}
			}
			Vec3 dir = new Vec3(Math.cos(ang), 0, Math.sin(ang));
			out = dir.scale(-1);
			double r = wall ? face - (PIVOT_UP + 0.15) : 24;
			anchor = new Vec3(h.x + dir.x * r, floorY() + (wall ? CLING_UP - PIVOT_UP : 14), h.z + dir.z * r);
			approach = anchor.add(out.scale(6)).add(0, 3, 0);
			away = anchor.add(out.scale(7)).add(0, 2, 0);
			baseYaw = (float) (Mth.atan2(out.z, out.x) * Mth.RAD_TO_DEG) - 90.0F;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t < GRAB) {
				// flies in, turning her back to the wall
				flyTo(approach, 0.16, 1.5);
				face(Mth.approachDegrees(getYRot(), t < 8 ? yawTo(approach) : baseYaw, 14.0F));
				if (t % 8 == 0) sound(level, Dragons.VORGRATH_WINGS, 4.0F, 0.55F);
			} else if (t < HOLD) {
				// tips forward onto the wall, head down
				double k = (t - GRAB + 1) / (double) (HOLD - GRAB);
				k = k * k * (3 - 2 * k);
				setDeltaMovement(Vec3.ZERO);
				setPos(approach.lerp(anchor, k));
				face(baseYaw);
				if (wall) setXRot((float) (90.0 * k));
			} else if (t < LET_GO) {
				setDeltaMovement(Vec3.ZERO);
				if (position().distanceToSqr(anchor) > 1.0E-4) setPos(anchor);
				if (wall) setXRot(90.0F);
			} else {
				// lets go: rights herself and pushes off
				double k = Math.min(1.0, (t - LET_GO + 1) / 14.0);
				setDeltaMovement(Vec3.ZERO);
				setPos(anchor.lerp(away, k * k));
				setXRot((float) (90.0 * (1 - k)) * (wall ? 1 : 0));
				face(baseYaw);
				if (t == LET_GO) sound(level, Dragons.VORGRATH_WINGS, 5.0F, 0.45F);
			}
			if (t == HOLD && wall) {
				// claws into the rock
				Vec3 grip = anchor.add(0, PIVOT_UP, 0).subtract(out.scale(PIVOT_UP));
				sound(level, Dragons.VORGRATH_IMPACT, 4.0F, 0.7F);
				sound(level, Dragons.VORGRATH_STEP, 4.0F, 0.5F);
				level.sendParticles(BASALT_BITS, true, true, grip.x, grip.y, grip.z, 40, 1.2, 4.0, 1.2, 0.25);
				p(level, Dragons.CINDER, grip, 6, 2.0, 0.03);
			}
			if (t == ROAR_AT) {
				roar(level, 7.0F);
				Vec3 mouth = at(MOUTH_OUT, MOUTH_UP + 1.5, 0);
				for (int i = 0; i < 14; i++) pv(level, Dragons.FIRE_BLAST, mouth, out.add(jitter(0.25, 0.25)).add(0, -0.3, 0).scale(0.8 + random.nextDouble() * 0.4));
				p(level, Dragons.EMBER, mouth, 30, 2.0, 0.15);
			}
			if (t >= FIRE_FROM - 12 && t < FIRE_FROM) gather(level, at(MOUTH_OUT, MOUTH_UP, 0));
			if (t >= FIRE_FROM && t < FIRE_TO) {
				// sweeps the jet across the floor: left, right, back
				double amp = phase() >= 2 ? 34 : 28, k = (t - FIRE_FROM) / (double) (FIRE_TO - FIRE_FROM);
				face(baseYaw - (float) (amp * Math.cos(k * Mth.TWO_PI)));
				breath(MOUTH_OUT, MOUTH_UP, PITCH);
				float yr = getYRot() * Mth.DEG_TO_RAD, pr = PITCH * Mth.DEG_TO_RAD;
				Vec3 dir = new Vec3(-Mth.sin(yr) * Mth.cos(pr), -Mth.sin(pr), Mth.cos(yr) * Mth.cos(pr));
				Vec3 mouth = at(MOUTH_OUT, MOUTH_UP, 0);
				if (t == FIRE_FROM) sound(level, Dragons.VORGRATH_IGNITE, 4.0F, 0.6F);
				if (t % 7 == 0) sound(level, Dragons.VORGRATH_BREATH, 4.0F, 0.75F + random.nextFloat() * 0.15F);
				if (t % 3 == 0) for (LivingEntity e : inCone(level, mouth, dir, 26, 12)) burn(level, e, dmg(4), 80);
				if (t % 4 == 0) {
					BlockHitResult hit = level.clip(new ClipContext(mouth, mouth.add(dir.scale(26)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, Vorgrath.this));
					if (hit.getType() == HitResult.Type.BLOCK) patch(level, hit.getLocation(), 2.2, phase() >= 2 ? 160 : 100);
				}
			}
			if (t == FIRE_TO) stopBreath();
			if (t > FIRE_TO && t < LET_GO) face(Mth.approachDegrees(getYRot(), baseYaw, 4.0F));
			for (int sp : SPITS) {
				if (t > sp - 5 && t < sp) gather(level, at(SPIT_OUT, SPIT_UP, 0));
				if (t == sp) {
					Vec3 mouth = at(SPIT_OUT, SPIT_UP, 0);
					spitAt(level, anyone(level, target), mouth, dmg(8));
					if (phase() >= 2) spitAt(level, anyone(level, target), mouth, dmg(8));
				}
			}
			if (t > HOLD && t < LET_GO && t % 9 == 0) p(level, BASALT_BITS, anchor.add(0, PIVOT_UP - 3 + random.nextDouble() * 9, 0).subtract(out.scale(2.4)), 3, 0.8, 0.05);
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			stopBreath();
			setXRot(0.0F);
		}
	}

	// --- death ------------------------------------------------------------------------------------------------------

	@Override
	protected void onDeathStart(ServerLevel level) {
		roar(level, 8.0F);
		restoreSurges(level);
	}

	@Override
	protected void onDeathTick(ServerLevel level, int t) {
		if (t % 4 == 0) {
			Vec3 at = at(random.nextDouble() * 8 - 4, 1 + random.nextDouble() * 3, random.nextDouble() * 4 - 2);
			p(level, Dragons.FIRE_BLAST, at, 3, 0.5, 0.05);
			p(level, Dragons.BIG_FLAME, at.add(0, -0.8, 0), 3, 1.0, 0.0);
			p(level, Dragons.EMBER, at, 10, 0.8, 0.12);
			p(level, Dragons.CINDER, at.add(0, 1, 0), 2, 0.6, 0.03);
			p(level, BASALT_BITS, at, 6, 0.6, 0.1);
		}
		if (t % 10 == 0) sound(level, Dragons.VORGRATH_LAVA, 3.0F, 0.6F + t * 0.004F);
		if (t == DEATH_TICKS - 5) {
			Vec3 c = position().add(0, 2, 0);
			radial(level, Dragons.FIRE_BLAST, c, 48, 0.9, 0.12);
			column(level, position(), 12.0);
			radial(level, Dragons.BIG_FLAME, new Vec3(getX(), floorY(), getZ()), 24, 0.5, 0.0);
			radial(level, Dragons.CINDER, position().add(0, 0.6, 0), 24, 0.5, 0.02);
			p(level, Dragons.EMBER, c, 200, 3.0, 0.35);
			p(level, Dragons.MAGMA_CHUNK, c, 60, 2.0, 0.4);
			p(level, ParticleTypes.ASH, c, 300, 4.0, 0.2);
			p(level, FLASH, c, 1, 0, 0);
			sound(level, Dragons.VORGRATH_ERUPT, 6.0F, 0.8F);
		}
	}
}
