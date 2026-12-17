package net.season6.dragons.boss;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import org.joml.Vector3fc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;
import net.season6.dragons.arena.FrostArena;

/**
 * Glacius, Dragon of Frost. Phase 1: bite, tail sweep, rearing stomp, sweeping frost breath, a line of ice spikes,
 * a leaping slam, a frost roar that shoves crowds off it, and air attacks: a gliding frost-breath pass, a sky dive
 * onto a marked spot (stuck in the ice afterwards: the punish window), a volley of frost bolts from a hover and
 * three blizzard wing beats. Air attacks share a gap ({@link #AIR_GAP}) so the fight stays mostly on the ground,
 * and every one of them ends with the dragon landing near the players. At half health it takes to the air, a
 * blizzard swallows the arena, it rains frost bolts while the ice pillars shatter and crashes down; phase 2 adds a
 * double bite, wider breath, three spike lines, an ice ring on the stomp, spike rings on the dive, triple bolts,
 * freezing gusts, a frost nova and a hail of icicles, with shorter gaps between moves.
 * <p>
 * The breath stream and the ambient frost are spawned by clients from synced state ({@link #BREATH}); bursts and
 * impacts are sent by the server.
 */
public class Glacius extends DragonBoss {
	public static final int WAKE = 1, BITE = 2, BITE2 = 3, TAIL = 4, STOMP = 5, BREATH = 6, SPIKES = 7, LEAP = 8, ROAR = 9,
			PHASE = 10, GLIDE = 11, NOVA = 12, HAIL = 13, DIVE = 14, VOLLEY = 15, GUST = 16, SOAR = 17, PERCH = 18;
	private static final String[] ANIMS = new String[64];
	static {
		ANIMS[WAKE] = "wake"; ANIMS[BITE] = "bite"; ANIMS[BITE2] = "bite2"; ANIMS[TAIL] = "tail"; ANIMS[STOMP] = "stomp";
		ANIMS[BREATH] = "breath"; ANIMS[SPIKES] = "spikes"; ANIMS[LEAP] = "leap"; ANIMS[ROAR] = "roar"; ANIMS[PHASE] = "phase";
		ANIMS[GLIDE] = "glide"; ANIMS[NOVA] = "nova"; ANIMS[HAIL] = "hail"; ANIMS[DIVE] = "dive"; ANIMS[VOLLEY] = "volley";
		ANIMS[GUST] = "gust"; ANIMS[SOAR] = "soar"; ANIMS[PERCH] = "perch"; ANIMS[ACTION_DEATH] = "death";
	}

	/** 2,000 health (1.7.0; Logan: a group in max end-game gear should still need real time and work; 1,000 up to 1.6.0). */
	public static final float HEALTH_MULT = 2.0F;

	/**
	 * The frost tempest (1.7.0, her own long flights; Logan: more flying moves with ice breath, like the fire dragon but
	 * unique) comes on a timer: first {@link #FIRST_TEMPEST} ticks after the wake, then {@link #TEMPEST_GAP} (phase 2
	 * {@link #TEMPEST_GAP_2}) + up to 3 s after each landing.
	 */
	private static final int FIRST_TEMPEST = 500, TEMPEST_GAP = 440, TEMPEST_GAP_2 = 320;
	/** Sweeps: circle radius and height over the floor; rime spikes rise this long after her breath marks them. */
	private static final double SWEEP_R = 24, SWEEP_UP = 10;
	private static final int RIME_DELAY = 16;

	/**
	 * The long winter (1.7.0 phase change, 13.5 s; Logan: long, unique, not the fire dragon's channel): she rises and
	 * shrieks ({@link #SHRIEK}), the storm begins and she seals herself in her wings ({@link #WRAP}); ice grows round
	 * her into a cocoon (whole at {@link #SEALED}) while a whiteout blizzard whirls round the arena, frost bolts fly
	 * from it, the pillars groan; the storm stops dead ({@link #STILL}: the snow hangs in the air, silence), then the
	 * cocoon shatters ({@link #SHATTER}: phase 2, every pillar bursts, rings of ice spikes, an aurora lights the sky),
	 * she dives ({@link #DIVE_AT}) and crashes down ({@link #CRASH}).
	 */
	public static final int RISE = 30, SHRIEK = 32, WRAP = 46, SEALED = 96, STILL = 186, SHATTER = 200, DIVE_AT = 236, CRASH = 246, PHASE_TICKS = 270;

	/** How far the cocoon has grown (0 - 1) at tick t of the phase change. */
	public static float cocoon(float t) {
		if (t < WRAP) return 0.0F;
		if (t >= SHATTER) return 1.0F;
		float k = Math.min(1.0F, (t - WRAP) / (SEALED - WRAP));
		return 1.0F - (1.0F - k) * (1.0F - k);
	}

	/** How far the cocoon's shards have flown (0 - 1, over 14 ticks after it shatters), or -1 before. */
	public static float shatter(float t) {
		return t < SHATTER ? -1.0F : Math.min(1.0F, (t - SHATTER) / 14.0F);
	}

	/** Client hook, set by {@code DragonsClient}: the long winter's storm, the breath hiss. */
	public static java.util.function.Consumer<Glacius> clientFx = g -> {};

	public static String animation(int action) {
		return action >= 0 && action < ANIMS.length ? ANIMS[action] : null;
	}

