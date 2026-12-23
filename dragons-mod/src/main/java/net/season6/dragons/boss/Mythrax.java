package net.season6.dragons.boss;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.arena.StormArena;
import net.season6.dragons.net.BoltPayload;
import net.season6.dragons.net.OrbPayload;

/**
 * Mythrax, Lord of Dragons: the storm. Faster than Glacius and Vorgrath in everything: shorter gaps between moves, a
 * quicker walk and turn, quick snaps, and he moves like lightning (dashes across the arena in a few ticks, vanishes in
 * a flash and strikes from somewhere else). His lightning is his own (yellow, drawn by the clients: no vanilla bolt).
 * <p>
 * Phase 1: bite, claw, tail, a sweeping lightning breath, the thunder step (a dash along a marked line that leaves a
 * charged trail that goes off behind him), storm call (bolts from the sky on marked spots, mostly under players),
 * discharge (curls up, then lightning arcs from him to everyone close). Air: a strafing pass with the breath aimed down
 * and strikes following his path, a sky dive with a ring of strikes round the crater, balls of lightning spat from a
 * hover. Every ~21 s (phase 2 ~16 s) the skyrend ({@link StormStart}): fast low passes chained by blinks (gone in a
 * flash, back somewhere else), ending in the dive. At half health the eye of the storm ({@link PhaseChange}): struck by
 * a colossal bolt he vanishes, flashes in and out of the storm round the arena while strikes chase the players, the
 * storm falls silent, and he comes down in the middle as a bolt. Phase 2 adds the double bite, three dashes in a row,
 * spinning spokes of lightning round him (stay close and move with the gaps) and strikes from the sky every few seconds.
 * <p>
 * Static: lightning damage ({@code dragons:dragon_lightning}) charges a player for 8 s (sparks on them); lightning hitting
 * a charged player arcs to everyone within 7 blocks of them for half damage (and charges them): spread out. Lightning
 * rods (the arena spires carry some, players can place more) catch strikes from the sky within 5 blocks; each takes
 * three, then melts.
 */
public class Mythrax extends DragonBoss {
	public static final int WAKE = 1, BITE = 2, BITE2 = 3, TAIL = 4, CLAW = 5, BREATH = 6, DASH = 7, CALL = 8, DISCHARGE = 9,
			PHASE = 10, STRAFE = 11, SPOKES = 12, SPOKES_CCW = 13, ORBS = 14, DIVE = 15, BLINK = 16, SOAR = 17;
	private static final String[] ANIMS = new String[64];
	static {
		ANIMS[WAKE] = "wake"; ANIMS[BITE] = "bite"; ANIMS[BITE2] = "bite2"; ANIMS[TAIL] = "tail"; ANIMS[CLAW] = "claw";
		ANIMS[BREATH] = "breath"; ANIMS[DASH] = "dash"; ANIMS[CALL] = "call"; ANIMS[DISCHARGE] = "discharge"; ANIMS[PHASE] = "phase";
		ANIMS[STRAFE] = "strafe"; ANIMS[SPOKES] = "spokes"; ANIMS[SPOKES_CCW] = "spokes"; ANIMS[ORBS] = "orbs"; ANIMS[DIVE] = "dive";
		ANIMS[BLINK] = "blink"; ANIMS[SOAR] = "soar"; ANIMS[ACTION_DEATH] = "death";
	}

	public static String animation(int action) {
		return action >= 0 && action < ANIMS.length ? ANIMS[action] : null;
	}

	/** Health multiplier ({@link #healthMult}): between Glacius (2) and Vorgrath (2.5). */
	public static final float HEALTH_MULT = 2.2F;
	/** Ticks of ground fighting between two skyrends (phase 1 / 2), and from waking to the first. */
	private static final int STORM_GAP = 420, STORM_GAP_2 = 320, FIRST_STORM = 360;
	/** Static charge: how long it lasts; how far lightning arcs from a charged player. */
	public static final int CHARGE_TICKS = 160;
	private static final double ARC_RANGE = 7.0;
	/** Lightning rods: how far (sideways) a rod catches a strike from the sky, how many strikes it takes before melting. */
	public static final double ROD_REACH = 5.0;
	private static final int ROD_HITS = 3;
	/** Strikes from the sky: ticks of warning, the last {@link #LOCK_TICKS} of them locked (white). */
	private static final int STRIKE_WARN = 22, LOCK_TICKS = 8;
	/** Spokes (phase 2): reach, degrees a tick, ticks they show as a warning, start and stop hurting. */
	public static final double SPOKE_R = 14.0;
	public static final float SPOKE_SPEED = 2.6F;
	public static final int SPOKES_SHOW = 12, SPOKES_ON = 26, SPOKES_OFF = 96;
	/** Blink: gone from this tick to {@link #BLINK_BACK} (clients hide the model). */
	public static final int BLINK_GONE = 1, BLINK_BACK = 10, BLINK_TICKS = 16;
	/**
	 * The eye of the storm (phase change; 1.18.0 the riff, Logan: way more flashy, more lightning in the sky and hitting,
	 * a crazy transition, hard-hitting, rock and roll): bolts pour into him as he rises ({@link #RISE}); three colossal
	 * bolts take him at {@link #STRUCK} and he's gone; from {@link #RIFF} the storm plays a beat at 150 BPM
	 * ({@link #BEAT} ticks a beat, {@link #riffHit}): kicks on 1 and 3 (a marked strike on someone lands on each, double
	 * kicks in the third bar), snares on 2 and 4 (a ring of marked strikes), hi-hats on the eighths (lightning crawling
	 * across the sky, drawn by each client), bolts on the sea and the stacks with every hit; he flashes into sight every
	 * two beats ({@link #REVEALS}, struck each time). The fourth bar ({@link #FILL}) is a drum fill: every spire's rod
	 * struck in turn round the arena, a roll of bolts round the rim, a crash across the sky. Then the hush, the strike
	 * ring locked, and he comes down as a bolt at {@link #DESCENT} (phase 2 from here) with lightning racing outward
	 * along the floor; roars; ends.
	 */
	public static final int RISE = 30, STRUCK = 36, RIFF = 44, BEAT = 8, FILL = 140, HUSH = 172, LOCK = 194, DESCENT = 200, ROAR2 = 216,
			PHASE_TICKS = 260;
	public static final int[] REVEALS = { 44, 60, 76, 92, 108, 124, 140, 156 };
	/** {@link #riffHit}: nothing, a kick, a snare, a hi-hat. */
	public static final int RIFF_NONE = 0, RIFF_KICK = 1, RIFF_SNARE = 2, RIFF_HAT = 3;
	public static final int REVEAL_TICKS = 5;
	/** Breath beam: mouth (forward, up) in the breath pose, pitch down, reach. */
	public static final float MOUTH_FWD = 6.87F, MOUTH_UP = 3.0F, BEAM_PITCH = 12.0F;
	public static final double BEAM_MAX = 24.0;

	private static final ParticleOptions WARN = Dragons.STORM_MARK, WARN_LOCKED = Dragons.STORM_MARK_LOCKED;
	private static final ParticleOptions FLASH = ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFF08A);
	private static final BlockParticleOption STONE_BITS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE_TILES.defaultBlockState());

	/** Client effects (arcs over his body, the breath's crackle, the phase change), set by the client entrypoint. */
	public static Consumer<Mythrax> clientFx = m -> {};

	private final List<Move> phase1 = new ArrayList<>(), phase2 = new ArrayList<>();
	private final Move wake = new Wake(), phaseChange = new PhaseChange();
	private final Move storm = new StormStart(), pass = new Pass(), blink = new Blink(), plunge = new Dive("plunge", 16, true);
	private int stormAt = Integer.MAX_VALUE;
	private long nextSkyStrike;

	/** A bolt from the sky on a marked spot. */
	private record Strike(Vec3 at, long hitAt, float damage, double r) {}
	/** A charged line (a dash's trail) that goes off at {@code at}. */
	private record Trail(Vec3 a, Vec3 b, long at, float damage) {}
	/** A ball of lightning in flight (clients fly the same path from its {@link OrbPayload}). */
	private static final class Orb {
		final OrbPayload path;
		final float damage;
		int age;
		Orb(OrbPayload path, float damage) { this.path = path; this.damage = damage; }
	}

	private final List<Strike> strikes = new ArrayList<>();
	private final List<Trail> trails = new ArrayList<>();
	private final List<Orb> orbs = new ArrayList<>();
	/** Static charge: player → game time it runs out. */
	private final Map<UUID, Long> charged = new HashMap<>();
	private final Set<UUID> hinted = new HashSet<>();
	/** Strikes each lightning rod has taken. */
	private final Map<BlockPos, Integer> rodHits = new HashMap<>();

	public Mythrax(EntityType<? extends DragonBoss> type, Level level) {
		super(type, level);
		Move bite = new Bite(false), claw = new Claw(), tail = new Tail(), breath = new Breath(), dash = new Dash(false), call = new Call(),
				discharge = new Discharge(), strafe = new Strafe(), dive = new Dive(), orbsMove = new Orbs();
		phase1.addAll(List.of(bite, claw, tail, breath, dash, call, discharge, strafe, dive, orbsMove));
		phase2.addAll(List.of(new Bite(true), claw, tail, breath, new Dash(true), call, discharge, strafe, dive, orbsMove, new Spokes()));
	}

	/** Quicker on his feet than the other two (0.3). */
	public static AttributeSupplier.Builder attributes() {
		return DragonBoss.bossAttributes().add(Attributes.MOVEMENT_SPEED, 0.4);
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
		return List.of(storm, pass, blink, plunge);
	}

	@Override
	protected double approachRange() {
		return 6.0;
	}

	/** The fastest of the three: short gaps between moves. */
	@Override
	protected int recoverTicks() {
		return phase() >= 2 ? 6 + random.nextInt(10) : 12 + random.nextInt(16);
	}

	@Override
	protected float turnSpeed() {
		return phase() >= 2 ? 11.0F : 8.0F;
	}

	@Override
	protected float damageMult() {
		return phase() >= 2 ? 1.3F : 1.1F;
	}

	@Override
	protected float healthMult() {
		return HEALTH_MULT;
	}

	@Override
	public void wake(int players) {
		super.wake(players);
		stormAt = tickCount + FIRST_STORM;
	}

	private int stormGap() {
		return (phase() >= 2 ? STORM_GAP_2 : STORM_GAP) + random.nextInt(60);
	}

	@Override
	protected Move scheduled(ServerLevel level, LivingEntity target) {
		if (stormAt == Integer.MAX_VALUE) stormAt = tickCount + stormGap();
		return tickCount >= stormAt ? storm : null;
	}

	/** {@code /dragons act pass|blink}: he comes down again afterwards. */
	@Override
	protected void forced(ServerLevel level, Move m) {
		if (m == pass || m == blink) flight.add(plunge);
	}

	/** Client: the model isn't drawn (blinked away, or hidden in the storm during the phase change). */
	public static boolean hidden(int action, int t) {
		if (action == BLINK) return t >= BLINK_GONE && t < BLINK_BACK;
		if (action == PHASE) {
			if (t <= STRUCK || t >= DESCENT) return false;
			for (int r : REVEALS) if (t >= r && t < r + REVEAL_TICKS) return false;
			return true;
		}
		return false;
	}

	/** Spokes: the angle (radians, x = cos, z = sin) of the first spoke t ticks into the move, starting from yaw (degrees). */
	public static double spokeAngle(float yaw, boolean ccw, float t) {
		double start = (yaw + 90.0F) * Mth.DEG_TO_RAD;
		double run = Math.max(0.0F, t - SPOKES_ON) * SPOKE_SPEED * Mth.DEG_TO_RAD;
		return start + (ccw ? -run : run);
	}

	/** Client: the storm's strength in his arena (0 calm - 1 full), from the phase change's timeline: silent in the hush, back at once when he lands. */
	public static float stormStrength(int action, float t) {
		if (action != PHASE) return 1.0F;
		if (t >= HUSH - 4 && t < HUSH) return 1.0F - (t - (HUSH - 4)) / 4.0F;
		if (t >= HUSH && t < DESCENT) return 0.0F;
		return 1.0F;
	}

	/** The riff's drum hit on phase-change tick t (bars 1-3; the fill is {@link #FILL} on), for the server and the clients. */
	public static int riffHit(int t) {
		if (t < RIFF || t >= FILL) return RIFF_NONE;
		int rel = t - RIFF, beat = rel / BEAT, sub = rel % BEAT, pos = beat % 4, bar = beat / 4;
		boolean down = pos == 0 || pos == 2;
		if (sub == 0) return down ? RIFF_KICK : RIFF_SNARE;
		if (sub == BEAT / 2) return bar == 2 && down ? RIFF_KICK : RIFF_HAT;
		return RIFF_NONE;
	}

	private void face(float yaw) {
		setYRot(yaw);
		yBodyRot = yaw;
		yHeadRot = yaw;
	}

	// --- lightning: damage, static, rods ---------------------------------------------------------------------------

	private boolean isCharged(LivingEntity e, long now) {
		Long until = charged.get(e.getUUID());
		return until != null && until > now;
	}

	/** Charges e for {@link #CHARGE_TICKS}; the first time in a fight a player is told what it means. */
	private void charge(ServerLevel level, LivingEntity e) {
		charged.put(e.getUUID(), level.getGameTime() + CHARGE_TICKS);
		if (e instanceof ServerPlayer p && hinted.add(p.getUUID()))
			p.sendOverlayMessage(Component.translatable("dragons.mythrax.charged").withStyle(ChatFormatting.YELLOW));
	}

	private void shock(ServerLevel level, LivingEntity e, float amount) {
		Holder<DamageType> type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(Dragons.DRAGON_LIGHTNING);
		e.hurtServer(level, new DamageSource(type, this), amount);
	}

	/**
	 * Lightning damage. If e was already charged the lightning arcs from them to everyone within {@link #ARC_RANGE}
	 * (half damage each, and they're charged too; arcs don't chain further). Then e is charged.
	 */
	public void zap(ServerLevel level, LivingEntity e, float amount) {
		boolean was = isCharged(e, level.getGameTime());
		shock(level, e, amount);
		charge(level, e);
		if (!was) return;
		boolean any = false;
		for (LivingEntity o : candidates(level)) {
			if (o == e || o.distanceToSqr(e) > ARC_RANGE * ARC_RANGE) continue;
			bolt(level, mid(e), mid(o), 0.09F, 7, BoltPayload.ARC);
			shock(level, o, amount * 0.5F);
			charge(level, o);
			p(level, Dragons.SPARK, mid(o), 10, 0.4, 0.2);
			any = true;
		}
		if (any) level.playSound(null, e.getX(), e.getY(), e.getZ(), Dragons.MYTHRAX_ZAP, SoundSource.HOSTILE, 2.5F, 1.3F);
	}

	private static Vec3 mid(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.55, 0);
	}

	/** One bolt drawn by the clients near it. */
	public void bolt(ServerLevel level, Vec3 a, Vec3 b, float width, int life, int style) {
		BoltPayload pl = new BoltPayload(a.x, a.y, a.z, b.x, b.y, b.z, width, life, random.nextInt(), style);
		for (ServerPlayer p : level.players())
			if ((p.distanceToSqr(a) < 220 * 220 || p.distanceToSqr(b) < 220 * 220) && ServerPlayNetworking.canSend(p, BoltPayload.TYPE))
				ServerPlayNetworking.send(p, pl);
	}

	/** A bolt from the sky onto {@code at} (marked for {@code warn} ticks first). */
	private void strikeAt(ServerLevel level, Vec3 at, int warn, float damage, double r) {
		strikes.add(new Strike(new Vec3(at.x, floorY(), at.z), level.getGameTime() + warn, damage, r));
	}

	/** Somewhere near a random player (or, sometimes, anywhere on the floor). */
	private Vec3 strikeSpot(ServerLevel level, LivingEntity fallback, double anywhere) {
		List<? extends LivingEntity> c = candidates(level);
		if (c.isEmpty() || random.nextDouble() < anywhere) {
			double a = random.nextDouble() * Mth.TWO_PI, r = 4 + random.nextDouble() * 30;
			return inArena(home().add(Math.cos(a) * r, 0, Math.sin(a) * r), 36);
		}
		LivingEntity e = c.get(random.nextInt(c.size()));
		if (e == null) e = fallback;
		return inArena(new Vec3(e.getX() + random.nextGaussian() * 1.0, floorY(), e.getZ() + random.nextGaussian() * 1.0), 37);
	}

	/** The nearest lightning rod that catches a strike on {@code at}, or null. */
	private BlockPos rodNear(ServerLevel level, Vec3 at) {
		int r = (int) Math.ceil(ROD_REACH), y0 = Mth.floor(at.y) - 2;
		int bx = Mth.floor(at.x), bz = Mth.floor(at.z);
		BlockPos best = null;
		double bd = ROD_REACH * ROD_REACH;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				double cx = bx + dx + 0.5 - at.x, cz = bz + dz + 0.5 - at.z, d = cx * cx + cz * cz;
				if (d > bd) continue;
				for (int y = y0; y <= y0 + 24; y++) {
					p.set(bx + dx, y, bz + dz);
					if (!(level.getBlockState(p).getBlock() instanceof LightningRodBlock)) continue;
					bd = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}

	/** A rod catches the bolt: no harm done; it powers redstone like a vanilla strike; the third melts it. */
	private void divert(ServerLevel level, BlockPos rod) {
		BlockState st = level.getBlockState(rod);
		Vec3 tip = Vec3.atCenterOf(rod).add(0, 0.5, 0);
		bolt(level, tip.add(random.nextGaussian() * 4, 60 + random.nextDouble() * 15, random.nextGaussian() * 4), tip, 0.32F, 9, BoltPayload.STRIKE);
		if (st.getBlock() instanceof LightningRodBlock lr) lr.onLightningStrike(st, level, rod);
		p(level, Dragons.SPARK, tip, 18, 0.4, 0.3);
		p(level, Dragons.ARC_GLOW, tip, 2, 0.2, 0.0);
		level.playSound(null, tip.x, tip.y, tip.z, Dragons.MYTHRAX_STRIKE, SoundSource.HOSTILE, 4.0F, 1.1F + random.nextFloat() * 0.2F);
		int hits = rodHits.merge(rod, 1, Integer::sum);
		if (hits >= ROD_HITS) {
			rodHits.remove(rod);
			level.destroyBlock(rod, false);
			p(level, ParticleTypes.LAVA, tip, 8, 0.2, 0.0);
			p(level, ParticleTypes.LARGE_SMOKE, tip, 6, 0.3, 0.02);
			p(level, Dragons.SPARK, tip, 24, 0.3, 0.35);
			level.playSound(null, tip.x, tip.y, tip.z, Dragons.MYTHRAX_MELT, SoundSource.HOSTILE, 2.5F, 0.8F);
		}
	}

	/** A strike lands: on a rod if one is near, else on the spot. */
	private void land(ServerLevel level, Strike s) {
		BlockPos rod = rodNear(level, s.at);
		if (rod != null) {
			divert(level, rod);
			return;
		}
		Vec3 top = s.at.add(random.nextGaussian() * 5, 55 + random.nextDouble() * 20, random.nextGaussian() * 5);
		bolt(level, top, s.at, s.r > 2.5 ? 0.42F : 0.32F, 9, BoltPayload.STRIKE);
		burst(level, s.at, s.r);
		for (LivingEntity e : near(level, s.at.add(0, 1, 0), s.r + 0.6)) {
			if (Math.abs(e.getY() - s.at.y) > 3) continue;
			zap(level, e, s.damage);
			fling(e, 0, 0.35, 0);
		}
	}

	/** Where a bolt hits the ground: a burst of sparks and glow, stone chips, a crack of thunder. */
	private void burst(ServerLevel level, Vec3 c, double r) {
		Vec3 g = c.add(0, 0.2, 0);
		radial(level, Dragons.SPARK, g, 14, 0.45, 0.35);
		p(level, Dragons.SPARK, g.add(0, 0.5, 0), 10, r * 0.4, 0.25);
		p(level, Dragons.ARC_GLOW, g.add(0, 0.4, 0), 3, r * 0.3, 0.0);
		p(level, STONE_BITS, g, 10, r * 0.4, 0.2);
		p(level, ParticleTypes.SMOKE, g.add(0, 0.4, 0), 6, r * 0.4, 0.02);
		level.playSound(null, c.x, c.y, c.z, Dragons.MYTHRAX_STRIKE, SoundSource.HOSTILE, 4.0F, 0.9F + random.nextFloat() * 0.3F);
	}

	// --- sounds ------------------------------------------------------------------------------------------------

	private void roar(ServerLevel level, float volume) {
		sound(level, Dragons.MYTHRAX_ROAR, volume, 1.0F);
		sound(level, Dragons.MYTHRAX_ROAR_DEEP, volume * 0.8F, 1.0F);
	}

	private void soundAt(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.HOSTILE, volume, pitch);
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return phase() == 0 ? null : Dragons.MYTHRAX_GROWL;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource src) {
		return Dragons.MYTHRAX_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Dragons.MYTHRAX_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 5.0F;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 140;
	}

	// --- client --------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide() && !isRemoved()) {
			clientFx.accept(this);
			clientSparks();
		}
	}

	/** Sparks crawling over him (more in phase 2), off his wings in flight; the breath beam's splash. */
	private void clientSparks() {
		if (isDeadOrDying() || hidden(clientAction, actionTicks())) return;
		int ph = phase();
		if (ph == 0) {
			if (tickCount % 12 == 0) add(Dragons.SPARK, body(-3 + random.nextDouble() * 6, 2.0 + random.nextDouble() * 0.8, (random.nextDouble() - 0.5) * 1.6), jitter(0.03, 0.03));
			return;
		}
		int n = ph >= 2 ? 3 : 1;
		for (int i = 0; i < n; i++)
			add(Dragons.SPARK, body(-6 + random.nextDouble() * 11, 2.6 + random.nextDouble() * 2.0, (random.nextDouble() - 0.5) * 2.6), jitter(0.06, 0.05));
		if (ph >= 2 && tickCount % 3 == 0)
			add(Dragons.ARC_GLOW, body(-4 + random.nextDouble() * 8, 3.6 + random.nextDouble(), (random.nextDouble() - 0.5) * 1.2), Vec3.ZERO);
		if (isFlying()) {
			for (int s = -1; s <= 1; s += 2)
				add(Dragons.SPARK, body(-1 + random.nextDouble() * 2, 3.6, s * (4 + random.nextDouble() * 7)), jitter(0.06, 0.05).add(0, -0.04, 0));
		}
		if (breathState().x() > 0.0F) beamSplash();
	}

	private void beamSplash() {
		float yaw = getYRot() * Mth.DEG_TO_RAD, pitch = breathState().z() * Mth.DEG_TO_RAD;
		Vec3 dir = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
		Vec3 mouth = at(breathState().x(), breathState().y(), 0);
		for (int i = 0; i < 3; i++) add(Dragons.SPARK, mouth.add(jitter(0.2, 0.2)), dir.add(jitter(0.2, 0.2)).scale(0.5 + random.nextDouble() * 0.6));
		BlockHitResult hit = level().clip(new ClipContext(mouth, mouth.add(dir.scale(BEAM_MAX)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		if (hit.getType() == HitResult.Type.BLOCK) {
			Vec3 h = hit.getLocation();
			for (int i = 0; i < 5; i++) add(Dragons.SPARK, h.add(0, 0.2, 0), jitter(0.25, 0.0).add(0, 0.2 + random.nextDouble() * 0.3, 0));
			if (tickCount % 2 == 0) add(Dragons.ARC_GLOW, h.add(0, 0.3, 0), Vec3.ZERO);
			if (tickCount % 4 == 0) add(ParticleTypes.SMOKE, h.add(jitter(0.3, 0.0)), new Vec3(0, 0.04, 0));
		}
	}

	// --- server: hazards ---------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (isRemoved()) return;
		tickHazards(level);
		long now = level.getGameTime();
		if (!isFlying() && onGround() && getDeltaMovement().horizontalDistanceSqr() > 0.004 && tickCount % 9 == 0)
			sound(level, Dragons.MYTHRAX_STEP, 2.2F, 0.9F + random.nextFloat() * 0.2F);
		// phase 2: the storm strikes on its own every few seconds
		if (phase() >= 2 && (current == null || current != phaseChange) && !isDeadOrDying()) {
			if (nextSkyStrike == 0) nextSkyStrike = now + 80;
			if (now >= nextSkyStrike) {
				int n = 1 + (candidates(level).size() > 2 ? 1 : 0);
				for (int i = 0; i < n; i++) strikeAt(level, strikeSpot(level, null, 0.25), STRIKE_WARN + 4, dmg(7), 2.2);
				nextSkyStrike = now + 80 + random.nextInt(60);
			}
		}
		// static on charged players
		if (now % 3 == 0) {
			for (LivingEntity e : candidates(level)) {
				if (!isCharged(e, now)) continue;
				p(level, Dragons.SPARK, mid(e), 2, 0.35, 0.08);
				if (now % 9 == 0) p(level, Dragons.ARC_GLOW, mid(e), 1, 0.2, 0.0);
			}
		}
		if (now % 40 == 0) charged.values().removeIf(until -> until <= now);
	}

	private void tickHazards(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Strike> it = strikes.iterator(); it.hasNext(); ) {
			Strike s = it.next();
			long left = s.hitAt - now;
			if (left > 0) {
				if (left % 2 == 0) ring(level, s.at, s.r, s.r > 2.5 ? 16 : 10, left <= LOCK_TICKS ? WARN_LOCKED : WARN);
				if (left <= LOCK_TICKS && left % 2 == 1) p(level, Dragons.SPARK, s.at.add(0, 0.3, 0), 2, s.r * 0.35, 0.05);
				continue;
			}
			it.remove();
			land(level, s);
		}
		for (Iterator<Trail> it = trails.iterator(); it.hasNext(); ) {
			Trail tr = it.next();
			long left = tr.at - now;
			Vec3 d = tr.b.subtract(tr.a);
			int n = Math.max(2, (int) (d.length() / 1.4));
			if (left > 0) {
				if (left % 2 == 0) for (int i = 0; i <= n; i++) {
					Vec3 q = tr.a.add(d.scale(i / (double) n));
					level.sendParticles(left <= 4 ? WARN_LOCKED : WARN, true, true, q.x, floorY() + 0.25, q.z, 1, 0, 0, 0, 0);
				}
				if (left % 3 == 0) {
					Vec3 q = tr.a.add(d.scale(random.nextDouble()));
					p(level, Dragons.SPARK, new Vec3(q.x, floorY() + 0.3, q.z), 2, 0.3, 0.12);
				}
				continue;
			}
			it.remove();
			Vec3 a = new Vec3(tr.a.x, floorY() + 0.4, tr.a.z), b = new Vec3(tr.b.x, floorY() + 0.4, tr.b.z);
			bolt(level, a, b, 0.22F, 8, BoltPayload.ARC);
			for (int i = 0; i <= n; i += 2) {
				Vec3 q = a.add(b.subtract(a).scale(i / (double) n));
				p(level, Dragons.SPARK, q, 4, 0.3, 0.25);
				if (i % 4 == 0) p(level, Dragons.ARC_GLOW, q, 1, 0.1, 0.0);
			}
			soundAt(level, a.lerp(b, 0.5), Dragons.MYTHRAX_ZAP, 3.0F, 0.8F);
			for (LivingEntity e : candidates(level)) {
				if (Math.abs(e.getY() - floorY()) > 2.5) continue;
				if (distToSegment(e.position(), a, b) < 1.7) zap(level, e, tr.damage);
			}
		}
		for (Iterator<Orb> it = orbs.iterator(); it.hasNext(); ) {
			Orb o = it.next();
			o.age++;
			double[] p0 = o.path.at(o.age - 1), p1 = o.path.at(o.age);
			Vec3 from = new Vec3(p0[0], p0[1], p0[2]), to = new Vec3(p1[0], p1[1], p1[2]);
			Vec3 burst = null;
			BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
			if (hit.getType() != HitResult.Type.MISS) burst = hit.getLocation();
			if (burst == null) for (LivingEntity e : candidates(level)) {
				if (e.getBoundingBox().inflate(0.5).clip(from, to).isPresent()) {
					burst = to;
					break;
				}
			}
			if (burst == null && o.age >= o.path.life()) burst = to;
			if (burst == null) continue;
			it.remove();
			orbBurst(level, burst, o.damage);
		}
	}

	private static double distToSegment(Vec3 p, Vec3 a, Vec3 b) {
		double dx = b.x - a.x, dz = b.z - a.z, l2 = dx * dx + dz * dz;
		double t = l2 < 1.0E-6 ? 0.0 : Mth.clamp(((p.x - a.x) * dx + (p.z - a.z) * dz) / l2, 0.0, 1.0);
		double qx = a.x + dx * t - p.x, qz = a.z + dz * t - p.z;
		return Math.sqrt(qx * qx + qz * qz);
	}

	private void orbBurst(ServerLevel level, Vec3 c, float damage) {
		p(level, Dragons.SPARK, c, 30, 0.5, 0.4);
		p(level, Dragons.ARC_GLOW, c, 3, 0.4, 0.0);
		p(level, FLASH, c, 1, 0, 0);
		soundAt(level, c, Dragons.MYTHRAX_ZAP, 3.5F, 0.7F);
		for (LivingEntity e : near(level, c, 3.0)) {
			bolt(level, c, mid(e), 0.08F, 6, BoltPayload.ARC);
			zap(level, e, damage);
			fling(e, 0, 0.3, 0);
		}
	}

	private void launchOrb(ServerLevel level, Vec3 from, Vec3 aim, float damage) {
		Vec3 d = aim.subtract(from);
		double len = d.length();
		Vec3 v = len < 1.0E-3 ? forward().scale(0.32) : d.scale(0.32 / len);
		OrbPayload path = new OrbPayload(from.x, from.y, from.z, v.x, v.y, v.z, 110, random.nextInt());
		orbs.add(new Orb(path, damage));
		for (ServerPlayer pl : level.players())
			if (pl.distanceToSqr(from) < 160 * 160 && ServerPlayNetworking.canSend(pl, OrbPayload.TYPE)) ServerPlayNetworking.send(pl, path);
		soundAt(level, from, Dragons.MYTHRAX_ORB, 3.5F, 0.9F + random.nextFloat() * 0.2F);
		p(level, Dragons.SPARK, from, 12, 0.3, 0.2);
	}

	@Override
	public void remove(RemovalReason reason) {
		strikes.clear();
		trails.clear();
		orbs.clear();
		super.remove(reason);
	}

	// --- shared bits ----------------------------------------------------------------------------------------------

	private void takeoff(ServerLevel level) {
		setFlying(true);
		sound(level, Dragons.MYTHRAX_WINGS, 4.5F, 0.7F);
		Vec3 c = position();
		radial(level, Dragons.SPARK, c.add(0, 0.4, 0), 20, 0.5, 0.05);
		p(level, STONE_BITS, c.add(0, 0.4, 0), 20, 2.5, 0.2);
	}

	private void touchdown(ServerLevel level, double r) {
		noPhysics = false;
		setFlying(false);
		setDeltaMovement(Vec3.ZERO);
		Vec3 c = position();
		radial(level, Dragons.SPARK, c.add(0, 0.3, 0), Math.max(16, (int) (r * 4)), r * 0.09, 0.08);
		p(level, STONE_BITS, c.add(0, 0.4, 0), (int) (r * 5), r * 0.3, 0.25);
		p(level, Dragons.ARC_GLOW, c.add(0, 0.5, 0), 3, r * 0.3, 0.0);
		soundAt(level, c, Dragons.MYTHRAX_IMPACT, 4.0F, 0.85F);
	}

	/** Lightning gathering in the mouth: sparks drawn in, a glow. */
	private void gather(ServerLevel level, Vec3 mouth) {
		for (int i = 0; i < 3; i++) {
			Vec3 from = mouth.add(random.nextGaussian() * 2, random.nextGaussian() * 1.5, random.nextGaussian() * 2);
			pv(level, Dragons.SPARK, from, mouth.subtract(from).scale(0.15));
		}
		if (tickCount % 3 == 0) p(level, Dragons.ARC_GLOW, mouth, 1, 0.05, 0.0);
	}

	/** The mouth with the head turned to {@code yHeadRot} (flying). */
	private Vec3 headMouth(double fwd, double up) {
		float r = yHeadRot * Mth.DEG_TO_RAD;
		return new Vec3(getX() - Mth.sin(r) * fwd, getY() + up, getZ() + Mth.cos(r) * fwd);
	}

	private LivingEntity anyone(ServerLevel level, LivingEntity fallback) {
		List<? extends LivingEntity> c = candidates(level);
		return c.isEmpty() ? fallback : c.get(random.nextInt(c.size()));
	}

	/** Where a beam from {@code mouth} along {@code dir} ends (a block, or its reach). */
	private Vec3 beamEnd(ServerLevel level, Vec3 mouth, Vec3 dir, double reach) {
		BlockHitResult hit = level.clip(new ClipContext(mouth, mouth.add(dir.scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : mouth.add(dir.scale(reach));
	}

	/** Players within {@code r} of the segment a-b (3D). */
	private List<LivingEntity> alongBeam(ServerLevel level, Vec3 a, Vec3 b, double r) {
		List<LivingEntity> out = new ArrayList<>();
		Vec3 d = b.subtract(a);
		double l2 = d.lengthSqr();
		for (LivingEntity e : candidates(level)) {
			Vec3 p = mid(e);
			double t = l2 < 1.0E-6 ? 0.0 : Mth.clamp(p.subtract(a).dot(d) / l2, 0.0, 1.0);
			if (a.add(d.scale(t)).distanceToSqr(p) < r * r) out.add(e);
		}
		return out;
	}

	// --- moves ---------------------------------------------------------------------------------------------------------

	/** Opening roar when the gate seals: a bolt from the sky strikes him and the storm breaks. */
	private class Wake extends Move {
		Wake() { super("wake", WAKE, 60, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public float turnRate(int t) { return 5; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 14) {
				Vec3 head = at(4.9, 7.8, 0);
				bolt(level, head.add(0, 70, 0), head, 0.5F, 10, BoltPayload.STRIKE);
				soundAt(level, head, Dragons.MYTHRAX_THUNDER, 8.0F, 0.9F);
			}
			if (t == 18) {
				roar(level, 7.0F);
				for (LivingEntity e : near(level, position(), 9)) hit(level, e, 0, 1.0, 0.3, position());
				radial(level, Dragons.SPARK, new Vec3(getX(), floorY() + 0.3, getZ()), 40, 0.7, 0.2);
				p(level, Dragons.ARC_GLOW, at(4.9, 7.8, 0), 4, 1.5, 0.0);
				p(level, FLASH, at(2, 4, 0), 1, 0, 0);
			}
		}
	}

	/** A quick snap (phase 2: two); the jaws crackle and charge whoever they catch. */
	private class Bite extends Move {
		private final boolean twice;
		Bite(boolean twice) { super(twice ? "bite2" : "bite", twice ? BITE2 : BITE, twice ? 40 : 26, 0); this.twice = twice; }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			if (d > 12) return 0;
			return d <= 9 && angleTo(t) < 35 ? 28 : 8;
		}
		@Override public float turnRate(int t) { return t < 7 || twice && t > 13 && t < 21 ? 10 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 1) sound(level, Dragons.MYTHRAX_GROWL, 3.0F, 1.2F);
			lunge(level, t, 6);
			if (twice) lunge(level, t, 20);
		}
		private void lunge(ServerLevel level, int t, int at) {
			if (t >= at && t < at + 5) setDeltaMovement(forward().scale(0.75).add(0, getDeltaMovement().y, 0));
			if (t == at + 5) {
				sound(level, Dragons.MYTHRAX_BITE, 3.0F, 1.0F);
				Vec3 jaw = at(5.2, 1.2, 0);
				for (LivingEntity e : near(level, jaw, 2.8)) {
					hit(level, e, dmg(9), 0.9, 0.3, position());
					charge(level, e);
				}
				p(level, Dragons.SPARK, jaw, 12, 0.4, 0.25);
				p(level, Dragons.ARC_GLOW, jaw, 1, 0.1, 0.0);
			}
		}
	}

	/** A wide swipe of the foreclaw; the talons leave a crackling arc in the air. */
	private class Claw extends Move {
		Claw() { super("claw", CLAW, 36, 30); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d <= 8.5 && angleTo(t) < 60 ? 24 : 0; }
		@Override public float turnRate(int t) { return t < 10 ? 9 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 4) sound(level, Dragons.MYTHRAX_GROWL, 3.0F, 1.05F);
			if (t >= 12 && t <= 17) {
				double k = (t - 12) / 5.0, a = (-70 + k * 140) * Mth.DEG_TO_RAD, r = 5.5;
				Vec3 tip = at(2 + Math.cos(a) * r, 1.2, Math.sin(a) * r);
				p(level, Dragons.SPARK, tip, 6, 0.3, 0.2);
				if (t == 14) {
					double a2 = 70 * Mth.DEG_TO_RAD;
					bolt(level, at(2 + Math.cos(-a2) * r, 1.4, Math.sin(-a2) * r), at(2 + Math.cos(a2) * r, 1.4, Math.sin(a2) * r), 0.07F, 5, BoltPayload.ARC);
				}
			}
			if (t == 16) {
				sound(level, Dragons.MYTHRAX_WINGS, 3.0F, 1.1F);
				sound(level, Dragons.MYTHRAX_BITE, 2.5F, 0.8F);
				for (LivingEntity e : candidates(level)) {
					if (horizontalDistance(e) > 8.5 || angleTo(e) > 75 || Math.abs(e.getY() - getY()) > 4) continue;
					hit(level, e, dmg(9), 1.3, 0.4, position());
				}
			}
		}
	}

	private class Tail extends Move {
		private final Set<LivingEntity> hitOnce = new HashSet<>();
		Tail() { super("tail", TAIL, 46, 50); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			int beside = 0;
			for (LivingEntity e : candidates((ServerLevel) level())) if (horizontalDistance(e) < 9.5 && angleTo(e) > 70) beside++;
			if (beside > 0) return 35;
			return d < 6 ? 12 : 0;
		}
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) { hitOnce.clear(); }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 4) sound(level, Dragons.MYTHRAX_GROWL, 3.0F, 0.95F);
			if (t >= 16 && t < 26) {
				face(getYRot() + 30.0F);
				if (t == 16) sound(level, Dragons.MYTHRAX_WINGS, 3.0F, 0.9F);
				Vec3 tip = at(-8, 1.0, 0);
				p(level, Dragons.SPARK, tip, 8, 0.6, 0.2);
				p(level, STONE_BITS, tip.add(0, -0.8, 0), 3, 0.6, 0.1);
				for (LivingEntity e : near(level, position().add(0, 1, 0), 9.5))
					if (hitOnce.add(e)) hit(level, e, dmg(9), 1.5, 0.45, position());
			}
		}
	}

	/**
	 * Lightning breath: a jagged beam (drawn by the clients) swept across the front, quick. Anyone in it is shocked every
	 * other tick; it arcs off charged players like every bolt.
	 */
	private class Breath extends Move {
		private float baseYaw;
		Breath() { super("breath", BREATH, 52, 70); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 5 && d <= 22 && angleTo(t) < 50 ? 25 : 0; }
		@Override public float turnRate(int t) { return t < 10 ? 8 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 0) sound(level, Dragons.MYTHRAX_CHARGE, 3.0F, 1.0F);
			if (t < 12) gather(level, at(5.8, 5.0, 0));
			if (t == 10) baseYaw = getYRot();
			if (t >= 12 && t < 44) {
				float spread = phase() >= 2 ? 45 : 30;
				face(baseYaw - spread + (t - 12) / 32.0F * spread * 2);
				breath(MOUTH_FWD, MOUTH_UP, BEAM_PITCH);
				float r = getYRot() * Mth.DEG_TO_RAD, pr = BEAM_PITCH * Mth.DEG_TO_RAD;
				Vec3 dir = new Vec3(-Mth.sin(r) * Mth.cos(pr), -Mth.sin(pr), Mth.cos(r) * Mth.cos(pr));
				Vec3 mouth = at(MOUTH_FWD, MOUTH_UP, 0);
				Vec3 end = beamEnd(level, mouth, dir, BEAM_MAX);
				if (t == 12) sound(level, Dragons.MYTHRAX_BLAST, 4.0F, 1.0F);
				if (t % 2 == 0) for (LivingEntity e : alongBeam(level, mouth, end, 1.5)) zap(level, e, dmg(4));
			}
			if (t == 44) stopBreath();
		}
		@Override public void end(DragonBoss b, ServerLevel level) { stopBreath(); }
	}

	/**
	 * Thunder step: crouches over a marked line (0.4 s), then crosses it in a flash (four ticks, up to 26 blocks),
	 * shocking anyone in the way; the line stays charged and goes off 0.6 s later. Phase 2: three in a row.
	 */
	private class Dash extends Move {
		private static final int CROUCH = 8, ZIP = 4, GAP = 22;
		private final int count;
		private final Set<LivingEntity> hitOnce = new HashSet<>();
		private Vec3 from, to;
		Dash(boolean chain) {
			super(chain ? "dash3" : "dash", DASH, chain ? 2 * GAP + CROUCH + ZIP + 16 : CROUCH + ZIP + 20, chain ? 180 : 90);
			this.count = chain ? 3 : 1;
		}
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 9 ? 24 : d >= 5 ? 10 : 3; }
		@Override public float turnRate(int t) { return 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			for (int i = 0; i < count; i++) {
				int s = t - i * GAP;
				if (s < 0 || s > CROUCH + ZIP) continue;
				if (s == 0) lockPath(level, target, i);
				if (from == null) return;
				if (s < CROUCH) {
					if (s % 2 == 0) {
						Vec3 d = to.subtract(from);
						int n = Math.max(2, (int) (d.length() / 1.5));
						for (int j = 1; j <= n; j++) {
							Vec3 q = from.add(d.scale(j / (double) n));
							level.sendParticles(s >= CROUCH - 3 ? WARN_LOCKED : WARN, true, true, q.x, floorY() + 0.25, q.z, 1, 0, 0, 0, 0);
						}
					}
					p(level, Dragons.SPARK, at(0, 2.5, 0), 4, 1.5, 0.15);
					setDeltaMovement(0, getDeltaMovement().y, 0);
				} else if (s < CROUCH + ZIP) {
					if (s == CROUCH) {
						noPhysics = true;
						sound(level, Dragons.MYTHRAX_DASH, 4.0F, 1.0F);
						bolt(level, from.add(0, 2.2, 0), to.add(0, 2.2, 0), 0.45F, 6, BoltPayload.ARC);
					}
					Vec3 before = position();
					Vec3 goal = from.lerp(to, (s - CROUCH + 1) / (double) ZIP);
					setDeltaMovement(goal.subtract(position()));
					for (LivingEntity e : candidates(level)) {
						if (Math.abs(e.getY() - floorY()) > 4 || distToSegment(e.position(), before, goal) > 2.6 || !hitOnce.add(e)) continue;
						zap(level, e, dmg(8));
						Vec3 side = new Vec3(-(to.z - from.z), 0, to.x - from.x).normalize();
						double sgn = Math.signum((e.getX() - before.x) * side.x + (e.getZ() - before.z) * side.z);
						fling(e, side.x * sgn * 1.0, 0.45, side.z * sgn * 1.0);
					}
					p(level, Dragons.SPARK, before.add(0, 2, 0), 8, 1.2, 0.2);
				} else {
					// arrived: skid, the trail stays charged
					noPhysics = false;
					setDeltaMovement(forward().scale(0.15));
					trails.add(new Trail(from, to, level.getGameTime() + 12, dmg(6)));
					radial(level, Dragons.SPARK, position().add(0, 0.4, 0), 16, 0.5, 0.1);
					p(level, STONE_BITS, position().add(0, 0.3, 0), 12, 1.5, 0.15);
					soundAt(level, position(), Dragons.MYTHRAX_THUNDER, 3.5F, 1.4F);
				}
			}
		}
		private void lockPath(ServerLevel level, LivingEntity target, int i) {
			hitOnce.clear();
			if (i > 0) animate(DASH, 0);
			Vec3 aim = target != null ? target.position() : at(16, 0, 0);
			Vec3 d = aim.subtract(position()).multiply(1, 0, 1);
			double dist = d.length();
			d = dist < 1.0E-3 ? forward() : d.scale(1.0 / dist);
			double len = Mth.clamp(dist + 7.0, 12.0, 26.0);
			Vec3 start = position();
			Vec3 end = inArena(start.add(d.scale(len)), 34);
			// stop short of pillars and walls
			Vec3 eye = start.add(0, 2.0, 0);
			BlockHitResult hit = level.clip(new ClipContext(eye, new Vec3(end.x, eye.y, end.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, Mythrax.this));
			if (hit.getType() == HitResult.Type.BLOCK) {
				double l = Math.max(0.0, hit.getLocation().subtract(eye).horizontalDistance() - 3.0);
				end = start.add(d.scale(l));
			}
			from = start;
			to = new Vec3(end.x, start.y, end.z);
			face(yawTo(to));
			sound(level, Dragons.MYTHRAX_CHARGE, 3.0F, 1.6F);
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			noPhysics = false;
			from = null;
		}
	}

	/** Storm call: rears and roars at the sky; bolts come down on marked spots, mostly under players. */
	private class Call extends Move {
		Call() { super("call", CALL, 90, 260); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 12 ? 24 : 14; }
		@Override public float turnRate(int t) { return t < 5 ? 6 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 5) {
				roar(level, 5.0F);
				Vec3 head = at(3.5, 8.2, 0);
				bolt(level, head, head.add(random.nextGaussian() * 3, 40, random.nextGaussian() * 3), 0.25F, 8, BoltPayload.ARC);
				soundAt(level, head, Dragons.MYTHRAX_THUNDER, 6.0F, 0.8F);
			}
			int every = phase() >= 2 ? 5 : 7;
			if (t >= 10 && t <= 70 && (t - 10) % every == 0) strikeAt(level, strikeSpot(level, target, 0.35), STRIKE_WARN, dmg(8), 2.3);
		}
	}

	/** Discharge: curls up crackling (a ring marks the reach), then lightning arcs from him to everyone close. */
	private class Discharge extends Move {
		private static final int BURST = 58;
		private static final double REACH = 10.5;
		Discharge() { super("discharge", DISCHARGE, 100, 200); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			int close = 0;
			for (LivingEntity e : candidates((ServerLevel) level())) if (horizontalDistance(e) < 9) close++;
			return close == 0 ? 0 : 14 + close * 6;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 c = new Vec3(getX(), floorY(), getZ());
			if (t == 8) sound(level, Dragons.MYTHRAX_HUM, 4.0F, 0.8F);
			if (t > 6 && t < BURST) {
				int n = 1 + t / 14;
				for (int i = 0; i < n; i++) {
					Vec3 from = at(random.nextGaussian() * 3, 2 + random.nextDouble() * 3, random.nextGaussian() * 2.5);
					pv(level, Dragons.SPARK, from, at(0, 3, 0).subtract(from).scale(0.18));
				}
				if (t >= 14 && t % 3 == 0) ring(level, c, REACH, 40, t >= BURST - 12 ? WARN_LOCKED : WARN);
				if (t % 10 == 0) p(level, Dragons.ARC_GLOW, at(0, 3, 0), 1, 0.5, 0.0);
			}
			if (t == BURST) {
				Vec3 core = at(0, 3, 0);
				sound(level, Dragons.MYTHRAX_THUNDER, 6.0F, 1.0F);
				sound(level, Dragons.MYTHRAX_IMPACT, 4.0F, 1.2F);
				p(level, FLASH, core, 1, 0, 0);
				radial(level, Dragons.SPARK, c.add(0, 0.4, 0), 48, 0.9, 0.2);
				for (int i = 0; i < 6; i++) {
					double a = i * Mth.TWO_PI / 6 + random.nextDouble() * 0.5;
					bolt(level, core, c.add(Math.cos(a) * REACH, 0.2, Math.sin(a) * REACH), 0.14F, 7, BoltPayload.ARC);
				}
				for (LivingEntity e : candidates(level)) {
					if (horizontalDistance(e) > REACH || Math.abs(e.getY() - getY()) > 6) continue;
					bolt(level, core, mid(e), 0.16F, 7, BoltPayload.ARC);
					zap(level, e, dmg(9));
					Vec3 d = new Vec3(e.getX() - getX(), 0, e.getZ() - getZ());
					d = d.lengthSqr() < 1.0E-4 ? forward() : d.normalize();
					fling(e, d.x * 1.4, 0.5, d.z * 1.4);
				}
			}
		}
	}

	/** A low pass with the beam aimed down; bolts follow his path from the sky (marked). */
	private class Strafe extends AirMove {
		private static final float PITCH = 52.0F, FWD = 6.6F, UP = 1.8F;
		private Vec3 from, to;
		Strafe() { super("strafe", STRAFE, 96, 260); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 8 ? 14 : 4; }
		@Override public float turnRate(int t) { return t < 16 ? 8 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			double cruise = floorY() + 8;
			if (t == 6) takeoff(level);
			if (t >= 6 && t < 20) setDeltaMovement(forward().scale(0.2).add(0, (cruise - getY()) * 0.14, 0));
			if (t == 20) {
				from = position();
				Vec3 aim = target != null ? target.position() : at(12, 0, 0);
				Vec3 d = aim.subtract(from).multiply(1, 0, 1);
				d = d.lengthSqr() < 1 ? forward() : d.normalize();
				Vec3 end = inArena(aim.add(d.scale(16)), 34);
				to = new Vec3(end.x, cruise, end.z);
				sound(level, Dragons.MYTHRAX_CHARGE, 3.0F, 1.2F);
			}
			if (t > 20 && t <= 62 && to != null) {
				double s = (t - 20) / 42.0;
				Vec3 at = from.lerp(to, s);
				setDeltaMovement(new Vec3(at.x, cruise, at.z).subtract(position()));
				turnTo(to.add(to.subtract(from)), 30);
				if (t >= 26 && t <= 60) beamDown(level, t, FWD, UP, PITCH);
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

	/** The beam aimed down ahead of him in flight: shocks where it lands, and marks spots for the sky to strike. */
	private void beamDown(ServerLevel level, int t, float fwd, float up, float pitch) {
		breath(fwd, up, pitch);
		Vec3 mouth = at(fwd, up, 0);
		double ahead = Math.max(0, mouth.y - floorY()) / Math.tan(pitch * Mth.DEG_TO_RAD);
		Vec3 ground = new Vec3(mouth.x + forward().x * ahead, floorY(), mouth.z + forward().z * ahead);
		if (t % 7 == 0) sound(level, Dragons.MYTHRAX_ZAP, 3.0F, 0.9F + random.nextFloat() * 0.2F);
		if (t % 2 == 0) for (LivingEntity e : near(level, ground.add(0, 1, 0), 2.8)) zap(level, e, dmg(phase() >= 2 ? 4.5F : 3.5F));
		if (t % 4 == 0 && mouth.y - floorY() < 16) strikeAt(level, ground, 14, dmg(7), 2.0);
	}

	/**
	 * Sky dive: climbs over the target, marks a spot under it (follows, then locks), comes down on it like a thunderbolt;
	 * bolts strike a ring round the crater (phase 2: two rings); stuck for 1.5 s. As the skyrend's end ({@code finale})
	 * it starts in the air.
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
		@Override public float turnRate(int t) { return t + skip < LAUNCH ? 8 : 0; }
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
			if (finale) stormAt = tickCount + stormGap();
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int tick) {
			int t = tick + skip;
			double top = floorY() + 18;
			if (t == 2) sound(level, Dragons.MYTHRAX_GROWL, 3.0F, 1.0F);
			if (t == LAUNCH) takeoff(level);
			if (t > LAUNCH && t < TOP) {
				Vec3 over = target != null ? position().lerp(target.position(), 0.4) : position();
				flyTo(inArena(new Vec3(over.x, top, over.z), 36), 0.14, finale ? 1.9 : 1.2);
				if (t % 8 == 0) sound(level, Dragons.MYTHRAX_WINGS, 4.0F, 0.75F);
			}
			if (t == TOP) {
				roar(level, 6.0F);
				p(level, Dragons.SPARK, at(2.6, 8.8, 0), 30, 1.0, 0.3);
			}
			if (t >= TOP && t < PLUNGE) {
				if (!locked && target != null) mark = inArena(new Vec3(target.getX(), floorY(), target.getZ()), 36);
				if (t == LOCK) {
					locked = true;
					sound(level, Dragons.MYTHRAX_CHARGE, 3.0F, 1.4F);
				}
				if (mark != null) {
					flyTo(new Vec3(mark.x, top + Math.sin(t * 0.3) * 0.4, mark.z), finale ? 0.14 : 0.1, finale ? 1.4 : 0.8);
					turnTo(mark, 10);
					if (t % 2 == 0) {
						ring(level, mark, 6.0, 40, locked ? WARN_LOCKED : WARN);
						ring(level, mark, 3.0, 20, locked ? WARN_LOCKED : WARN);
					}
					if (locked && t % 3 == 0) p(level, Dragons.SPARK, mark.add(0, 0.4, 0), 4, 2.5, 0.05);
				}
				if (t % 8 == 0) sound(level, Dragons.MYTHRAX_WINGS, 3.5F, 0.75F);
			}
			if (t == PLUNGE) {
				sound(level, Dragons.MYTHRAX_WINGS, 5.0F, 0.6F);
				sound(level, Dragons.MYTHRAX_ROAR, 4.0F, 1.2F);
			}
			if (t >= PLUNGE && t < IMPACT && mark != null) {
				setDeltaMovement(mark.subtract(position()).scale(1.0 / (IMPACT - t)));
				p(level, Dragons.SPARK, position().add(0, 2.5, 0), 10, 1.5, 0.2);
				p(level, Dragons.ARC_GLOW, position().add(0, 2.5, 0), 1, 1.0, 0.0);
				if (t == PLUNGE + 3) bolt(level, position().add(0, 30, 0), mark, 0.55F, 9, BoltPayload.STRIKE);
			}
			if (t == IMPACT) {
				touchdown(level, 9);
				Vec3 c = position();
				bolt(level, c.add(0, 70, 0), c, 0.7F, 10, BoltPayload.STRIKE);
				sound(level, Dragons.MYTHRAX_THUNDER, 7.0F, 0.8F);
				p(level, FLASH, c.add(0, 1, 0), 1, 0, 0);
				for (LivingEntity e : near(level, c.add(0, 1, 0), 7)) {
					hit(level, e, dmg(12), 1.7, 0.7, c);
					zap(level, e, dmg(4));
				}
				int n = phase() >= 2 ? 14 : 10;
				for (int i = 0; i < n; i++) {
					double a = i * Mth.TWO_PI / n + random.nextDouble() * 0.2;
					strikeAt(level, new Vec3(c.x + Math.cos(a) * 8, floorY(), c.z + Math.sin(a) * 8), 8, dmg(7), 2.0);
					if (phase() >= 2) strikeAt(level, new Vec3(c.x + Math.cos(a + 0.22) * 13, floorY(), c.z + Math.sin(a + 0.22) * 13), 18, dmg(7), 2.0);
				}
			}
			if (t > IMPACT && t < IMPACT + 30 && t % 5 == 0) p(level, Dragons.SPARK, position().add(0, 1.5, 0), 4, 2.5, 0.1);
			if (t == IMPACT + 12) sound(level, Dragons.MYTHRAX_GROWL, 3.0F, 0.9F);
		}
	}

	/** Hovers out of reach and spits balls of lightning that drift after the players (phase 2: two a spit). */
	private class Orbs extends AirMove {
		private static final int LAUNCH = 8, SINK = 84, LAND = 100;
		private static final int[] SPITS = { 32, 48, 64 };
		private Vec3 anchor;
		Orbs() { super("orbs", ORBS, 108, 320); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 10 ? 14 : 5; }
		@Override public float turnRate(int t) { return t < SINK ? 8 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			Vec3 back = position().subtract(target != null ? target.position() : at(10, 0, 0)).multiply(1, 0, 1);
			back = back.lengthSqr() < 1 ? forward().scale(-1) : back.normalize();
			anchor = inArena(position().add(back.scale(4)), 34);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == LAUNCH) takeoff(level);
			if (t > LAUNCH && t < SINK) {
				flyTo(new Vec3(anchor.x, floorY() + 9 + Math.sin(t * 0.2) * 0.4, anchor.z), 0.15, 0.8);
				if (t % 10 == 0) sound(level, Dragons.MYTHRAX_WINGS, 4.0F, 0.75F);
			}
			for (int s : SPITS) {
				Vec3 mouth = at(6.4, 7.2, 0);
				if (t > s - 7 && t < s) gather(level, mouth);
				if (t == s) {
					LivingEntity e = target != null ? target : anyone(level, null);
					if (e != null) launchOrb(level, mouth, mid(e), dmg(7));
					if (phase() >= 2) {
						LivingEntity o = anyone(level, e);
						if (o != null) launchOrb(level, mouth, mid(o).add(random.nextGaussian() * 1.5, 0, random.nextGaussian() * 1.5), dmg(7));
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

	/**
	 * Phase 2: rears up and sends four spokes of lightning out from him (14 blocks), turning round him for 3.5 s. Close
	 * to him they're slow enough to walk with; far out you have to run. Drawn by the clients from his facing and the
	 * action (clockwise or not), so only one start packet.
	 */
	private class Spokes extends Move {
		private final Map<LivingEntity, Integer> hitAt = new HashMap<>();
		private boolean ccw;
		Spokes() { super("spokes", SPOKES, 110, 240); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d <= 13 ? 22 : 8; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			hitAt.clear();
			ccw = random.nextBoolean();
			if (ccw) animate(SPOKES_CCW, 0);
			setDeltaMovement(Vec3.ZERO);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			setDeltaMovement(0, getDeltaMovement().y, 0);
			if (t == 10) {
				roar(level, 5.0F);
				sound(level, Dragons.MYTHRAX_HUM, 4.0F, 1.2F);
			}
			if (t == SPOKES_ON) sound(level, Dragons.MYTHRAX_THUNDER, 5.0F, 1.2F);
			if (t >= SPOKES_ON && t < SPOKES_OFF) {
				if (t % 12 == 0) sound(level, Dragons.MYTHRAX_ZAP, 3.0F, 0.7F + random.nextFloat() * 0.3F);
				double a0 = spokeAngle(getYRot(), ccw, t);
				for (LivingEntity e : candidates(level)) {
					double dx = e.getX() - getX(), dz = e.getZ() - getZ(), d = Math.sqrt(dx * dx + dz * dz);
					if (d < 2.2 || d > SPOKE_R + 0.8 || Math.abs(e.getY() - getY()) > 3.5) continue;
					Integer last = hitAt.get(e);
					if (last != null && t - last < 10) continue;
					double ang = Math.atan2(dz, dx);
					for (int i = 0; i < 4; i++) {
						double diff = Mth.wrapDegrees((ang - a0 - i * Math.PI / 2) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
						if (Math.abs(diff) < Math.PI / 2 && d * Math.abs(Math.sin(diff)) < 1.1) {
							zap(level, e, dmg(6));
							hitAt.put(e, t);
							break;
						}
					}
				}
				if (t % 2 == 0) for (int i = 0; i < 4; i++) {
					double a = a0 + i * Math.PI / 2, r = 2 + random.nextDouble() * (SPOKE_R - 2);
					p(level, Dragons.SPARK, new Vec3(getX() + Math.cos(a) * r, floorY() + 0.4, getZ() + Math.sin(a) * r), 2, 0.2, 0.12);
				}
			}
		}
	}

	// --- the skyrend ----------------------------------------------------------------------------------------------

	/** Takes off with a roar, up and out over the arena; then fast passes chained by blinks, ending in the dive. */
	private class StormStart extends Move {
		private static final int LAUNCH = 6;
		private Vec3 goal;
		StormStart() { super("skyrend", STRAFE, 22, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public float turnRate(int t) { return t < LAUNCH ? 8 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			flight.clear();
			if (phase() >= 2) flight.addAll(List.of(pass, blink, pass, blink, pass, blink, plunge));
			else flight.addAll(List.of(pass, blink, pass, blink, plunge));
			stormAt = Integer.MAX_VALUE; // the next one is timed from the landing
			Vec3 h = home(), d = position().subtract(h).multiply(1, 0, 1);
			d = d.lengthSqr() < 1 ? forward() : d.normalize();
			goal = new Vec3(h.x + d.x * 26, floorY() + 15, h.z + d.z * 26);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 1) roar(level, 5.0F);
			if (t == LAUNCH) {
				takeoff(level);
				noPhysics = true;
			}
			if (t > LAUNCH) {
				flyTo(goal, 0.16, 1.6);
				turnTo(goal, 12);
				if (t % 8 == 0) sound(level, Dragons.MYTHRAX_WINGS, 4.5F, 0.7F);
			}
		}
	}

	/** A fast swoop down over a player and on across the arena, the beam raking the floor, strikes following. */
	private class Pass extends Move {
		private static final int LEN = 34;
		private static final float PITCH = 50.0F, FWD = 6.5F, UP = 1.8F;
		private Vec3 from, to;
		Pass() { super("pass", SOAR, LEN, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			from = position();
			Vec3 aim = target != null ? target.position() : home();
			Vec3 d = aim.subtract(from).multiply(1, 0, 1);
			d = d.lengthSqr() < 1 ? forward() : d.normalize();
			Vec3 end = inArena(aim.add(d.scale(20)), 34);
			to = new Vec3(end.x, floorY() + 8, end.z);
			sound(level, Dragons.MYTHRAX_ROAR, 4.0F, 1.2F);
			sound(level, Dragons.MYTHRAX_CHARGE, 3.0F, 1.3F);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			double k = (t + 1) / (double) LEN, dive = 1.0 - Math.pow(1.0 - Math.min(1.0, k * 3.0), 2);
			Vec3 at = from.lerp(to, k);
			Vec3 goal = new Vec3(at.x, from.y + (to.y - from.y) * dive, at.z);
			setDeltaMovement(goal.subtract(position()).scale(slow()));
			turnTo(to.add(to.subtract(from)), 40);
			if (t >= 5 && t <= 30) beamDown(level, t, FWD, UP, PITCH);
			if (t > 30) stopBreath();
			if (t % 9 == 0) sound(level, Dragons.MYTHRAX_WINGS, 4.0F, 0.8F);
		}
	}

	/** Gone in a flash of lightning, back a moment later somewhere else over the arena with a bolt from the sky. */
	private class Blink extends Move {
		private Vec3 dest;
		Blink() { super("blink", BLINK, BLINK_TICKS, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			stopBreath();
			setDeltaMovement(Vec3.ZERO);
			Vec3 c = position().add(0, 2.5, 0);
			bolt(level, c.add(random.nextGaussian() * 3, 50, random.nextGaussian() * 3), c, 0.45F, 7, BoltPayload.STRIKE);
			p(level, FLASH, c, 1, 0, 0);
			p(level, Dragons.SPARK, c, 40, 2.0, 0.4);
			p(level, Dragons.ARC_GLOW, c, 4, 1.5, 0.0);
			soundAt(level, c, Dragons.MYTHRAX_BLINK, 5.0F, 1.0F);
			// somewhere across the arena from here
			Vec3 h = home();
			double from = Math.atan2(getZ() - h.z, getX() - h.x), a = from + Math.PI + (random.nextDouble() - 0.5) * 1.6;
			double r = 22 + random.nextDouble() * 8;
			dest = new Vec3(h.x + Math.cos(a) * r, floorY() + 12 + random.nextDouble() * 4, h.z + Math.sin(a) * r);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			setDeltaMovement(Vec3.ZERO);
			if (t == 2) {
				setPos(dest.x, dest.y, dest.z);
				face(yawTo(target != null ? target.position() : home()));
			}
			if (t == BLINK_BACK) {
				Vec3 c = position().add(0, 2.5, 0);
				bolt(level, c.add(random.nextGaussian() * 3, 55, random.nextGaussian() * 3), c, 0.5F, 8, BoltPayload.STRIKE);
				p(level, FLASH, c, 1, 0, 0);
				p(level, Dragons.SPARK, c, 40, 2.0, 0.4);
				soundAt(level, c, Dragons.MYTHRAX_THUNDER, 6.0F, 1.1F);
			}
			if (t > BLINK_BACK && target != null) turnTo(target.position(), 15);
		}
	}

	// --- phase change: the eye of the storm --------------------------------------------------------------------------

	private class PhaseChange extends Move {
		private final List<Vec3> spots = new ArrayList<>();
		private List<BlockPos> rods = List.of(), stacks = List.of();
		PhaseChange() { super("phase", PHASE, PHASE_TICKS, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			stopBreath();
			strikes.clear();
			trails.clear();
			spots.clear();
			Vec3 h = home();
			for (int i = 0; i < REVEALS.length; i++) {
				double a = i * 2.4 + random.nextDouble() * 0.8, r = 16 + random.nextDouble() * 16;
				spots.add(new Vec3(h.x + Math.cos(a) * r, floorY() + 7 + random.nextDouble() * 9, h.z + Math.sin(a) * r));
			}
			rods = List.of();
			stacks = List.of();
			if (fight != null && DragonKind.MYTHRAX.layout() instanceof StormArena arena) {
				List<BlockPos> rs = new ArrayList<>(arena.rodTops(fight.origin()));
				// round the arena in order, for the fill
				rs.sort(java.util.Comparator.comparingDouble(p -> Math.atan2(p.getZ() + 0.5 - h.z, p.getX() + 0.5 - h.x)));
				rods = rs;
				stacks = arena.stackTops(fight.origin());
			}
		}

		/** A bolt that hurts nobody: onto the sea, a sea stack or (rarely) a spire's rod, well away from the floor. */
		private void seaBolt(ServerLevel level, float width) {
			width *= 1.4F; // out at sea, 50-100 blocks off: drawn heavier to read from the floor
			Vec3 h = home();
			Vec3 to;
			double roll = random.nextDouble();
			if (roll < 0.3 && !stacks.isEmpty()) to = Vec3.atCenterOf(stacks.get(random.nextInt(stacks.size()))).add(0, 0.5, 0);
			else if (roll < 0.4 && !rods.isEmpty()) to = Vec3.atCenterOf(rods.get(random.nextInt(rods.size()))).add(0, 0.5, 0);
			else {
				double a = random.nextDouble() * Mth.TWO_PI, rr = StormArena.R + 8 + random.nextDouble() * 50;
				to = new Vec3(h.x + Math.cos(a) * rr, floorY() - StormArena.SEA_DROP, h.z + Math.sin(a) * rr);
			}
			bolt(level, to.add(random.nextGaussian() * 6, 55 + random.nextDouble() * 25, random.nextGaussian() * 6), to, width, 7 + random.nextInt(3), BoltPayload.STRIKE);
		}

		/** A rod struck in the fill: a heavy bolt onto it, sparks, an arc on to the next rod. */
		private void rodHit(ServerLevel level, int i) {
			if (rods.isEmpty()) {
				seaBolt(level, 0.6F);
				return;
			}
			BlockPos rod = rods.get(i % rods.size());
			Vec3 tip = Vec3.atCenterOf(rod).add(0, 0.5, 0);
			bolt(level, tip.add(random.nextGaussian() * 3, 60 + random.nextDouble() * 10, random.nextGaussian() * 3), tip, 1.0F, 10, BoltPayload.STRIKE);
			bolt(level, tip.add(random.nextGaussian() * 14, 50 + random.nextDouble() * 10, random.nextGaussian() * 14), tip, 0.55F, 8, BoltPayload.STRIKE);
			Vec3 next = Vec3.atCenterOf(rods.get((i + 1) % rods.size())).add(0, 0.5, 0);
			bolt(level, tip, next, 0.3F, 7, BoltPayload.ARC);
			p(level, Dragons.SPARK, tip, 26, 0.5, 0.4);
			p(level, Dragons.ARC_GLOW, tip, 3, 0.3, 0.0);
		}

		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 h = home();
			Vec3 sky = new Vec3(h.x, floorY() + 24, h.z);
			Vec3 mid = new Vec3(h.x, floorY(), h.z);
			if (t == 4) {
				takeoff(level);
				noPhysics = true;
				soundAt(level, mid.add(0, 4, 0), Dragons.MYTHRAX_HUM, 8.0F, 0.75F);
			}
			if (t < STRUCK) {
				if (t > 4) {
					flyTo(sky, 0.14, 1.2);
					turnTo(target != null ? target.position() : h, 6);
				}
				if (t == RISE) roar(level, 7.0F);
				// the sky pours itself into him, faster and heavier as he rises
				int every = t < 20 ? 5 : t < 28 ? 3 : 2;
				if (t >= 8 && t % every == 0) {
					Vec3 c = position().add(0, 2.5, 0);
					double a = random.nextDouble() * Mth.TWO_PI;
					bolt(level, c.add(Math.cos(a) * 25, 45 + random.nextDouble() * 20, Math.sin(a) * 25), c, 0.2F + t * 0.008F, 5, BoltPayload.STRIKE);
					p(level, Dragons.SPARK, c, 10, 1.5, 0.3);
					if (t % 6 == 0) soundAt(level, c, Dragons.MYTHRAX_ZAP, 4.0F, 0.7F + t * 0.01F);
				}
				if (t >= 10 && t % 6 == 0) seaBolt(level, 0.4F);
			}
			if (t == STRUCK) {
				// the storm takes him: three colossal bolts at once
				Vec3 c = position().add(0, 2.5, 0);
				bolt(level, c.add(0, 90, 0), c, 1.6F, 14, BoltPayload.COLOSSAL);
				for (int i = 0; i < 2; i++) {
					double a = random.nextDouble() * Mth.TWO_PI;
					bolt(level, c.add(Math.cos(a) * 30, 70, Math.sin(a) * 30), c, 1.0F, 12, BoltPayload.COLOSSAL);
				}
				p(level, FLASH, c, 3, 0.8, 0);
				p(level, Dragons.SPARK, c, 120, 3.5, 0.7);
				p(level, Dragons.ARC_GLOW, c, 10, 3.0, 0.0);
				soundAt(level, c, Dragons.MYTHRAX_RIFF_CRASH, 12.0F, 0.9F);
				soundAt(level, c, Dragons.MYTHRAX_THUNDER, 10.0F, 0.6F);
				soundAt(level, c, Dragons.MYTHRAX_BLINK, 6.0F, 0.7F);
				setPos(sky.x, sky.y + 8, sky.z);
			}
			if (t > STRUCK && t < DESCENT) setDeltaMovement(Vec3.ZERO);
			// marked strikes, set so they land on the beat: one on someone on every kick, a ring on every snare
			int ahead = riffHit(t + STRIKE_WARN);
			if (ahead == RIFF_KICK) {
				strikeAt(level, strikeSpot(level, target, 0.1), STRIKE_WARN, dmg(7), 2.6);
				if (candidates(level).size() >= 3) strikeAt(level, strikeSpot(level, target, 0.1), STRIKE_WARN, dmg(7), 2.6);
			} else if (ahead == RIFF_SNARE) {
				int bar = (t + STRIKE_WARN - RIFF) / BEAT / 4;
				double rr = bar == 1 ? 20 : 30, a0 = random.nextDouble() * Mth.TWO_PI;
				for (int i = 0; i < 5; i++) {
					double a = a0 + i * Mth.TWO_PI / 5;
					strikeAt(level, inArena(new Vec3(h.x + Math.cos(a) * rr, floorY(), h.z + Math.sin(a) * rr), 37), STRIKE_WARN, dmg(6), 2.2);
				}
			}
			if (t > STRUCK && t < HUSH) {
				int hit = riffHit(t);
				if (hit == RIFF_KICK) {
					soundAt(level, mid.add(0, 6, 0), Dragons.MYTHRAX_RIFF_KICK, 10.0F, 1.0F);
					for (int i = 0; i < 3; i++) seaBolt(level, 0.5F);
				} else if (hit == RIFF_SNARE) {
					soundAt(level, mid.add(0, 6, 0), Dragons.MYTHRAX_RIFF_SNARE, 9.0F, 1.0F);
					for (int i = 0; i < 2; i++) seaBolt(level, 0.45F);
				} else if (hit == RIFF_HAT) {
					seaBolt(level, 0.32F);
				}
				// he flashes into sight, struck every time
				for (int i = 0; i < REVEALS.length; i++) {
					int rv = REVEALS[i];
					Vec3 spot = spots.get(i);
					if (t == rv - 3) {
						setPos(spot.x, spot.y, spot.z);
						face(yawTo(target != null ? target.position() : h));
					}
					if (t == rv) {
						Vec3 c = spot.add(0, 2.5, 0);
						bolt(level, c.add(random.nextGaussian() * 4, 60, random.nextGaussian() * 4), c, 0.7F, 6, BoltPayload.STRIKE);
						p(level, Dragons.SPARK, c, 40, 2.0, 0.4);
						p(level, Dragons.ARC_GLOW, c, 3, 1.5, 0.0);
						if (i % 2 == 0) sound(level, Dragons.MYTHRAX_ROAR, 4.0F, 1.05F);
					}
				}
				// the fill: every rod struck in turn round the arena (toms falling), a roll of bolts round the rim, a crash across the sky
				if (t >= FILL && t < FILL + 16 && (t - FILL) % 2 == 0) {
					int i = (t - FILL) / 2;
					rodHit(level, i);
					soundAt(level, mid.add(0, 6, 0), Dragons.MYTHRAX_RIFF_SNARE, 8.0F, 1.35F - i * 0.07F);
				}
				if (t >= FILL + 16 && t < FILL + 28 && (t - FILL) % 2 == 0) {
					double a = (t - FILL - 16) * 0.55 + random.nextDouble() * 0.2;
					Vec3 rim = new Vec3(h.x + Math.cos(a) * (StormArena.R + 0.5), floorY() + 1.2, h.z + Math.sin(a) * (StormArena.R + 0.5));
					bolt(level, rim.add(random.nextGaussian() * 4, 50 + random.nextDouble() * 15, random.nextGaussian() * 4), rim, 0.5F, 7, BoltPayload.STRIKE);
					p(level, Dragons.SPARK, rim, 14, 0.5, 0.3);
					soundAt(level, rim, Dragons.MYTHRAX_RIFF_KICK, 7.0F, 1.15F);
				}
				if (t == FILL + 28) {
					// the crash: two bolts tearing across the whole sky
					bolt(level, sky.add(-55, 12, -25), sky.add(55, 8, 25), 1.8F, 12, BoltPayload.COLOSSAL);
					bolt(level, sky.add(-50, 10, 30), sky.add(50, 14, -30), 1.4F, 11, BoltPayload.COLOSSAL);
					soundAt(level, sky, Dragons.MYTHRAX_RIFF_CRASH, 12.0F, 1.0F);
				}
			}
			if (t == HUSH) {
				soundAt(level, new Vec3(h.x, floorY() + 2, h.z), Dragons.MYTHRAX_HUM, 8.0F, 0.6F);
				setPos(sky.x, sky.y + 30, sky.z);
			}
			if (t >= HUSH && t < DESCENT) {
				Vec3 c = mid;
				if (t % 3 == 0) {
					ring(level, c, 9.0, 44, t >= LOCK ? WARN_LOCKED : WARN);
					ring(level, c, 4.5, 22, t >= LOCK ? WARN_LOCKED : WARN);
				}
				// static rising off everyone: hair on end (round them, not in their eyes)
				if (t % 2 == 0) for (LivingEntity e : candidates(level)) {
					double a = random.nextDouble() * Mth.TWO_PI, rr = 0.75 + random.nextDouble() * 0.4;
					pv(level, Dragons.SPARK, e.position().add(Math.cos(a) * rr, 0.1 + random.nextDouble() * 1.1, Math.sin(a) * rr), new Vec3(0, 0.15, 0));
				}
				if (t % 4 == 0) pv(level, Dragons.SPARK, c.add(random.nextGaussian() * 3, 0.3, random.nextGaussian() * 3), new Vec3(0, 0.3, 0));
			}
			if (t == DESCENT) {
				// he comes down as a bolt
				Vec3 c = mid;
				setPos(c.x, c.y, c.z);
				noPhysics = false;
				setFlying(false);
				enterPhase(2);
				bolt(level, c.add(0, 100, 0), c, 2.2F, 16, BoltPayload.COLOSSAL);
				for (int i = 0; i < 3; i++) {
					double a = i * Mth.TWO_PI / 3 + random.nextDouble();
					bolt(level, c.add(Math.cos(a) * 35, 80, Math.sin(a) * 35), c.add(0, 2, 0), 1.0F, 12, BoltPayload.COLOSSAL);
				}
				p(level, FLASH, c.add(0, 2, 0), 3, 1.0, 0);
				radial(level, Dragons.SPARK, c.add(0, 0.5, 0), 100, 1.6, 0.3);
				p(level, Dragons.ARC_GLOW, c.add(0, 1, 0), 12, 3.0, 0.0);
				p(level, STONE_BITS, c.add(0, 0.5, 0), 60, 4.0, 0.4);
				soundAt(level, c, Dragons.MYTHRAX_RIFF_CRASH, 14.0F, 0.85F);
				soundAt(level, c, Dragons.MYTHRAX_RIFF_KICK, 12.0F, 0.8F);
				soundAt(level, c, Dragons.MYTHRAX_THUNDER, 12.0F, 0.55F);
				soundAt(level, c, Dragons.MYTHRAX_IMPACT, 8.0F, 0.6F);
				for (LivingEntity e : candidates(level)) {
					double d = horizontalDistance(e);
					if (d < 9) zap(level, e, dmg(14));
					if (d < 22) {
						Vec3 dir = new Vec3(e.getX() - c.x, 0, e.getZ() - c.z);
						dir = dir.lengthSqr() < 1.0E-4 ? forward() : dir.normalize();
						double push = 2.6 * (1.0 - d / 26.0);
						fling(e, dir.x * push, 0.6, dir.z * push);
						throwNow(e);
					}
				}
				// the spires' rods answer
				for (BlockPos rod : rods) bolt(level, c.add(0, 3, 0), Vec3.atCenterOf(rod).add(0, 0.5, 0), 0.18F, 10, BoltPayload.ARC);
			}
			// the shock wave: lightning racing outward along the floor (no harm: the landing's blast is the hurt and the push)
			if (t > DESCENT && t <= DESCENT + 10 && (t - DESCENT) % 2 == 0) {
				int k = (t - DESCENT) / 2;
				double r0 = 6 * (k - 1) + 1, r1 = 6 * k;
				int n = 6 + 3 * k;
				double a0 = random.nextDouble() * Mth.TWO_PI;
				for (int i = 0; i < n; i++) {
					double a = a0 + i * Mth.TWO_PI / n, a2 = a + random.nextGaussian() * 0.08;
					Vec3 p0 = new Vec3(h.x + Math.cos(a) * r0, floorY() + 0.3, h.z + Math.sin(a) * r0);
					Vec3 p1 = new Vec3(h.x + Math.cos(a2) * r1, floorY() + 0.3, h.z + Math.sin(a2) * r1);
					bolt(level, p0, p1, 0.2F, 6, BoltPayload.ARC);
				}
				if (k % 2 == 1) soundAt(level, mid, Dragons.MYTHRAX_RIFF_SNARE, 8.0F, 0.8F + k * 0.08F);
			}
			if (t > DESCENT && t < DESCENT + 40 && t % 4 == 0) seaBolt(level, 0.4F);
			if (t > DESCENT && t < DESCENT + 30 && t % 4 == 0) radial(level, Dragons.SPARK, new Vec3(getX(), floorY() + 0.3, getZ()), 12, 0.5, 0.1);
			if (t == ROAR2) roar(level, 8.0F);
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			noPhysics = false;
			setFlying(false);
			if (phase() < 2) enterPhase(2); // cut short (a forced move): still phase 2
			Vec3 h = home();
			if (position().distanceTo(new Vec3(h.x, floorY(), h.z)) > 1 && level.getBlockState(blockPosition().below()).isAir()) setPos(h.x, floorY(), h.z);
			stormAt = tickCount + 300;
			nextSkyStrike = level.getGameTime() + 100;
		}
	}

	// --- death --------------------------------------------------------------------------------------------------------

	@Override
	protected void onDeathStart(ServerLevel level) {
		roar(level, 8.0F);
		strikes.clear();
		trails.clear();
		orbs.clear();
	}

	@Override
	protected void onDeathTick(ServerLevel level, int t) {
		if (t % 4 == 0) {
			Vec3 at = at(random.nextDouble() * 8 - 4, 1 + random.nextDouble() * 3, random.nextDouble() * 4 - 2);
			p(level, Dragons.SPARK, at, 12, 0.8, 0.25);
			p(level, STONE_BITS, at, 4, 0.6, 0.1);
		}
		if (t % 14 == 0) {
			Vec3 a = at(random.nextDouble() * 6 - 3, 2 + random.nextDouble() * 2, random.nextDouble() * 3 - 1.5);
			double ang = random.nextDouble() * Mth.TWO_PI;
			bolt(level, a, new Vec3(a.x + Math.cos(ang) * 6, floorY(), a.z + Math.sin(ang) * 6), 0.1F, 5, BoltPayload.ARC);
			soundAt(level, a, Dragons.MYTHRAX_ZAP, 2.5F, 0.6F + t * 0.005F);
		}
		if (t == DEATH_TICKS - 5) {
			// his last bolt goes up
			Vec3 c = position().add(0, 2.5, 0);
			bolt(level, c, c.add(0, 110, 0), 1.4F, 16, BoltPayload.COLOSSAL);
			radial(level, Dragons.SPARK, position().add(0, 0.6, 0), 60, 1.0, 0.25);
			p(level, Dragons.ARC_GLOW, c, 8, 2.0, 0.0);
			p(level, FLASH, c, 2, 0.5, 0);
			soundAt(level, c, Dragons.MYTHRAX_THUNDER, 10.0F, 0.7F);
		}
	}
}