	private static final BlockState PACKED = Blocks.PACKED_ICE.defaultBlockState(), BLUE = Blocks.BLUE_ICE.defaultBlockState();
	private static final BlockParticleOption ICE_BITS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState());
	private static final BlockParticleOption SNOW_BITS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
	private static final ParticleOptions WARN = Dragons.FROST_MARK;
	private static final ParticleOptions WARN_LOCKED = Dragons.FROST_MARK_LOCKED;
	private static final ParticleOptions FLASH = ColorParticleOption.create(ParticleTypes.FLASH, 0xFFD8F0FF);

	private final List<Move> phase1 = new ArrayList<>(), phase2 = new ArrayList<>();
	private final Move wake = new Wake(), phaseChange = new PhaseChange();

	/** Temporary ice: removed at removeAt (and when the dragon goes). */
	private record Spike(List<BlockPos> blocks, long removeAt) {}
	private record Patch(Vec3 at, long until) {}
	private record Icicle(Vec3 at, long impactAt) {}
	/** A frost bolt in flight: ballistic, bursts on the ground or on a player. */
	private static final class Bolt {
		Vec3 pos, vel;
		final Vec3 aim;
		final float damage;
		int age;
		Bolt(Vec3 pos, Vec3 vel, Vec3 aim, float damage) { this.pos = pos; this.vel = vel; this.aim = aim; this.damage = damage; }
	}
	private static final double BOLT_GRAVITY = 0.035, BOLT_SPEED = 1.05;
	private final List<Spike> spikes = new ArrayList<>();
	private final List<Patch> patches = new ArrayList<>();
	private final List<Icicle> icicles = new ArrayList<>();
	private final List<Bolt> bolts = new ArrayList<>();
	/** Rime: a spike about to rise where her sweeping breath passed (marked until then). */
	private record Rime(Vec3 at, long riseAt, int height, long meltAt) {}
	private final List<Rime> rimes = new ArrayList<>();
	private int tempestAt = Integer.MAX_VALUE;
	private double sweepDir = 1;
	private final Move tempest = new Tempest(), sweep = new Sweep(), perch = new Perch(), plunge = new Dive();

	public Glacius(EntityType<? extends DragonBoss> type, Level level) {
		super(type, level);
		Move bite = new Bite(false), tail = new Tail(), stomp = new Stomp(), breath = new Breath(), spikesMove = new Spikes(), leap = new Leap(), roar = new Roar();
		Move glide = new Glide(), dive = new Dive(), volley = new Volley(), gust = new Gust();
		phase1.addAll(List.of(bite, tail, stomp, breath, spikesMove, leap, roar, glide, dive, volley, gust));
		phase2.addAll(List.of(new Bite(true), tail, stomp, breath, spikesMove, leap, roar, glide, dive, volley, gust, new Nova(), new Hail()));
	}

	@Override
	protected List<Move> extraMoves() {
		return List.of(tempest, sweep, perch);
	}

	@Override
	protected float healthMult() {
		return HEALTH_MULT;
	}

	@Override
	public void wake(int players) {
		super.wake(players);
		tempestAt = tickCount + FIRST_TEMPEST;
	}

	private int tempestGap() {
		return (phase() >= 2 ? TEMPEST_GAP_2 : TEMPEST_GAP) + random.nextInt(60);
	}

	/** The frost tempest comes on a timer, not by chance. */
	@Override
	protected Move scheduled(ServerLevel level, LivingEntity target) {
		if (tempestAt == Integer.MAX_VALUE) tempestAt = tickCount + tempestGap(); // landed (or a tempest was cut short)
		return tickCount >= tempestAt ? tempest : null;
	}

	/** {@code /dragons act sweep|perch}: she comes down again afterwards (the sky dive). */
	@Override
	protected void forced(ServerLevel level, Move m) {
		if (m == sweep || m == perch) flight.add(plunge);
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

	// --- sounds ------------------------------------------------------------------------------------------------

	/** One roar (layered offline, tools/make_roars.js) with a deep chest rumble rolling under it. */
	private void roar(ServerLevel level, float volume) {
		sound(level, Dragons.GLACIUS_ROAR, volume, 1.0F);
		sound(level, Dragons.GLACIUS_ROAR_DEEP, volume * 0.8F, 1.0F);
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return phase() == 0 ? null : Dragons.GLACIUS_GROWL;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource src) {
		return Dragons.GLACIUS_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Dragons.GLACIUS_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 5.0F;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 160;
	}

	// --- phase 1 pillar perch: a hitbox that reaches over the rim ----------------------------------------------------

	/**
	 * Her neck and head in the perch animation (measured from the model): 1.8 to 7.3 blocks ahead of her feet, from
	 * 0.7 below them (breathing down over the edge) to 4.4 above, within 0.9 to either side.
	 */
	static final double NECK_FROM = 1.8, HEAD_TO = 7.3, NECK_HALF_WIDTH = 1.0, NECK_BELOW = 1.0, NECK_ABOVE = 4.5;
	private boolean perchBoxOn;

	/**
	 * Perched on an ice pillar in phase 1 (from the synced action, so server and clients build the same box). Phase 2's
	 * spire perch keeps the plain box: the spire is narrow and lower, she stands in the open on it.
	 */
	public boolean pillarPerch() {
		return (entityData.get(ACTION) & 0xFF) == PERCH && phase() < 2;
	}

	/**
	 * On a pillar the standing box sits behind the rim and only her neck and head show from the floor, so the box
	 * also covers them: out to her head and down past her feet over the pillar's edge.
	 */
	@Override
	protected AABB makeBoundingBox(Vec3 pos) {
		AABB box = super.makeBoundingBox(pos);
		return pillarPerch() ? perchBox(box, pos, getYRot()) : box;
	}

	static AABB perchBox(AABB box, Vec3 pos, float yaw) {
		double r = yaw * Mth.DEG_TO_RAD, fx = -Math.sin(r), fz = Math.cos(r);
		double mid = (NECK_FROM + HEAD_TO) / 2, half = (HEAD_TO - NECK_FROM) / 2;
		// the box round the neck-and-head strip, turned with her
		double ex = Math.abs(fx) * half + Math.abs(fz) * NECK_HALF_WIDTH, ez = Math.abs(fz) * half + Math.abs(fx) * NECK_HALF_WIDTH;
		double cx = pos.x + fx * mid, cz = pos.z + fz * mid;
		return box.minmax(new AABB(cx - ex, pos.y - NECK_BELOW, cz - ez, cx + ex, pos.y + NECK_ABOVE, cz + ez));
	}

	/**
	 * Where she lands on a pillar: on its highest column, nearest the middle on a tie (the domed tops have random
	 * bumps, and landing on the middle column could sink her a block behind a higher one), or null if it's shattered.
	 */
	static Vec3 pillarPeak(ServerLevel level, BlockPos o, FrostArena.Pillar pl, double floorY) {
		Vec3 best = null;
		int bestD = 0, r = pl.radius();
		for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
			int d = dx * dx + dz * dz;
			if (d > (r + 0.5) * (r + 0.5)) continue;
			int x = o.getX() + pl.x() + dx, z = o.getZ() + pl.z() + dz;
			int y = (int) floorY + pl.height() + 4;
			while (y > floorY && level.getBlockState(new BlockPos(x, y, z)).isAir()) y--;
			if (best == null || y + 1 > best.y || y + 1 == best.y && d < bestD) {
				best = new Vec3(x + 0.5, y + 1, z + 0.5);
				bestD = d;
			}
		}
		return best == null || best.y < floorY + 6 ? null : best;
	}

	// --- client: breath stream and frost aura ----------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		// she turns on the spot while perched (and the box goes back once she leaves): rebuild it on both sides
		boolean perch = pillarPerch();
		if (perch || perchBoxOn) setBoundingBox(makeBoundingBox(position()));
		perchBoxOn = perch;
		if (level().isClientSide() && !isRemoved()) clientFrost();
	}

	private void clientFrost() {
		if (isDeadOrDying()) return;
		clientFx.accept(this);
		int ph = phase();
		if (ph == 0) {
			// asleep: cold breath curling from the snout now and then
			if (tickCount % 45 == 0) for (int i = 0; i < 3; i++) add(Dragons.FROST_MIST, at(4.9, 0.3, 0), jitter(0.02, 0.01).add(0, 0.015, 0));
			return;
		}
		Vector3fc b = breathState();
		if (b.x() > 0.0F) breathStream(b);
		// glints off the crystal spine, more in phase 2
		if (random.nextInt(ph >= 2 ? 2 : 4) == 0)
			add(Dragons.FROST_GLINT, at(-5 + random.nextDouble() * 10, 4.4 + random.nextDouble() * 1.4, (random.nextDouble() - 0.5) * 2), jitter(0.01, 0.01));
		if (tickCount % 2 == 0)
			add(ParticleTypes.SNOWFLAKE, at(random.nextDouble() * 8 - 4, 2.5 + random.nextDouble() * 2.5, random.nextDouble() * 4 - 2), jitter(0.02, 0.01));
		if (isFlying()) {
			// snow shaken off the wings, frost streaming from the wing tips
			for (int i = 0; i < 2; i++) {
				double side = (random.nextBoolean() ? 1 : -1) * (3 + random.nextDouble() * 8);
				add(ParticleTypes.SNOWFLAKE, at(random.nextDouble() * 4 - 2, 3.5, side), new Vec3(0, -0.15, 0).add(jitter(0.05, 0.03)));
			}
			if (tickCount % 3 == 0) for (int s = -1; s <= 1; s += 2) add(Dragons.FROST_GLINT, at(-1, 3.8, s * 11), jitter(0.03, 0.03));
		} else if (b.x() == 0.0F && tickCount % 50 == 0) {
			for (int i = 0; i < 2; i++) add(Dragons.FROST_MIST, at(6.3, 4.3, 0), forward().scale(0.05).add(jitter(0.015, 0.01)));
		}
	}

	/** The frost blast: a dense stream of swelling frost puffs, ice splinters and sparkles; frost rolls out where it hits. */
	private void breathStream(Vector3fc b) {
		float yaw = getYRot() * Mth.DEG_TO_RAD, pitch = b.z() * Mth.DEG_TO_RAD;
		Vec3 dir = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
		Vec3 mouth = at(b.x(), b.y(), 0);
		for (int i = 0; i < 11; i++) {
			Vec3 v = dir.add(jitter(0.075, 0.05)).scale(1.0 + random.nextDouble() * 0.75);
			add(Dragons.FROST_BLAST, mouth.add(v.scale(random.nextDouble())), v);
		}
		for (int i = 0; i < 5; i++) add(Dragons.ICE_SHARD, mouth.add(jitter(0.15, 0.15)), dir.add(jitter(0.12, 0.08)).scale(1.4 + random.nextDouble() * 0.7));
		for (int i = 0; i < 3; i++) add(Dragons.FROST_GLINT, mouth.add(dir.scale(random.nextDouble() * 12)).add(jitter(0.5, 0.4)), dir.scale(0.25));
		for (int i = 0; i < 2; i++) add(ParticleTypes.SNOWFLAKE, mouth, dir.add(jitter(0.15, 0.1)).scale(0.9));
		BlockHitResult hit = level().clip(new ClipContext(mouth, mouth.add(dir.scale(30)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		if (hit.getType() == HitResult.Type.BLOCK) {
			Vec3 h = hit.getLocation();
			for (int i = 0; i < 2; i++) add(Dragons.FROST_MIST, h.add(0, 0.3, 0), jitter(0.13, 0.0).add(dir.x * 0.1, 0.02, dir.z * 0.1));
			for (int i = 0; i < 3; i++) add(Dragons.ICE_SHARD, h.add(0, 0.2, 0), jitter(0.14, 0.0).add(0, 0.22 + random.nextDouble() * 0.2, 0));
			add(Dragons.FROST_GLINT, h.add(jitter(0.8, 0.3)).add(0, 0.5, 0), Vec3.ZERO);
		}
	}

	// --- ticking hazards -----------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (isRemoved()) return;
		tickHazards(level);
		if (!isFlying() && onGround() && getDeltaMovement().horizontalDistanceSqr() > 0.004 && tickCount % 11 == 0)
			sound(level, Dragons.GLACIUS_STEP, 2.5F, 0.8F + random.nextFloat() * 0.2F);
	}

	private void tickHazards(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Rime> it = rimes.iterator(); it.hasNext(); ) {
			Rime r = it.next();
			long left = r.riseAt - now;
			if (left > 0) {
				if (left % 3 == 0) {
					p(level, WARN, r.at.add(0, 0.2, 0), 2, 0.4, 0.0);
					if (left <= 6) p(level, WARN_LOCKED, r.at.add(0, 0.25, 0), 1, 0.3, 0.0);
				}
				continue;
			}
			it.remove();
			spike(level, r.at.x, r.at.z, r.height, r.meltAt);
		}
		for (Iterator<Spike> it = spikes.iterator(); it.hasNext(); ) {
			Spike s = it.next();
			if (now >= s.removeAt) {
				melt(level, s);
				it.remove();
			}
		}
		for (Iterator<Patch> it = patches.iterator(); it.hasNext(); ) {
			Patch pt = it.next();
			if (now >= pt.until) {
				it.remove();
				continue;
			}
			if (now % 5 == 0) {
				level.sendParticles(Dragons.FROST_MIST, true, true, pt.at.x, pt.at.y + 0.3, pt.at.z, 1, 1.1, 0.05, 1.1, 0.01);
				level.sendParticles(Dragons.FROST_GLINT, true, true, pt.at.x, pt.at.y + 0.3, pt.at.z, 2, 1.4, 0.2, 1.4, 0.0);
			}
			if (now % 10 == 0) {
				for (LivingEntity e : near(level, pt.at, 2.6)) {
					if (Math.abs(e.getY() - pt.at.y) > 2) continue;
					e.hurtServer(level, damageSources().freeze(), 2.0F);
					freeze(e, 30);
				}
			}
		}
		for (Iterator<Icicle> it = icicles.iterator(); it.hasNext(); ) {
			Icicle ic = it.next();
			long left = ic.impactAt - now;
			if (left > 0) {
				if (left % 3 == 0) ring(level, ic.at, 1.8, 10, WARN);
				if (left <= 12) {
					Vec3 fall = new Vec3(ic.at.x, ic.at.y + left * 1.5, ic.at.z);
					p(level, Dragons.ICE_SHARD, fall, 3, 0.15, 0.0);
					p(level, Dragons.FROST_GLINT, fall, 1, 0.2, 0.0);
					p(level, Dragons.FROST_BLAST, fall, 1, 0.1, 0.0);
				}
				continue;
			}
			it.remove();
			Vec3 c = ic.at.add(0, 0.3, 0);
			p(level, Dragons.ICE_SHARD, c, 16, 0.6, 0.25);
			p(level, Dragons.ICE_SHARD, c, 18, 0.3, 0.3);
			p(level, Dragons.FROST_BLAST, c, 6, 0.4, 0.12);
			p(level, Dragons.FROST_MIST, c, 2, 0.6, 0.04);
			level.playSound(null, ic.at.x, ic.at.y, ic.at.z, Dragons.GLACIUS_SHATTER, SoundSource.HOSTILE, 1.6F, 0.9F + random.nextFloat() * 0.3F);
			for (LivingEntity e : near(level, ic.at.add(0, 0.9, 0), 2.1)) {
				hit(level, e, dmg(9), 0.4, 0.3, ic.at);
				freeze(e, 30);
			}
		}
		for (Iterator<Bolt> it = bolts.iterator(); it.hasNext(); ) {
			Bolt b = it.next();
			if (b.age++ % 3 == 0) ring(level, b.aim, 2.4, 14, WARN);
			b.vel = b.vel.add(0, -BOLT_GRAVITY, 0);
			Vec3 next = b.pos.add(b.vel);
			Vec3 burst = null;
			BlockHitResult hit = level.clip(new ClipContext(b.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
			if (hit.getType() != HitResult.Type.MISS) burst = hit.getLocation();
			for (LivingEntity e : candidates(level))
				if (burst == null && e.getBoundingBox().inflate(0.5).clip(b.pos, next).isPresent()) burst = e.position().add(0, 0.6, 0);
			if (burst == null && b.age > 100) burst = b.pos;
			if (burst != null) {
				it.remove();
				boltBurst(level, burst, b.damage);
				continue;
			}
			b.pos = next;
			// a glowing comet of frost
			p(level, Dragons.FROST_BLAST, b.pos, 3, 0.18, 0.02);
			p(level, Dragons.FROST_GLINT, b.pos, 2, 0.35, 0.02);
			p(level, Dragons.ICE_SHARD, b.pos, 1, 0.2, 0.04);
			pv(level, ParticleTypes.SNOWFLAKE, b.pos, b.vel.scale(-0.1));
		}
	}

	private void launchBolt(ServerLevel level, Vec3 from, Vec3 aim, float damage) {
		Vec3 d = aim.subtract(from);
		double horiz = Math.sqrt(d.x * d.x + d.z * d.z);
		int ticks = Math.max(8, (int) Math.ceil(horiz / BOLT_SPEED));
		Vec3 v = new Vec3(d.x / ticks, (d.y + BOLT_GRAVITY * ticks * (ticks + 1) / 2.0) / ticks, d.z / ticks);
		bolts.add(new Bolt(from, v, aim, damage));
		p(level, Dragons.FROST_BLAST, from, 8, 0.3, 0.14);
		p(level, Dragons.FROST_GLINT, from, 6, 0.5, 0.08);
	}

	private void boltBurst(ServerLevel level, Vec3 c, float damage) {
		for (int i = 0; i < 12; i++) {
			double a = i * Mth.TWO_PI / 12;
			pv(level, Dragons.FROST_BLAST, c.add(0, 0.4, 0), new Vec3(Math.cos(a) * 0.45, 0.08, Math.sin(a) * 0.45));
		}
		p(level, Dragons.ICE_SHARD, c.add(0, 0.4, 0), 22, 0.3, 0.32);
		p(level, Dragons.ICE_SHARD, c.add(0, 0.3, 0), 14, 0.5, 0.25);
		p(level, Dragons.FROST_MIST, c.add(0, 0.3, 0), 3, 0.6, 0.03);
		p(level, Dragons.FROST_GLINT, c.add(0, 0.8, 0), 8, 1.0, 0.04);
		p(level, FLASH, c.add(0, 0.6, 0), 1, 0, 0);
		level.playSound(null, c.x, c.y, c.z, Dragons.GLACIUS_SHATTER, SoundSource.HOSTILE, 2.2F, 0.8F + random.nextFloat() * 0.3F);
		level.playSound(null, c.x, c.y, c.z, Dragons.GLACIUS_IMPACT, SoundSource.HOSTILE, 1.4F, 1.4F);
		for (LivingEntity e : near(level, c.add(0, 0.6, 0), 2.9)) {
			hit(level, e, damage, 0.6, 0.35, c);
			freeze(e, 60);
		}
	}

	private void melt(ServerLevel level, Spike s) {
		for (BlockPos pos : s.blocks) {
			BlockState st = level.getBlockState(pos);
			if (st.is(Blocks.PACKED_ICE) || st.is(Blocks.BLUE_ICE)) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				if (random.nextInt(3) == 0) {
					level.sendParticles(ICE_BITS, true, true, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.05);
					level.sendParticles(Dragons.FROST_GLINT, true, true, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0.3, 0.3, 0.3, 0.0);
				}
			}
		}
	}

	@Override
	public void remove(RemovalReason reason) {
		if (level() instanceof ServerLevel sl) {
			for (Spike s : spikes) melt(sl, s);
			spikes.clear();
			patches.clear();
			icicles.clear();
			bolts.clear();
			rimes.clear();
		}
		super.remove(reason);
	}

	/** A spike column at the floor below (x, z); hits players on it. */
	private void spike(ServerLevel level, double x, double z, int height, long removeAt) {
		BlockPos base = BlockPos.containing(x, floorY(), z);
		for (int i = 0; i < 4 && !level.getBlockState(base).isAir(); i++) base = base.above();
		for (int i = 0; i < 4 && level.getBlockState(base.below()).isAir(); i++) base = base.below();
		List<BlockPos> placed = new ArrayList<>();
		for (int i = 0; i < height; i++) {
			BlockPos at = base.above(i);
			if (!level.getBlockState(at).isAir()) break;
			level.setBlock(at, i == height - 1 ? BLUE : PACKED, Block.UPDATE_ALL);
			placed.add(at);
		}
		if (placed.isEmpty()) return;
		spikes.add(new Spike(placed, removeAt));
		Vec3 c = Vec3.atBottomCenterOf(base);
		p(level, ICE_BITS, c.add(0, 0.5, 0), 12, 0.4, 0.15);
		p(level, Dragons.ICE_SHARD, c.add(0, 0.6, 0), 8, 0.3, 0.3);
		p(level, Dragons.FROST_GLINT, c.add(0, 0.5 + height * 0.5, 0), 3, 0.4, 0.02);
		p(level, Dragons.FROST_MIST, c.add(0, 0.3, 0), 1, 0.3, 0.02);
		level.playSound(null, c.x, c.y, c.z, Dragons.GLACIUS_SHATTER, SoundSource.HOSTILE, 1.0F, 1.3F + random.nextFloat() * 0.3F);
		for (LivingEntity e : near(level, c.add(0, 1, 0), 1.9)) hit(level, e, dmg(8), 0.3, 0.9, c);
	}

	/** Impact on the ground: frost rolling out in a ring, ice splinters and chunks flying, a cold flash. */
	private void shockwave(ServerLevel level, Vec3 c, double r) {
		int n = Math.max(16, (int) (r * 4));
		for (int i = 0; i < n; i++) {
			double a = i * Mth.TWO_PI / n, cx = Math.cos(a), cz = Math.sin(a);
			pv(level, Dragons.FROST_MIST, new Vec3(c.x + cx * 0.8, c.y + 0.3, c.z + cz * 0.8), new Vec3(cx, 0.01, cz).scale(r * 0.065));
			pv(level, Dragons.FROST_BLAST, new Vec3(c.x + cx, c.y + 0.6, c.z + cz), new Vec3(cx, 0.08, cz).scale(r * 0.1));
		}
		p(level, Dragons.ICE_SHARD, c.add(0, 0.5, 0), (int) (r * 6), r * 0.25, 0.35);
		p(level, ICE_BITS, c.add(0, 0.4, 0), (int) (r * 5), r * 0.3, 0.25);
		p(level, SNOW_BITS, c.add(0, 0.3, 0), (int) (r * 4), r * 0.35, 0.2);
		p(level, Dragons.FROST_GLINT, c.add(0, 1, 0), (int) (r * 3), r * 0.4, 0.05);
		p(level, FLASH, c.add(0, 0.8, 0), 1, 0, 0);
		level.playSound(null, c.x, c.y, c.z, Dragons.GLACIUS_IMPACT, SoundSource.HOSTILE, 4.0F, 0.8F);
	}

	/** Leaving the ground: snow and frost blown out from under the wings. */
	private void takeoff(ServerLevel level) {
		setFlying(true);
		sound(level, Dragons.GLACIUS_WINGS, 4.5F, 0.55F);
		Vec3 c = position();
		for (int i = 0; i < 20; i++) {
			double a = i * Mth.TWO_PI / 20;
			pv(level, Dragons.FROST_MIST, c.add(Math.cos(a) * 2, 0.3, Math.sin(a) * 2), new Vec3(Math.cos(a), 0.02, Math.sin(a)).scale(0.5));
		}
		p(level, SNOW_BITS, c.add(0, 0.4, 0), 40, 2.5, 0.25);
		p(level, ParticleTypes.SNOWFLAKE, c.add(0, 1, 0), 40, 3.0, 0.2);
	}

	private void touchdown(ServerLevel level, double r) {
		setFlying(false);
		noPhysics = false;
		setDeltaMovement(Vec3.ZERO);
		shockwave(level, position(), r);
	}

	/** Frost gathering into the mouth before a breath or a bolt. */
	private void gather(ServerLevel level, Vec3 mouth) {
		for (int i = 0; i < 3; i++) {
			Vec3 from = mouth.add(random.nextGaussian() * 2, random.nextGaussian() * 1.5, random.nextGaussian() * 2);
			pv(level, Dragons.FROST_GLINT, from, mouth.subtract(from).scale(0.1));
		}
		if (tickCount % 3 == 0) p(level, Dragons.FROST_BLAST, mouth, 1, 0.1, 0.01);
	}

	// --- moves ---------------------------------------------------------------------------------------------------------

	/** Opening roar when the gate seals. */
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
				for (int i = 0; i < 24; i++) pv(level, Dragons.FROST_BLAST, head, forward().add(jitter(0.35, 0.25)).add(0, 0.5, 0).scale(0.7 + random.nextDouble() * 0.4));
				p(level, Dragons.FROST_GLINT, head, 30, 2.5, 0.05);
				p(level, ParticleTypes.SNOWFLAKE, head, 60, 2.0, 0.25);
			}
		}
	}

	private class Bite extends Move {
		private final boolean twice;
		Bite(boolean twice) { super(twice ? "bite2" : "bite", twice ? BITE2 : BITE, twice ? 54 : 34, 0); this.twice = twice; }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			if (d > 12) return 0;
			return d <= 9 && angleTo(t) < 35 ? 30 : 8;
		}
		@Override public float turnRate(int t) { return t < 10 || twice && t > 18 && t < 30 ? 7 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 2) sound(level, Dragons.GLACIUS_GROWL, 3.0F, 1.1F);
			lunge(level, t, 10);
			if (twice) lunge(level, t, 30);
		}
		private void lunge(ServerLevel level, int t, int at) {
			if (t >= at && t < at + 6) setDeltaMovement(forward().scale(0.5).add(0, getDeltaMovement().y, 0));
			if (t == at + 5) {
				sound(level, Dragons.GLACIUS_BITE, 3.0F, 0.8F);
				Vec3 jaw = at(5.2, 1.2, 0);
				for (LivingEntity e : near(level, jaw, 2.7)) hit(level, e, dmg(9), 0.8, 0.3, position());
				p(level, Dragons.ICE_SHARD, jaw, 10, 0.4, 0.25);
				p(level, Dragons.FROST_BLAST, jaw, 4, 0.3, 0.06);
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
			if (t == 4) sound(level, Dragons.GLACIUS_GROWL, 3.0F, 0.8F);
			if (t >= 16 && t < 26) {
				setYRot(getYRot() + 30.0F);
				yBodyRot = getYRot();
				yHeadRot = getYRot();
				if (t == 16) sound(level, Dragons.GLACIUS_WINGS, 3.0F, 0.7F);
				Vec3 tip = at(-7.5, 1.0, 0);
				p(level, Dragons.ICE_SHARD, tip, 5, 0.6, 0.2);
				p(level, Dragons.FROST_MIST, tip.add(0, -0.6, 0), 1, 0.4, 0.05);
				p(level, ParticleTypes.SNOWFLAKE, tip, 5, 0.8, 0.1);
				for (LivingEntity e : near(level, position().add(0, 1, 0), 9.5)) {
					if (hitOnce.add(e)) hit(level, e, dmg(10), 1.5, 0.45, position());
				}
			}
		}
	}

	private class Stomp extends Move {
		Stomp() { super("stomp", STOMP, 42, 40); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d <= 9 && angleTo(t) < 60 ? 20 : 0; }
		@Override public float turnRate(int t) { return t < 12 ? 4 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 4) sound(level, Dragons.GLACIUS_ROAR, 3.0F, 1.2F);
			if (t == 22) {
				Vec3 c = at(3.5, 0, 0);
				shockwave(level, c, 6);
				for (LivingEntity e : near(level, c, 6.5)) hit(level, e, dmg(11), 1.0, 0.6, c);
				for (LivingEntity e : near(level, c, 10)) freeze(e, 40);
				if (phase() >= 2) {
					long until = level.getGameTime() + 60;
					for (int i = 0; i < 14; i++) {
						double a = i * Math.PI * 2 / 14;
						spike(level, c.x + Math.cos(a) * 6.5, c.z + Math.sin(a) * 6.5, 2 + random.nextInt(2), until);
					}
				}
			}
		}
	}

	/** Sweeping frost blast: the dragon turns its whole body through the sweep, so the stream leaves its mouth. */
	private class Breath extends Move {
		/** Mouth (forward, up) every 4 ticks of the charge, measured from the breath animation (it rears its head up). */
		private static final double[][] CHARGE_MOUTH = { { 6.3, 4.4 }, { 6.1, 4.9 }, { 5.8, 5.5 }, { 5.3, 6.1 }, { 5.05, 6.45 }, { 6.2, 4.95 }, { 6.7, 3.1 } };
		private float baseYaw;
		Breath() { super("breath", BREATH, 72, 80); }
		private Vec3 chargeMouth(int t) {
			double k = Math.min(CHARGE_MOUTH.length - 1.001, t / 4.0);
			int i = (int) k;
			double f = k - i;
			double[] a = CHARGE_MOUTH[i], c = CHARGE_MOUTH[i + 1];
			return at(a[0] + (c[0] - a[0]) * f, a[1] + (c[1] - a[1]) * f, 0);
		}
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 5 && d <= 18 && angleTo(t) < 50 ? 25 : 0; }
		@Override public float turnRate(int t) { return t < 20 ? 5 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 0) sound(level, Dragons.GLACIUS_BREATH_CHARGE, 3.0F, 0.8F);
			if (t < 22) gather(level, chargeMouth(t));
			if (t == 20) {
				// sweep from one side of the target to the other
				baseYaw = getYRot();
			}
			if (t >= 22 && t < 58) {
				float spread = phase() >= 2 ? 45 : 30;
				float yaw = baseYaw - spread + (t - 22) / 36.0F * spread * 2;
				setYRot(yaw);
				yBodyRot = yaw;
				yHeadRot = yaw;
				breath(6.7F, 3.1F, 12.0F);
				float r = yaw * Mth.DEG_TO_RAD;
				Vec3 dir = new Vec3(-Mth.sin(r), -0.22, Mth.cos(r));
				Vec3 mouth = at(6.7, 3.1, 0);
				if (t == 22) sound(level, Dragons.GLACIUS_SHATTER, 2.5F, 1.6F);
				if (t % 8 == 0) sound(level, Dragons.GLACIUS_BREATH, 3.0F, 0.9F + random.nextFloat() * 0.2F);
				if (t % 3 == 0) {
					for (LivingEntity e : inCone(level, mouth, dir, 15, 14)) {
						e.hurtServer(level, damageSources().mobAttack(Glacius.this), dmg(3));
						freeze(e, 40);
					}
				}
			}
			if (t == 58) stopBreath();
		}
		@Override public void end(DragonBoss b, ServerLevel level) { stopBreath(); }
	}

	private class Spikes extends Move {
		private final float[] yaws = new float[3];
		Spikes() { super("spikes", SPIKES, 52, 60); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			if (d < 7 || d > 26 || angleTo(t) > 40) return 0;
			return phase() >= 2 ? 25 : 20;
		}
		@Override public float turnRate(int t) { return t < 14 ? 6 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 6) sound(level, Dragons.GLACIUS_GROWL, 3.0F, 0.9F);
			if (t == 16) {
				float base = target != null ? yawTo(target.position()) : getYRot();
				yaws[0] = base;
				yaws[1] = base - 22;
				yaws[2] = base + 22;
				Vec3 c = at(3.0, 0, 1.5);
				shockwave(level, c, 2.5);
			}
			if (t > 16 && t <= 42 && t % 2 == 0) {
				int k = (t - 18) / 2;
				double dist = 3.5 + k * 1.6;
				long until = level.getGameTime() + 50;
				int lines = phase() >= 2 ? 3 : 1;
				for (int l = 0; l < lines; l++) {
					float r = yaws[l] * Mth.DEG_TO_RAD;
					spike(level, getX() - Mth.sin(r) * dist, getZ() + Mth.cos(r) * dist, 2 + random.nextInt(3), until);
				}
			}
		}
	}

	private class Leap extends Move {
		private Vec3 from, to;
		Leap() { super("leap", LEAP, 62, 100); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return d >= 12 ? 30 : d >= 8 ? 6 : 0; }
		@Override public float turnRate(int t) { return t < 14 ? 6 : 0; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 14) {
				from = position();
				Vec3 aim = target != null ? target.position().add(target.getDeltaMovement().scale(8)) : at(12, 0, 0);
				Vec3 d = aim.subtract(from).multiply(1, 0, 1);
				double len = Math.min(d.length(), 28);
				to = len < 0.1 ? from : from.add(d.normalize().scale(Math.max(0, len - 3)));
				to = new Vec3(to.x, floorY(), to.z);
				takeoff(level);
			}
			if (t > 14 && t <= 34 && from != null) {
				double s = (t - 14) / 20.0;
				Vec3 at = from.lerp(to, s).add(0, 7 * 4 * s * (1 - s), 0);
				setDeltaMovement(at.subtract(position()));
				turnTo(to.add(to.subtract(from)), 20);
			}
			if (t == 35) {
				touchdown(level, 7);
				Vec3 c = position();
				for (LivingEntity e : near(level, c.add(0, 1, 0), 7.5)) hit(level, e, dmg(13), 1.3, 0.6, c);
				for (LivingEntity e : near(level, c, 12)) freeze(e, 30);
			}
		}
		@Override public void end(DragonBoss b, ServerLevel level) { setFlying(false); }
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
					freeze(e, 40);
				}
				radial(level, Dragons.FROST_BLAST, position().add(0, 2.5, 0), 36, 0.95, 0.04);
				radial(level, Dragons.FROST_MIST, position().add(0, 0.5, 0), 20, 0.6, 0.0);
				p(level, Dragons.FROST_GLINT, at(6.7, 3.9, 0), 20, 2.0, 0.05);
			}
		}
	}

	/**
	 * Half health: the long winter (1.7.0; 7.5 s up to 1.6.0). Timeline in {@link #SHRIEK} ... {@link #CRASH}; the
	 * cocoon, the storm, the stillness, the shards and the aurora are drawn by each client from her synced action
	 * ({@code client.WinterFx}, {@code client.DragonRenderer}). Invulnerable throughout.
	 */
	private class PhaseChange extends Move {
		private static final double HOVER = 11;
		private static final double[] RINGS = { 11, 19, 27 };
		private final List<List<Vec3>> rings = new ArrayList<>();
		PhaseChange() { super("phase", PHASE, PHASE_TICKS, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public boolean invulnerable() { return true; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			takeoff(level);
			noPhysics = true;
			stopBreath();
			rings.clear();
			tempestAt = Integer.MAX_VALUE; // timed again from the landing
			sound(level, Dragons.GLACIUS_HURT, 5.0F, 0.6F);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 center = home();
			double hover = floorY() + HOVER;
			if (t < RISE) {
				flyTo(new Vec3(center.x, hover, center.z), 0.08, 0.8);
				if (t % 8 == 0) sound(level, Dragons.GLACIUS_WINGS, 4.0F, 0.6F);
			} else if (t < DIVE_AT) {
				Vec3 goal = new Vec3(center.x, hover + Math.sin(t * 0.08) * (t < WRAP || t >= SHATTER ? 0.4 : 0.15), center.z);
				setDeltaMovement(goal.subtract(position()).scale(0.15));
				if (target != null && (t < WRAP || t >= SHATTER)) turnTo(target.position(), 4);
				if ((t < WRAP || t >= SHATTER) && t % 10 == 0) sound(level, Dragons.GLACIUS_WINGS, 3.0F, 0.6F);
			}
			Vec3 heart = body(0, 3.2, 0);
			if (t == SHRIEK) {
				// a shriek at the sky: the storm begins
				roar(level, 9.0F);
				radial(level, Dragons.FROST_BLAST, position().add(0, 3, 0), 48, 1.2, 0.0);
				p(level, ParticleTypes.SNOWFLAKE, position(), 160, 6.0, 0.4);
				p(level, FLASH, position().add(0, 3, 0), 1, 0, 0);
			}
			if (t == WRAP) {
				// wings close round her; the first crystals
				sound(level, Dragons.GLACIUS_WINGS, 5.0F, 0.45F);
				sound(level, Dragons.GLACIUS_CRYSTAL, 4.0F, 0.5F);
			}
			if (t > WRAP && t < SEALED) {
				// ice grows round her: chimes rising in pitch, frost drawn in
				if (t % 5 == 0) sound(level, Dragons.GLACIUS_CRYSTAL, 3.5F, 0.5F + (t - WRAP) / (float) (SEALED - WRAP) * 1.0F);
				if (t % 2 == 0) gather(level, heart);
			}
			if (t >= SEALED && t < STILL) {
				if (t % 16 == 0) sound(level, Dragons.GLACIUS_CRYSTAL, 3.0F, 1.5F + random.nextFloat() * 0.2F);
				// the pillars groan and crack in the cold
				if (t % 13 == 0) crackPillar(level);
				// frost bolts torn from the storm at the players
				if (t >= 104 && t <= 176 && (t - 104) % 12 == 0) {
					List<? extends LivingEntity> c = candidates(level);
					if (!c.isEmpty()) {
						LivingEntity e = c.get(random.nextInt(c.size()));
						sound(level, Dragons.GLACIUS_SHATTER, 3.0F, 1.6F);
						launchBolt(level, heart, inArena(new Vec3(e.getX() + random.nextGaussian(), floorY(), e.getZ() + random.nextGaussian()), 38), dmg(6));
					}
				}
			}
			if (t == 150) markRings();
			if (t >= 150 && t < SHATTER + 12 && t % 3 == 0) {
				// where the ice will burst out of the floor: three rings round the middle (stand between them)
				int rise = 0;
				for (List<Vec3> ring : rings) {
					int at = SHATTER + 3 + rise++ * 4;
					if (t >= at) continue;
					for (Vec3 v : ring) p(level, t >= STILL ? WARN_LOCKED : WARN, v.add(0, 0.2, 0), 1, 0.25, 0.0);
				}
			}
			if (t == STILL) sound(level, Dragons.GLACIUS_CRYSTAL, 3.0F, 2.0F); // the storm stops dead: one high note
			if (t == SHATTER) {
				enterPhase(2);
				sound(level, Dragons.GLACIUS_SHATTER, 6.0F, 0.5F);
				sound(level, Dragons.GLACIUS_IMPACT, 5.0F, 0.6F);
				roar(level, 9.0F);
				radial(level, Dragons.FROST_BLAST, heart, 64, 1.5, 0.0);
				radial(level, Dragons.ICE_SHARD, heart, 48, 1.3, 0.12);
				p(level, Dragons.FROST_GLINT, heart, 60, 5.0, 0.1);
				p(level, ICE_BITS, heart, 80, 3.0, 0.6);
				p(level, FLASH, heart, 1, 0, 0);
				shatterPillars(level);
				// the blast shoves everyone back (no damage)
				for (LivingEntity e : near(level, new Vec3(center.x, floorY() + 1, center.z), 18)) {
					Vec3 d = e.position().subtract(center).multiply(1, 0, 1);
					d = d.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : d.normalize();
					fling(e, d.x * 1.4, 0.55, d.z * 1.4);
					throwNow(e);
				}
			}
			for (int i = 0; i < rings.size(); i++) {
				if (t != SHATTER + 3 + i * 4) continue;
				long until = level.getGameTime() + 140;
				for (Vec3 v : rings.get(i)) spike(level, v.x, v.z, 2 + random.nextInt(2), until);
				sound(level, Dragons.GLACIUS_SHATTER, 4.0F, 0.7F + i * 0.15F);
			}
			if (t == SHATTER + 8) roar(level, 7.0F);
			if (t >= DIVE_AT && t < CRASH) {
				Vec3 goal = new Vec3(center.x, floorY(), center.z);
				setDeltaMovement(goal.subtract(position()).scale(1.0 / (CRASH - t)));
				p(level, Dragons.FROST_BLAST, position().add(0, 2, 0), 4, 1.2, 0.05);
				if (t == DIVE_AT) sound(level, Dragons.GLACIUS_WINGS, 5.0F, 0.45F);
			}
			if (t == CRASH) {
				touchdown(level, 14);
				Vec3 c = position();
				for (LivingEntity e : near(level, c.add(0, 1, 0), 16)) hit(level, e, dmg(10), 1.8, 0.7, c);
				for (LivingEntity e : near(level, c, 24)) freeze(e, 60);
			}
			if (t == CRASH + 10) roar(level, 6.0F);
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			setFlying(false);
			noPhysics = false;
		}

		private void markRings() {
			rings.clear();
			Vec3 c = home();
			for (double r : RINGS) {
				List<Vec3> ring = new ArrayList<>();
				int n = (int) Math.round(Mth.TWO_PI * r / 3.2);
				double off = random.nextDouble() * Mth.TWO_PI;
				for (int i = 0; i < n; i++) {
					double a = off + i * Mth.TWO_PI / n;
					ring.add(new Vec3(c.x + Math.cos(a) * r, floorY(), c.z + Math.sin(a) * r));
				}
				rings.add(ring);
			}
		}
	}

	/** A groan and a burst of ice chips somewhere up one of the pillars (the long winter). */
	private void crackPillar(ServerLevel level) {
		if (fight() == null || !(fight().kind().layout() instanceof FrostArena arena) || arena.pillars().isEmpty()) return;
		BlockPos o = fight().origin();
		FrostArena.Pillar pl = arena.pillars().get(random.nextInt(arena.pillars().size()));
		Vec3 c = new Vec3(o.getX() + pl.x() + 0.5, floorY() + 2 + random.nextDouble() * pl.height() * 0.7, o.getZ() + pl.z() + 0.5);
		level.playSound(null, c.x, c.y, c.z, Dragons.GLACIUS_SHATTER, SoundSource.HOSTILE, 2.5F, 0.4F + random.nextFloat() * 0.2F);
		p(level, ICE_BITS, c, 14, pl.radius() * 0.6, 0.15);
		p(level, Dragons.ICE_SHARD, c, 8, pl.radius() * 0.5, 0.2);
		p(level, Dragons.FROST_GLINT, c, 4, pl.radius(), 0.02);
	}

	// --- the frost tempest (1.7.0): a chain of flights on a timer ----------------------------------------------------------

	/** Takes to the sky with a roar: sweeps round the arena, a perch, more sweeps (phase 2), then the sky dive. */
	private class Tempest extends Move {
		private static final int LAUNCH = 8;
		Tempest() { super("tempest", VOLLEY, 24, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public float turnRate(int t) { return t < LAUNCH ? 6 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			flight.clear();
			if (phase() >= 2) flight.addAll(List.of(sweep, sweep, perch, sweep, plunge));
			else flight.addAll(List.of(sweep, perch, sweep, plunge));
			tempestAt = Integer.MAX_VALUE; // the next one is timed from the landing
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 1) roar(level, 5.0F);
			if (t == LAUNCH) {
				takeoff(level);
				noPhysics = true;
			}
			if (t > LAUNCH) {
				flyTo(new Vec3(getX(), floorY() + SWEEP_UP + 2, getZ()), 0.12, 1.2);
				if (t % 8 == 0) sound(level, Dragons.GLACIUS_WINGS, 4.5F, 0.55F);
			}
		}
	}

	/**
	 * Swings round the arena on a wide curve ({@link #SWEEP_R} out, {@link #SWEEP_UP} up), breathing frost onto the
	 * floor ahead of her; rime spikes burst up along the frozen trail {@link #RIME_DELAY} ticks later (marked), leaving
	 * a fence of ice across the arena for a few seconds. Alternates direction.
	 */
	private class Sweep extends Move {
		private static final int LEN = 84, ARRIVE = 14, BREATH_FROM = 16, BREATH_TO = 72;
		private static final float PITCH = 48.0F, MOUTH_FWD = 6.5F, MOUTH_UP = 1.8F;
		private double angle0, span;
		Sweep() { super("sweep", SOAR, LEN, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			Vec3 h = home();
			angle0 = Math.atan2(getZ() - h.z, getX() - h.x);
			sweepDir = -sweepDir;
			span = phase() >= 2 ? 2.9 : 2.5;
			sound(level, Dragons.GLACIUS_BREATH_CHARGE, 3.0F, 1.0F);
			sound(level, Dragons.GLACIUS_ROAR_ICE, 3.5F, 1.1F);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 h = home();
			double up = floorY() + SWEEP_UP;
			double k = t < ARRIVE ? 0 : Math.min(1.0, (t - ARRIVE) / (double) (LEN - 8 - ARRIVE));
			double a = angle0 + sweepDir * span * k;
			Vec3 goal = new Vec3(h.x + Math.cos(a) * SWEEP_R, up, h.z + Math.sin(a) * SWEEP_R);
			if (t < ARRIVE) flyTo(goal, 0.2, 1.3);
			else setDeltaMovement(goal.subtract(position()).scale(Math.min(1.0, slow())));
			double ahead = a + sweepDir * 0.35;
			turnTo(new Vec3(h.x + Math.cos(ahead) * SWEEP_R, up, h.z + Math.sin(ahead) * SWEEP_R), 20);
			if (t % 10 == 0) sound(level, Dragons.GLACIUS_WINGS, 3.5F, 0.6F);
			if (t >= BREATH_FROM && t <= BREATH_TO) {
				breath(MOUTH_FWD, MOUTH_UP, PITCH);
				Vec3 mouth = at(MOUTH_FWD, MOUTH_UP, 0);
				double dist = Math.max(0, mouth.y - floorY()) / Math.tan(PITCH * Mth.DEG_TO_RAD);
				Vec3 ground = new Vec3(mouth.x + forward().x * dist, floorY(), mouth.z + forward().z * dist);
				long now = level.getGameTime();
				boolean p2 = phase() >= 2;
				if (t % 8 == 0) sound(level, Dragons.GLACIUS_BREATH, 3.0F, 1.0F);
				if (t % 3 == 0) {
					for (LivingEntity e : near(level, ground.add(0, 1, 0), 3.2)) {
						e.hurtServer(level, damageSources().mobAttack(Glacius.this), dmg(p2 ? 4 : 3));
						freeze(e, 40);
					}
				}
				if (t % 2 == 0 && home().distanceTo(new Vec3(ground.x, home().y, ground.z)) < 38)
					rimes.add(new Rime(ground, now + RIME_DELAY, p2 ? 3 + random.nextInt(2) : 2 + random.nextInt(2), now + RIME_DELAY + (p2 ? 140 : 100)));
				if (t % 6 == 0) patches.add(new Patch(ground, now + (p2 ? 100 : 50)));
			}
			if (t == BREATH_TO + 1) stopBreath();
		}
		@Override public void end(DragonBoss b, ServerLevel level) { stopBreath(); }
	}

	/**
	 * Lands on top of an ice pillar (phase 2, the pillars gone: on a spire of ice it raises), roars down at the players
	 * and sweeps a long frost breath across the floor below, freezing it; phase 2 also spits frost bolts; then pushes off
	 * (a raised spire shatters). Out of sword reach: bows, or build up.
	 */
	private class Perch extends Move {
		private static final int LAND = 26, ROAR_AT = 32, INHALE = 44, BREATH_FROM = 54, BREATH_TO = 112, LEAVE = 142;
		private static final int[] BOLTS = { 118, 126, 134 };
		private Vec3 top;
		private Spike spire;
		private float baseYaw;
		Perch() { super("perch", PERCH, 150, 0); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			if (!isFlying()) takeoff(level);
			noPhysics = true;
			spire = null;
			top = phase() < 2 ? pillarTop(level, target) : null;
			if (top == null) top = raiseSpire(level, target);
			baseYaw = getYRot();
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t < LAND) {
				flyTo(top.add(0, 2.5 * (1.0 - t / (double) LAND), 0), 0.25, 1.4);
				turnTo(target != null ? target.position() : home(), 12);
				if (t % 8 == 0) sound(level, Dragons.GLACIUS_WINGS, 4.0F, 0.6F);
			}
			if (t == LAND) {
				sound(level, Dragons.GLACIUS_IMPACT, 4.0F, 0.8F);
				sound(level, Dragons.GLACIUS_SHATTER, 3.0F, 0.6F);
				p(level, ICE_BITS, top, 30, 1.5, 0.2);
				p(level, SNOW_BITS, top, 20, 1.8, 0.15);
				p(level, Dragons.FROST_MIST, top, 4, 1.0, 0.03);
			}
			if (t >= LAND && t < LEAVE) {
				setPos(top.x, top.y, top.z);
				setDeltaMovement(Vec3.ZERO);
			}
			if (t >= LAND && t < BREATH_FROM && target != null) turnTo(target.position(), 8);
			if (t == ROAR_AT) roar(level, 6.0F);
			if (t == INHALE) sound(level, Dragons.GLACIUS_BREATH_CHARGE, 3.0F, 0.8F);
			if (t >= INHALE && t < BREATH_FROM) {
				gather(level, at(6.7, 2.4, 0));
				baseYaw = target != null ? yawTo(target.position()) : getYRot();
			}
			if (t >= BREATH_FROM && t <= BREATH_TO) {
				float spread = phase() >= 2 ? 50 : 38;
				float yaw = baseYaw - spread + (t - BREATH_FROM) / (float) (BREATH_TO - BREATH_FROM) * spread * 2;
				setYRot(yaw);
				yBodyRot = yaw;
				yHeadRot = yaw;
				float pitch = (float) Math.toDegrees(Math.atan2(top.y + 0.5 - floorY(), 14.0));
				breath(6.2F, 0.5F, pitch);
				float r = yaw * Mth.DEG_TO_RAD, pr = pitch * Mth.DEG_TO_RAD;
				Vec3 dir = new Vec3(-Mth.sin(r) * Mth.cos(pr), -Mth.sin(pr), Mth.cos(r) * Mth.cos(pr));
				Vec3 mouth = at(6.2, 0.5, 0);
				if (t % 8 == 0) sound(level, Dragons.GLACIUS_BREATH, 3.5F, 0.9F + random.nextFloat() * 0.2F);
				if (t % 3 == 0) {
					for (LivingEntity e : inCone(level, mouth, dir, 30, 13)) {
						e.hurtServer(level, damageSources().mobAttack(Glacius.this), dmg(3.5F));
						freeze(e, 40);
					}
				}
				if (t % 5 == 0) {
					BlockHitResult hit = level.clip(new ClipContext(mouth, mouth.add(dir.scale(30)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, Glacius.this));
					if (hit.getType() == HitResult.Type.BLOCK) {
						long now = level.getGameTime();
						patches.add(new Patch(hit.getLocation(), now + (phase() >= 2 ? 120 : 80)));
					}
				}
			}
			if (t == BREATH_TO + 1) stopBreath();
			if (phase() >= 2) for (int s : BOLTS) {
				if (t != s) continue;
				List<? extends LivingEntity> c = candidates(level);
				if (c.isEmpty()) continue;
				LivingEntity e = c.get(random.nextInt(c.size()));
				sound(level, Dragons.GLACIUS_BREATH, 3.0F, 1.5F);
				launchBolt(level, at(5.9, 0.2, 0), inArena(new Vec3(e.getX() + random.nextGaussian(), floorY(), e.getZ() + random.nextGaussian()), 38), dmg(6));
			}
			if (t == LEAVE) {
				takeoff(level);
				breakSpire(level);
			}
			if (t > LEAVE) setDeltaMovement(forward().scale(0.3).add(0, 0.35, 0));
		}
		@Override public void end(DragonBoss b, ServerLevel level) {
			stopBreath();
			breakSpire(level);
		}

		private void breakSpire(ServerLevel level) {
			if (spire == null) return;
			melt(level, spire);
			spikes.remove(spire);
			Vec3 c = Vec3.atBottomCenterOf(spire.blocks().get(0));
			level.playSound(null, c.x, c.y, c.z, Dragons.GLACIUS_SHATTER, SoundSource.HOSTILE, 4.0F, 0.6F);
			p(level, Dragons.ICE_SHARD, c.add(0, 4, 0), 40, 1.5, 0.35);
			p(level, ICE_BITS, c.add(0, 4, 0), 40, 1.2, 0.3);
			spire = null;
		}

		/** The top of the standing pillar that's 10-30 blocks from the target (else the nearest), to land on; null if none stands. */
		private Vec3 pillarTop(ServerLevel level, LivingEntity target) {
			if (fight() == null || !(fight().kind().layout() instanceof FrostArena arena)) return null;
			BlockPos o = fight().origin();
			Vec3 from = target != null ? target.position() : position();
			Vec3 best = null;
			double bestScore = Double.MAX_VALUE;
			for (FrostArena.Pillar pl : arena.pillars()) {
				Vec3 top = pillarPeak(level, o, pl, floorY());
				if (top == null) continue; // shattered
				double d = Math.hypot(top.x - from.x, top.z - from.z);
				double score = d < 10 ? 100 + d : d > 30 ? 50 + d : d;
				if (score < bestScore) {
					bestScore = score;
					best = top;
				}
			}
			return best;
		}

		/** Raises a spire of ice (10 high) ~22 blocks out from the middle on the target's side, to land on. */
		private Vec3 raiseSpire(ServerLevel level, LivingEntity target) {
			Vec3 h = home();
			double a = target != null ? Math.atan2(target.getZ() - h.z, target.getX() - h.x) + (random.nextDouble() - 0.5) * 1.2 : random.nextDouble() * Mth.TWO_PI;
			BlockPos base = BlockPos.containing(h.x + Math.cos(a) * 22, floorY(), h.z + Math.sin(a) * 22);
			for (int i = 0; i < 4 && !level.getBlockState(base).isAir(); i++) base = base.above();
			List<BlockPos> placed = new ArrayList<>();
			int height = 10;
			for (int dy = 0; dy < height; dy++) {
				int r = dy < 5 ? 2 : dy < 8 ? 1 : 0;
				for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
					if (dx * dx + dz * dz > r * r + 1) continue;
					BlockPos at = base.offset(dx, dy, dz);
					if (!level.getBlockState(at).isAir()) continue;
					level.setBlock(at, dx == 0 && dz == 0 ? BLUE : PACKED, Block.UPDATE_ALL);
					placed.add(at);
				}
			}
			Vec3 c = Vec3.atBottomCenterOf(base);
			// nobody stays inside it
			for (LivingEntity e : near(level, c.add(0, 1, 0), 3.5)) {
				Vec3 d = e.position().subtract(c).multiply(1, 0, 1);
				d = d.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : d.normalize();
				e.teleportTo(c.x + d.x * 3.5, e.getY() + 0.5, c.z + d.z * 3.5);
			}
			if (!placed.isEmpty()) {
				spire = new Spike(placed, Long.MAX_VALUE);
				spikes.add(spire);
			}
			level.playSound(null, c.x, c.y, c.z, Dragons.GLACIUS_SHATTER, SoundSource.HOSTILE, 4.0F, 0.5F);
			level.playSound(null, c.x, c.y, c.z, Dragons.GLACIUS_CRYSTAL, SoundSource.HOSTILE, 3.0F, 0.7F);
			p(level, ICE_BITS, c.add(0, 2, 0), 40, 1.5, 0.3);
			p(level, Dragons.FROST_MIST, c.add(0, 0.5, 0), 6, 2.0, 0.04);
			return new Vec3(c.x, base.getY() + height, c.z);
		}
	}

	private void shatterPillars(ServerLevel level) {
		if (fight() == null || !(fight().kind().layout() instanceof FrostArena arena)) return;
		BlockPos o = fight().origin();
		for (BlockPos pos : arena.pillarBlocks(o)) {
			BlockState st = level.getBlockState(pos);
			if (!(st.is(Blocks.PACKED_ICE) || st.is(Blocks.BLUE_ICE) || st.is(Blocks.SNOW_BLOCK) || st.is(Blocks.SNOW))) continue;
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			if (random.nextInt(4) == 0)
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), true, true, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.4, 0.4, 0.4, 0.3);
		}
		for (FrostArena.Pillar pl : arena.pillars()) {
			Vec3 c = new Vec3(o.getX() + pl.x() + 0.5, o.getY() + 2, o.getZ() + pl.z() + 0.5);
			level.playSound(null, c.x, c.y, c.z, Dragons.GLACIUS_SHATTER, SoundSource.HOSTILE, 4.0F, 0.6F);
			p(level, Dragons.ICE_SHARD, c.add(0, 3, 0), 40, 1.5, 0.4);
			p(level, Dragons.FROST_BLAST, c.add(0, 3, 0), 16, 1.5, 0.2);
			p(level, Dragons.FROST_GLINT, c.add(0, 3, 0), 20, 2.0, 0.08);
			p(level, ParticleTypes.SNOWFLAKE, c.add(0, 3, 0), 40, 2.0, 0.3);
			for (LivingEntity e : near(level, c, pl.radius() + 4)) hit(level, e, dmg(6), 1.0, 0.4, c);
		}
	}

	// --- air attacks ------------------------------------------------------------------------------------------------------

	/** Takes off, flies a straight pass over the target breathing frost onto the ground, lands past it. Phase 2: the frost stays and freezes. */
	private class Glide extends AirMove {
		private static final float PITCH = 55.0F, MOUTH_FWD = 6.5F, MOUTH_UP = 1.8F;
		private Vec3 from, to;
		Glide() { super("glide", GLIDE, 96, 300); }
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
				sound(level, Dragons.GLACIUS_BREATH_CHARGE, 3.0F, 1.0F);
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
					if (t % 8 == 0) sound(level, Dragons.GLACIUS_BREATH, 3.0F, 1.0F);
					if (t % 3 == 0) {
						for (LivingEntity e : near(level, ground.add(0, 1, 0), 3.2)) {
							e.hurtServer(level, damageSources().mobAttack(Glacius.this), dmg(phase() >= 2 ? 4 : 3));
							freeze(e, 40);
						}
					}
					if (t % 6 == 0) patches.add(new Patch(ground, level.getGameTime() + (phase() >= 2 ? 160 : 60)));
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
	 * Sky dive: climbs high over the target, marks a spot under it (the ring follows the target, then locks),
	 * plunges onto it, and is stuck in the ice for two seconds: the moment to hit it.
	 */
	private class Dive extends AirMove {
		private static final int LAUNCH = 8, TOP = 30, LOCK = 44, PLUNGE = 52, IMPACT = 60, STUCK_UNTIL = 100;
		private Vec3 mark;
		private boolean locked;
		Dive() { super("dive", DIVE, 110, 420); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 6 ? 16 : 5; }
		@Override public float turnRate(int t) { return t < LAUNCH ? 6 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			mark = null;
			locked = false;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			double top = floorY() + 18;
			if (t == 2) sound(level, Dragons.GLACIUS_GROWL, 3.0F, 0.8F);
			if (t == LAUNCH) takeoff(level);
			if (t > LAUNCH && t < TOP) {
				Vec3 over = target != null ? position().lerp(target.position(), 0.4) : position();
				flyTo(inArena(new Vec3(over.x, top, over.z), 36), 0.12, 1.0);
				if (t % 8 == 0) sound(level, Dragons.GLACIUS_WINGS, 4.0F, 0.6F);
			}
			if (t == TOP) {
				roar(level, 6.0F);
				radial(level, Dragons.FROST_BLAST, at(2.6, 8.8, 0), 20, 0.7, 0.3);
			}
			if (t >= TOP && t < PLUNGE) {
				if (!locked && target != null) mark = inArena(new Vec3(target.getX(), floorY(), target.getZ()), 36);
				if (t == LOCK) {
					locked = true;
					sound(level, Dragons.GLACIUS_BREATH_CHARGE, 3.0F, 1.4F);
				}
				if (mark != null) {
					flyTo(new Vec3(mark.x, top + Math.sin(t * 0.3) * 0.4, mark.z), 0.08, 0.6);
					turnTo(mark, 8);
					if (t % 2 == 0) {
						ring(level, mark, 6.0, 40, locked ? WARN_LOCKED : WARN);
						ring(level, mark, 3.0, 20, locked ? WARN_LOCKED : WARN);
					}
					if (locked && t % 3 == 0) p(level, Dragons.FROST_GLINT, mark.add(0, 0.4, 0), 4, 2.5, 0.0);
				}
				if (t % 8 == 0) sound(level, Dragons.GLACIUS_WINGS, 3.5F, 0.6F);
			}
			if (t == PLUNGE) {
				sound(level, Dragons.GLACIUS_WINGS, 5.0F, 0.45F);
				sound(level, Dragons.GLACIUS_ROAR, 4.0F, 1.3F);
			}
			if (t >= PLUNGE && t < IMPACT && mark != null) {
				setDeltaMovement(mark.subtract(position()).scale(1.0 / (IMPACT - t)));
				p(level, Dragons.FROST_BLAST, position().add(0, 2.5, 0), 6, 1.2, 0.05);
				p(level, ParticleTypes.SNOWFLAKE, position().add(0, 3, 0), 8, 1.5, 0.1);
			}
			if (t == IMPACT) {
				touchdown(level, 8);
				Vec3 c = position();
				sound(level, Dragons.GLACIUS_SHATTER, 5.0F, 0.6F);
				for (LivingEntity e : near(level, c.add(0, 1, 0), 7)) hit(level, e, dmg(16), 1.6, 0.7, c);
				for (LivingEntity e : near(level, c, 12)) freeze(e, 40);
				long until = level.getGameTime() + 80;
				int n = phase() >= 2 ? 16 : 8;
				for (int i = 0; i < n; i++) {
					double a = i * Mth.TWO_PI / n + random.nextDouble() * 0.2;
					spike(level, c.x + Math.cos(a) * 7.5, c.z + Math.sin(a) * 7.5, phase() >= 2 ? 2 + random.nextInt(3) : 1 + random.nextInt(2), until);
				}
				if (phase() >= 2) patches.add(new Patch(c, level.getGameTime() + 100));
			}
			if (t > IMPACT && t < STUCK_UNTIL && t % 5 == 0) {
				p(level, Dragons.FROST_MIST, position().add(0, 0.4, 0), 2, 2.5, 0.03);
				p(level, Dragons.ICE_SHARD, at(4.5, 0.5, 0), 3, 0.6, 0.15);
			}
			if (t == IMPACT + 12) sound(level, Dragons.GLACIUS_GROWL, 3.0F, 0.7F);
		}
	}

	/** Hovers out of reach and spits frost bolts at the target (phase 2: three at a time), then lands. */
	private class Volley extends AirMove {
		private static final int LAUNCH = 8, SINK = 84, LAND = 100;
		private static final int[] SPITS = { 32, 48, 64 };
		private Vec3 anchor;
		Volley() { super("volley", VOLLEY, 108, 400); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 9 ? 16 : 6; }
		@Override public float turnRate(int t) { return t < LAUNCH || t >= 24 && t < SINK ? 7 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			Vec3 back = target != null ? position().subtract(target.position()).multiply(1, 0, 1) : forward().scale(-1);
			back = back.lengthSqr() < 1.0E-4 ? forward().scale(-1) : back.normalize();
			anchor = inArena(position().add(back.scale(4)), 34);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == LAUNCH) takeoff(level);
			if (t > LAUNCH && t < SINK) {
				flyTo(new Vec3(anchor.x, floorY() + 9 + Math.sin(t * 0.12) * 0.6, anchor.z), t < 24 ? 0.14 : 0.1, 0.8);
				if (t % 12 == 0) sound(level, Dragons.GLACIUS_WINGS, 3.0F, 0.6F);
			}
			for (int s : SPITS) {
				if (t == s - 7) sound(level, Dragons.GLACIUS_BREATH_CHARGE, 2.5F, 1.5F);
				if (t > s - 7 && t < s) {
					// the head rears back (4.3, 8.0) and snaps forward to the spit (6.3, 4.5), measured from the animation
					double k = (t - (s - 7)) / 7.0;
					gather(level, at(4.3 + 2.0 * k, 8.0 - 3.5 * k, 0));
				}
				if (t == s) spit(level, target);
			}
			if (t >= SINK && t < LAND) flyTo(new Vec3(getX(), floorY(), getZ()), 1.0 / Math.max(1, LAND - t), 1.2);
			if (t == LAND) touchdown(level, 3);
		}
		private void spit(ServerLevel level, LivingEntity target) {
			if (target == null) return;
			Vec3 mouth = at(6.3, 4.5, 0);
			sound(level, Dragons.GLACIUS_BREATH, 3.0F, 1.4F);
			sound(level, Dragons.GLACIUS_SHATTER, 1.5F, 1.6F);
			Vec3 aim = new Vec3(target.getX(), floorY(), target.getZ());
			launchBolt(level, mouth, aim, dmg(8));
			if (phase() >= 2) {
				Vec3 side = new Vec3(-(aim.z - mouth.z), 0, aim.x - mouth.x);
				side = side.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : side.normalize();
				launchBolt(level, mouth, inArena(aim.add(side.scale(4.5)), 38), dmg(8));
				launchBolt(level, mouth, inArena(aim.add(side.scale(-4.5)), 38), dmg(8));
			}
		}
	}

	/** Rises a few blocks and beats its wings three times: blizzard gusts that blast players back and freeze them. */
	private class Gust extends AirMove {
		private static final int LAUNCH = 6, SINK = 62, LAND = 74;
		private static final int[] BEATS = { 26, 40, 54 };
		private Vec3 anchor;
		Gust() { super("gust", GUST, 84, 360); }
		@Override protected int airWeight(LivingEntity t, double d) { return d >= 3 && d <= 16 && angleTo(t) < 60 ? 14 : 0; }
		@Override public float turnRate(int t) { return t < LAUNCH || t >= 18 && t < SINK ? 6 : 0; }
		@Override public void start(DragonBoss b, ServerLevel level, LivingEntity target) {
			anchor = inArena(position().add(forward().scale(-3)), 36);
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == LAUNCH) takeoff(level);
			if (t > LAUNCH && t < SINK) flyTo(new Vec3(anchor.x, floorY() + 4.5, anchor.z), 0.15, 0.6);
			for (int beat : BEATS) {
				if (t == beat - 6) sound(level, Dragons.GLACIUS_WINGS, 3.0F, 0.8F);
				if (t == beat) blast(level);
			}
			if (t >= SINK && t < LAND) flyTo(new Vec3(getX(), floorY(), getZ()), 1.0 / Math.max(1, LAND - t), 1.0);
			if (t == LAND) touchdown(level, 3);
		}
		private void blast(ServerLevel level) {
			sound(level, Dragons.GLACIUS_WINGS, 6.0F, 0.42F);
			sound(level, Dragons.GLACIUS_BREATH, 3.5F, 0.55F);
			Vec3 f = forward();
			float yaw = getYRot();
			for (int i = 0; i < 44; i++) {
				float a = (yaw + (random.nextFloat() - 0.5F) * 100.0F) * Mth.DEG_TO_RAD;
				float down = (4 + random.nextFloat() * 16) * Mth.DEG_TO_RAD;
				Vec3 dir = new Vec3(-Mth.sin(a) * Mth.cos(down), -Mth.sin(down), Mth.cos(a) * Mth.cos(down));
				Vec3 from = at(1.5, 1.5 + random.nextDouble() * 2.5, (random.nextDouble() - 0.5) * 10);
				pv(level, i % 2 == 0 ? Dragons.FROST_BLAST : ParticleTypes.SNOWFLAKE, from, dir.scale(1.2 + random.nextDouble() * 0.7));
			}
			for (int i = 0; i < 16; i++) {
				float a = (yaw + (random.nextFloat() - 0.5F) * 110.0F) * Mth.DEG_TO_RAD;
				Vec3 dir = new Vec3(-Mth.sin(a), 0.02, Mth.cos(a));
				pv(level, Dragons.FROST_MIST, new Vec3(getX() + f.x * 3, floorY() + 0.4, getZ() + f.z * 3), dir.scale(0.7 + random.nextDouble() * 0.3));
			}
			p(level, Dragons.ICE_SHARD, at(3, 1, 0), 20, 2.0, 0.4);
			for (LivingEntity e : candidates(level)) {
				double d = horizontalDistance(e);
				if (d > 18 || angleTo(e) > 60) continue;
				hit(level, e, dmg(3), 1.7 * (1.0 - d / 24.0), 0.35, position());
				freeze(e, phase() >= 2 ? 70 : 35);
			}
		}
	}

	/** Phase 2: curls up, frost gathers (warning ring), then a huge freezing burst. Long opening afterwards. */
	private class Nova extends Move {
		Nova() { super("nova", NOVA, 100, 500); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) {
			for (LivingEntity e : candidates((ServerLevel) level())) if (horizontalDistance(e) < 10) return 18;
			return 0;
		}
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			Vec3 c = position();
			if (t == 0 || t == 20 || t == 40) sound(level, Dragons.GLACIUS_NOVA_CHARGE, 4.0F, 0.6F + t * 0.01F);
			if (t < 56) {
				if (t % 4 == 0) ring(level, c, 12, 48, WARN);
				// frost pulled in from all around
				for (int i = 0; i < 4; i++) {
					double a = random.nextDouble() * Math.PI * 2, r = 6 + random.nextDouble() * 6;
					Vec3 from = new Vec3(c.x + Math.cos(a) * r, c.y + 1 + random.nextDouble() * 3, c.z + Math.sin(a) * r);
					pv(level, i % 2 == 0 ? Dragons.FROST_GLINT : Dragons.FROST_MIST, from, new Vec3(-Math.cos(a), 0, -Math.sin(a)).scale(0.35));
				}
				if (t > 30) p(level, Dragons.FROST_BLAST, c.add(0, 2, 0), 2, 1.5, 0.02);
			}
			if (t == 58) {
				sound(level, Dragons.GLACIUS_NOVA, 8.0F, 0.7F);
				sound(level, Dragons.GLACIUS_SHATTER, 6.0F, 0.5F);
				radial(level, Dragons.FROST_BLAST, c.add(0, 1.2, 0), 56, 1.3, 0.0);
				radial(level, Dragons.FROST_BLAST, c.add(0, 2.8, 0), 40, 1.2, 0.05);
				radial(level, Dragons.FROST_MIST, c.add(0, 0.4, 0), 32, 0.75, 0.0);
				radial(level, Dragons.ICE_SHARD, c.add(0, 1.5, 0), 40, 1.1, 0.2);
				p(level, Dragons.FROST_GLINT, c.add(0, 2, 0), 60, 6.0, 0.1);
				p(level, Dragons.ICE_SHARD, c.add(0, 1, 0), 50, 3.0, 0.45);
				p(level, FLASH, c.add(0, 2, 0), 1, 0, 0);
				for (LivingEntity e : near(level, c.add(0, 1, 0), 12.5)) {
					hit(level, e, dmg(20), 2.2, 0.8, c);
					freeze(e, 100);
				}
			}
		}
	}

	/** Phase 2: roars at the sky; icicles fall on marked spots, mostly around players. */
	private class Hail extends Move {
		Hail() { super("hail", HAIL, 90, 400); }
		@Override public int weight(DragonBoss b, LivingEntity t, double d) { return 15; }
		@Override public void tick(DragonBoss b, ServerLevel level, LivingEntity target, int t) {
			if (t == 6) {
				roar(level, 6.0F);
				Vec3 head = at(1.7, 9.2, 0);
				for (int i = 0; i < 16; i++) pv(level, Dragons.FROST_BLAST, head, new Vec3(random.nextGaussian() * 0.2, 1, random.nextGaussian() * 0.2).scale(1.0 + random.nextDouble() * 0.5));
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
				icicles.add(new Icicle(at, level.getGameTime() + 26));
			}
		}
	}

	// --- death ------------------------------------------------------------------------------------------------------

	@Override
	protected void onDeathStart(ServerLevel level) {
		roar(level, 8.0F);
	}

	@Override
	protected void onDeathTick(ServerLevel level, int t) {
		if (t % 4 == 0) {
			Vec3 at = at(random.nextDouble() * 8 - 4, 1 + random.nextDouble() * 3, random.nextDouble() * 4 - 2);
			p(level, ICE_BITS, at, 10, 0.6, 0.1);
			p(level, Dragons.ICE_SHARD, at, 6, 0.4, 0.2);
			p(level, Dragons.FROST_GLINT, at, 4, 1.0, 0.03);
		}
		if (t % 10 == 0) sound(level, Dragons.GLACIUS_SHATTER, 3.0F, 0.6F + t * 0.005F);
		if (t == DEATH_TICKS - 5) {
			Vec3 c = position().add(0, 2, 0);
			radial(level, Dragons.FROST_BLAST, c, 48, 1.0, 0.1);
			radial(level, Dragons.FROST_MIST, position().add(0, 0.5, 0), 24, 0.6, 0.0);
			p(level, ParticleTypes.SNOWFLAKE, c, 300, 3.0, 0.4);
			p(level, ICE_BITS, c, 200, 3.0, 0.4);
			p(level, Dragons.ICE_SHARD, c, 80, 2.0, 0.4);
			p(level, Dragons.FROST_GLINT, c, 60, 4.0, 0.08);
			p(level, FLASH, c, 1, 0, 0);
			sound(level, Dragons.GLACIUS_NOVA, 6.0F, 0.9F);
		}
	}
}
