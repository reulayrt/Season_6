package net.season6.dragons.boss;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.arena.ArenaRules;
import net.season6.dragons.arena.Fight;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Shared boss machinery: sleeps until its fight seals, then runs one {@link Move} at a time with a recovery gap
 * between them, turning and walking toward its target on its own (no vanilla goals or pathfinding: the arenas are open).
 * Damage taken is divided by the fight's scale (1 + {@link #SCALE_PER_PLAYER} per extra player, up to {@link Fight#MAX_SCALE} players), so health stays
 * under the attribute cap. Phase 1 can't take it below half health: at half it plays its phase change and goes on in
 * phase 2. Dies over {@link #DEATH_TICKS}.
 * <p>
 * Potion effects work on it for at most {@link #EFFECT_CAP} ticks (Levitation never): Slowness slows its walking,
 * flying, turning and the gaps between its moves, Weakness weakens its attacks; instant effects (Harming) are vanilla.
 * A long flight can be queued as segments ({@link #flight}), each its own move and animation, played back to back.
 * Its pitch ({@code xRot}) turns the whole drawn body nose-down around {@link #PIVOT_UP} (clinging to a wall).
 */
public abstract class DragonBoss extends Monster {
	/**
	 * Client animation: action id in the low 8 bits, a counter in the next 8 (same move twice in a row restarts it),
	 * above that how many ticks into the animation it starts (a move can reuse part of another's animation).
	 */
	public static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(DragonBoss.class, EntityDataSerializers.INT);
	/** 0 asleep, 1, 2. */
	public static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(DragonBoss.class, EntityDataSerializers.INT);
	public static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(DragonBoss.class, EntityDataSerializers.BOOLEAN);
	/**
	 * Breath weapon, drawn by clients: mouth position (forward, up) and pitch in degrees below the dragon's facing;
	 * forward 0 = not breathing. The server only syncs this; each client spawns the stream itself.
	 */
	public static final EntityDataAccessor<Vector3fc> BREATH = SynchedEntityData.defineId(DragonBoss.class, EntityDataSerializers.VECTOR3);

	public static final int ACTION_NONE = 0, ACTION_DEATH = 63;
	public static final float SCALE_PER_PLAYER = 0.7F;
	public static final int DEATH_TICKS = 110;
	/** Ticks after an air attack before the next one may start (phase 1 / phase 2). */
	public static final int AIR_GAP = 160, AIR_GAP_2 = 120;
	/** Longest any effect lasts on a boss (10 s). */
	public static final int EFFECT_CAP = 200;
	/** Height of the body's turning point (blocks above the feet) when it pitches (clinging head-down to a wall). */
	public static final double PIVOT_UP = 2.75;

	// client
	public final AnimationState actionAnim = new AnimationState();
	public int clientAction;
	/** Client: the tick ({@code tickCount}) the current action's animation started at (its tick 0). */
	public int actionStart;
	/** Client: ticks the breath stream has been on (0 = off); the drawn jet grows out of the mouth over the first few. */
	public int breathTicks;
	/** Client: roll into turns while flying (degrees, smoothed), last tick's value. */
	public float bank, bankO;

	protected Fight fight;
	protected boolean standalone;
	protected float damageScale = 1.0F;
	protected Move current;
	protected int moveTick;
	protected int recover = 40;
	private LivingEntity target;
	private int retarget;
	private int actionSeq;
	private boolean phaseChangePending, bypassFloor;
	private Vec3 home;
	protected int airReadyAt;
	private final List<Move> picks = new ArrayList<>();
	/** Segments of a long flight still to come (played back to back, no recovery gap, no landing in between). */
	protected final Deque<Move> flight = new ArrayDeque<>();

	protected DragonBoss(EntityType<? extends DragonBoss> type, Level level) {
		super(type, level);
		this.moveControl = new MoveControl(this) {
			@Override
			public void tick() {}
		};
		this.lookControl = new LookControl(this) {
			@Override
			public void tick() {}
		};
		this.xpReward = 500;
		setPersistenceRequired();
	}

	public static AttributeSupplier.Builder bossAttributes() {
		return Monster.createMonsterAttributes()
				.add(Attributes.MAX_HEALTH, 1000.0)
				.add(Attributes.ARMOR, 10.0)
				.add(Attributes.ARMOR_TOUGHNESS, 4.0)
				.add(Attributes.ATTACK_DAMAGE, 10.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
				.add(Attributes.MOVEMENT_SPEED, 0.3)
				.add(Attributes.FOLLOW_RANGE, 96.0)
				.add(Attributes.STEP_HEIGHT, 1.6);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		super.defineSynchedData(b);
		b.define(ACTION, ACTION_NONE);
		b.define(PHASE, 0);
		b.define(FLYING, false);
		b.define(BREATH, new Vector3f());
	}

	@Override
	protected BodyRotationControl createBodyControl() {
		DragonBoss self = this;
		return new BodyRotationControl(this) {
			@Override
			public void clientTick() {
				self.yBodyRot = self.getYRot();
			}
		};
	}

	// --- moves (per boss) ---------------------------------------------------------------------------------

	protected abstract Move wakeMove();

	protected abstract Move phaseChangeMove();

	protected abstract List<Move> moves(int phase);

	/** Moves that aren't picked at random (flight segments), still playable by {@code /dragons act}. */
	protected List<Move> extraMoves() {
		return List.of();
	}

	/** A move that must start now instead of a random pick (checked when a gap ends), or null. */
	protected Move scheduled(ServerLevel level, LivingEntity target) {
		return null;
	}

	/** {@code /dragons act} just started m. */
	protected void forced(ServerLevel level, Move m) {}

	/** Damage multiplier by phase. */
	protected float damageMult() {
		return phase() >= 2 ? 1.15F : 1.0F;
	}

	/**
	 * How many times its 1000 health it really has: damage taken is divided by this too (the health attribute is
	 * capped at 1024), so the boss bar and the half-health phase change stay as they are.
	 */
	protected float healthMult() {
		return 1.0F;
	}

	/** Gap between moves. */
	protected int recoverTicks() {
		return phase() >= 2 ? 10 + random.nextInt(14) : 22 + random.nextInt(22);
	}

	/** Where it walks between moves: straight at its target (the Ascendant goes round its pillars, 1.22.0). */
	protected Vec3 approachPoint(ServerLevel level, LivingEntity target) {
		return target.position();
	}

	/** Whether it walks on between moves (toward {@link #approachPoint}). */
	protected boolean wantsWalk(LivingEntity target, double dist, Vec3 goal) {
		return dist > approachRange();
	}

	/** Ticks after an air attack before the next one may start. */
	protected int airGap() {
		return phase() >= 2 ? AIR_GAP_2 : AIR_GAP;
	}

	/** Distance the dragon walks up to before it stops and attacks. */
	protected double approachRange() {
		return 7.0;
	}

	protected float turnSpeed() {
		return phase() >= 2 ? 7.0F : 5.0F;
	}

	// --- fight hooks ----------------------------------------------------------------------------------------

	public void bind(Fight fight) {
		this.fight = fight;
		entityData.set(PHASE, 0);
	}

	/** Test mode (command): fights nearby survival players without an arena. */
	public void standalone(int players) {
		this.standalone = true;
		wake(players);
	}

	/** Spawn egg or {@code /summon} (without NBT): a test boss like {@code /dragons summon}. Fights create theirs directly. */
	@Override
	public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor level,
			net.minecraft.world.DifficultyInstance difficulty, net.minecraft.world.entity.EntitySpawnReason reason, net.minecraft.world.entity.SpawnGroupData data) {
		data = super.finalizeSpawn(level, difficulty, reason, data);
		if (fight == null && !standalone) standalone(1);
		return data;
	}

	public void wake(int players) {
		home = position();
		airReadyAt = tickCount + 200; // a little ground fight first
		damageScale = 1.0F + SCALE_PER_PLAYER * (Mth.clamp(players, 1, Fight.MAX_SCALE) - 1);
		entityData.set(PHASE, 1);
		if (level() instanceof ServerLevel sl) play(sl, wakeMove(), null);
	}

	public int phase() {
		return entityData.get(PHASE);
	}

	public boolean isFlying() {
		return entityData.get(FLYING);
	}

	public void setFlying(boolean fly) {
		entityData.set(FLYING, fly);
		setNoGravity(fly);
	}

	/** Starts (or aims) the breath stream: mouth at (forward, up) from the dragon, pitched {@code pitch} degrees down. */
	public void breath(float forward, float up, float pitch) {
		entityData.set(BREATH, new Vector3f(forward, up, pitch));
	}

	public void stopBreath() {
		if (entityData.get(BREATH).x() != 0.0F) entityData.set(BREATH, new Vector3f());
	}

	public Vector3fc breathState() {
		return entityData.get(BREATH);
	}

	/** Moves call this when the phase change has visibly happened (blizzard, music). */
	public void enterPhase(int phase) {
		entityData.set(PHASE, phase);
		if (fight != null) fight.onPhase(phase);
	}

	public Fight fight() {
		return fight;
	}

	// --- AI -------------------------------------------------------------------------------------------------

	protected void play(ServerLevel level, Move m, LivingEntity target) {
		stopBreath();
		noPhysics = false; // scripted flights switch it on for themselves
		current = m;
		moveTick = 0;
		animate(m.action, m.animOffset());
		m.start(this, level, target);
	}

	/** Shows animation {@code action} on clients, starting {@code offset} ticks into it. */
	public void animate(int action, int offset) {
		actionSeq++;
		entityData.set(ACTION, action & 0xFF | (actionSeq & 0xFF) << 8 | Mth.clamp(offset, 0, 0x7FFF) << 16);
	}

	private void finish(ServerLevel level) {
		Move m = current;
		current = null;
		m.end(this, level);
		stopBreath();
		m.readyAt = tickCount + m.cooldown;
		Move next = flight.poll();
		if (next != null && !isDeadOrDying()) {
			play(level, next, pickTarget(level));
			return;
		}
		animate(ACTION_NONE, 0);
		recover = (int) (recoverTicks() / slow());
	}

	/** The hurt cry: at most one every {@link #HURT_CRY_GAP} + 0-{@link #HURT_CRY_JITTER} ticks, however fast the hits come. */
	public static final int HURT_CRY_GAP = 80, HURT_CRY_JITTER = 40;
	private int nextHurtCry;

	/**
	 * Vanilla cries out on every hit that gets past the half-second hurt cooldown, so a group (or one fast sword) kept a dragon
	 * crying out twice a second; the hits still sound (the players' own attack sounds), the dragon only now and then.
	 */
	@Override
	protected void playHurtSound(DamageSource src) {
		if (tickCount < nextHurtCry) return;
		nextHurtCry = tickCount + HURT_CRY_GAP + random.nextInt(HURT_CRY_JITTER);
		super.playHurtSound(src);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		if (fight == null && !standalone) {
			discard(); // left over from before a restart: fights aren't saved
			return;
		}
		setZza(0.0F);
		setXxa(0.0F);
		if (phase() == 0) return;
		if (tickCount % 2 == 0) smashBuilds(level);

		LivingEntity tgt = pickTarget(level);
		if (phaseChangePending && (current == null || !current.invulnerable())) {
			phaseChangePending = false;
			flight.clear();
			if (current != null) current.end(this, level);
			play(level, phaseChangeMove(), tgt);
		}
		if (current != null) {
			float tr = current.turnRate(moveTick) * (float) slow();
			if (tr > 0 && tgt != null) turnTo(tgt.position(), tr);
			current.tick(this, level, tgt, moveTick);
			if (current != null && ++moveTick >= current.length) finish(level);
			return;
		}
		if (isFlying()) setFlying(false);
		noPhysics = false;
		if (getXRot() != 0.0F) setXRot(0.0F);
		if (tgt == null) return;

		double dist = horizontalDistance(tgt);
		Vec3 goal = approachPoint(level, tgt);
		turnTo(goal, turnSpeed() * (float) slow());
		float off = Math.abs(Mth.wrapDegrees(yawTo(goal) - getYRot()));
		if (wantsWalk(tgt, dist, goal) && off < 50) walk(phase() >= 2 ? 1.25F : 1.0F);
		if (--recover <= 0) {
			Move m = scheduled(level, tgt);
			if (m == null) m = pick(level, tgt, dist);
			if (m != null) play(level, m, tgt);
			else recover = 6;
		}
	}

	private Move pick(ServerLevel level, LivingEntity tgt, double dist) {
		picks.clear();
		int total = 0;
		List<Move> list = moves(phase());
		int[] w = new int[list.size()];
		for (int i = 0; i < list.size(); i++) {
			Move m = list.get(i);
			if (m.readyAt > tickCount) continue;
			w[i] = Math.max(0, m.weight(this, tgt, dist));
			total += w[i];
		}
		if (total <= 0) return null;
		int r = random.nextInt(total);
		for (int i = 0; i < list.size(); i++) {
			r -= w[i];
			if (w[i] > 0 && r < 0) return list.get(i);
		}
		return null;
	}

	private List<Move> allMoves() {
		List<Move> all = new ArrayList<>(moves(1));
		for (Move m : moves(2)) if (!all.contains(m)) all.add(m);
		all.add(phaseChangeMove());
		for (Move m : extraMoves()) if (!all.contains(m)) all.add(m);
		return all;
	}

	public List<String> moveNames() {
		List<String> out = new ArrayList<>();
		for (Move m : allMoves()) if (!out.contains(m.name)) out.add(m.name);
		return out;
	}

	/** Ops / testing ({@code /dragons act}): plays the named move now, from either phase's list. */
	public boolean force(String name) {
		if (!(level() instanceof ServerLevel sl) || phase() == 0 || isDeadOrDying()) return false;
		for (Move m : allMoves()) {
			if (!m.name.equals(name)) continue;
			flight.clear();
			if (current != null) current.end(this, sl);
			play(sl, m, pickTarget(sl));
			forced(sl, m);
			return true;
		}
		return false;
	}

	/** Players that may be attacked: the fight's standing players, or (test mode) nearby survival players. */
	public List<? extends LivingEntity> candidates(ServerLevel level) {
		if (fight != null) return fight.standing();
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : level.players())
			if (!p.isCreative() && !p.isSpectator() && p.isAlive() && p.distanceToSqr(this) < 64 * 64) out.add(p);
		return out;
	}

	/** What its attacks hurt: the players it may attack ({@link #candidates}), plus anything else in the fight (the Ascendant's trial mobs). */
	public List<? extends LivingEntity> victims(ServerLevel level) {
		return candidates(level);
	}

	private LivingEntity pickTarget(ServerLevel level) {
		List<? extends LivingEntity> c = candidates(level);
		if (c.isEmpty()) {
			target = null;
			return null;
		}
		if (target != null && c.contains(target) && --retarget > 0) return target;
		LivingEntity best = null;
		LivingEntity attacker = getLastHurtByMob();
		if (attacker != null && c.contains(attacker) && random.nextFloat() < 0.35F) best = attacker;
		else if (random.nextFloat() < 0.3F) best = c.get(random.nextInt(c.size()));
		else {
			double bd = Double.MAX_VALUE;
			for (LivingEntity e : c) {
				double d = e.distanceToSqr(this);
				if (d < bd) {
					bd = d;
					best = e;
				}
			}
		}
		target = best;
		retarget = 120 + random.nextInt(120);
		return target;
	}

	public LivingEntity currentTarget() {
		return target;
	}

	// --- movement helpers -------------------------------------------------------------------------------------

	public float yawTo(Vec3 p) {
		return (float) (Mth.atan2(p.z - getZ(), p.x - getX()) * Mth.RAD_TO_DEG) - 90.0F;
	}

	public void turnTo(Vec3 p, float maxDeg) {
		float yaw = Mth.approachDegrees(getYRot(), yawTo(p), maxDeg);
		setYRot(yaw);
		yBodyRot = yaw;
		yHeadRot = yaw;
	}

	public void walk(float mult) {
		setSpeed((float) getAttributeValue(Attributes.MOVEMENT_SPEED) * mult);
		setZza(1.0F);
	}

	public double horizontalDistance(Entity e) {
		double dx = e.getX() - getX(), dz = e.getZ() - getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	public Vec3 forward() {
		float r = getYRot() * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(r), 0, Mth.cos(r));
	}

	/** Point relative to the dragon: forward, up, right (from its point of view). */
	public Vec3 at(double fwd, double up, double right) {
		Vec3 f = forward();
		return new Vec3(getX() + f.x * fwd - f.z * right, getY() + up, getZ() + f.z * fwd + f.x * right);
	}

	/**
	 * A point on the body given as when standing (forward, up, right), turned with the body's pitch around
	 * {@link #PIVOT_UP} like the renderer does (clinging nose-down to a wall). Same as {@link #at} when level.
	 */
	public Vec3 body(double fwd, double up, double right) {
		float pitch = getXRot();
		if (pitch == 0.0F) return at(fwd, up, right);
		double r = pitch * Mth.DEG_TO_RAD, c = Math.cos(r), s = Math.sin(r), u = up - PIVOT_UP;
		return at(fwd * c + u * s, PIVOT_UP + u * c - fwd * s, right);
	}

	/** Pitched nose-down onto a wall (more than halfway). */
	public boolean clinging() {
		return getXRot() > 45.0F;
	}

	/** Clinging, the hitbox covers the hanging body (head to tail) instead of a standing dragon's. */
	@Override
	protected AABB makeBoundingBox(Vec3 pos) {
		AABB box = super.makeBoundingBox(pos);
		return clinging() ? new AABB(box.minX, pos.y - 5.0, box.minZ, box.maxX, pos.y + 12.0, box.maxZ) : box;
	}

	/** Degrees between the dragon's facing and the direction to e (0 = straight ahead). */
	public float angleTo(Entity e) {
		return Math.abs(Mth.wrapDegrees(yawTo(e.position()) - getYRot()));
	}

	// --- effect helpers ---------------------------------------------------------------------------------------

	/** Hits e (scaled by difficulty like any mob attack), pushing it away from {@code from}. */
	public void hit(ServerLevel level, LivingEntity e, float damage, double push, double lift, Vec3 from) {
		e.hurtServer(level, attackSource(level, e), damage);
		if (push > 0 || lift > 0) {
			Vec3 d = new Vec3(e.getX() - from.x, 0, e.getZ() - from.z);
			d = d.lengthSqr() < 1.0E-4 ? forward() : d.normalize();
			fling(e, d.x * push, lift, d.z * push);
		}
	}

	/** The damage source of its physical hits on {@code e}: a mob attack (the Ascendant's trial mobs get one without it as the attacker, so they don't turn on it). */
	protected DamageSource attackSource(ServerLevel level, LivingEntity e) {
		return damageSources().mobAttack(this);
	}

	/**
	 * Knocks e by (vx, vy, vz) like vanilla knockback: half of its old sideways motion is kept and an upward push sets the
	 * upward speed instead of adding to it. A player's motion on the server is only decayed by 2% a tick (the client moves
	 * players), so adding pushes stacked hits landing close together into launches of 15 blocks and more.
	 */
	/**
	 * Sends e's new motion at once. A player's own server tick runs between the boss's tick and the motion packet and
	 * damps it (in lava by half: an eruption only lifted a player in a crack 1.5 blocks), so a player gets it now and no
	 * second, damped copy at the end of the tick; mobs move on the server and are just marked.
	 */
	public static void throwNow(LivingEntity e) {
		if (e instanceof ServerPlayer p) {
			p.connection.send(new ClientboundSetEntityMotionPacket(p));
			p.hurtMarked = false;
		} else {
			e.hurtMarked = true;
		}
	}

	public static void fling(LivingEntity e, double vx, double vy, double vz) {
		Vec3 d = e.getDeltaMovement();
		e.setDeltaMovement(d.x * 0.5 + vx, vy > 0 ? vy : d.y, d.z * 0.5 + vz);
		e.hurtMarked = true;
	}

	public List<LivingEntity> near(ServerLevel level, Vec3 c, double r) {
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : victims(level))
			if (e.position().add(0, e.getBbHeight() / 2, 0).distanceToSqr(c) <= r * r) out.add(e);
		return out;
	}

	/** Players inside a cone from {@code origin} along {@code dir}. */
	public List<LivingEntity> inCone(ServerLevel level, Vec3 origin, Vec3 dir, double len, double halfAngleDeg) {
		List<LivingEntity> out = new ArrayList<>();
		Vec3 nd = dir.normalize();
		double cos = Math.cos(halfAngleDeg * Mth.DEG_TO_RAD);
		for (LivingEntity e : victims(level)) {
			Vec3 to = e.position().add(0, e.getBbHeight() / 2, 0).subtract(origin);
			double l = to.length();
			if (l > len || l < 1.0E-3) {
				if (l < 1.5) out.add(e);
				continue;
			}
			if (to.dot(nd) / l >= cos) out.add(e);
		}
		return out;
	}

	public void p(ServerLevel level, ParticleOptions p, Vec3 at, int count, double spread, double speed) {
		level.sendParticles(p, true, true, at.x, at.y, at.z, count, spread, spread, spread, speed);
	}

	/** One particle with an exact velocity. */
	public void pv(ServerLevel level, ParticleOptions p, Vec3 at, Vec3 v) {
		double s = v.length();
		if (s < 1.0E-6) {
			p(level, p, at, 1, 0, 0);
			return;
		}
		level.sendParticles(p, true, true, at.x, at.y, at.z, 0, v.x / s, v.y / s, v.z / s, s);
	}

	/** A ring of still particles just above the ground (telegraph marks). */
	public void ring(ServerLevel level, Vec3 c, double r, int points, ParticleOptions mark) {
		for (int i = 0; i < points; i++) {
			double a = i * Math.PI * 2 / points;
			level.sendParticles(mark, true, true, c.x + Math.cos(a) * r, c.y + 0.25, c.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
		}
	}

	/** Particles thrown out in every direction from c at height c.y. */
	public void radial(ServerLevel level, ParticleOptions p, Vec3 c, int n, double speed, double lift) {
		for (int i = 0; i < n; i++) {
			double a = i * Mth.TWO_PI / n + random.nextDouble() * 0.1;
			pv(level, p, c, new Vec3(Math.cos(a), lift, Math.sin(a)).scale(speed));
		}
	}

	/** Client: one particle. */
	protected void add(ParticleOptions p, Vec3 at, Vec3 v) {
		level().addParticle(p, true, true, at.x, at.y, at.z, v.x, v.y, v.z);
	}

	protected Vec3 jitter(double h, double v) {
		return new Vec3(random.nextGaussian() * h, random.nextGaussian() * v, random.nextGaussian() * h);
	}

	// --- arena helpers ------------------------------------------------------------------------------------------

	/** Centre of the arena floor (test bosses: where they woke). */
	protected Vec3 home() {
		if (fight != null) return Vec3.atBottomCenterOf(fight.origin());
		return home != null ? home : position();
	}

	protected double floorY() {
		return fight != null ? fight.origin().getY() : home().y;
	}

	/** Phase 2 hits harder; Weakness takes 20% off per level (at most 60%). */
	protected float dmg(float base) {
		MobEffectInstance weak = getEffect(MobEffects.WEAKNESS);
		float w = weak == null ? 1.0F : Math.max(0.4F, 1.0F - 0.2F * (weak.getAmplifier() + 1));
		return base * damageMult() * w;
	}

	/**
	 * Blocks players built in an arena ({@link ArenaRules#isBuilt}) that it walks, lands or crashes into are smashed (no
	 * drops), so forts can't trap it or wall it off. Its feet's layer down is left alone (filled cracks stay filled).
	 */
	private void smashBuilds(ServerLevel level) {
		if (!DragonKind.isArena(level)) return;
		AABB box = getBoundingBox().inflate(0.5, 0.0, 0.5);
		int smashed = 0;
		for (BlockPos p : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY + 0.01), Mth.floor(box.minZ),
				Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
			BlockState s = level.getBlockState(p);
			if (s.isAir() || !ArenaRules.isBuilt(level, p, s)) continue;
			level.destroyBlock(p, false, this);
			if (++smashed >= 32) break;
		}
		if (smashed > 0) level.playSound(null, getX(), getY(), getZ(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 2.0F, 0.6F);
	}

	/** 1, or less under Slowness: movement speed against its base value (never below 0.35, Speed doesn't help). */
	public double slow() {
		double base = getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
		return base <= 0 ? 1.0 : Mth.clamp(getAttributeValue(Attributes.MOVEMENT_SPEED) / base, 0.35, 1.0);
	}

	/** Keeps a point within {@code maxR} blocks (horizontally) of the arena centre. */
	protected Vec3 inArena(Vec3 p, double maxR) {
		Vec3 c = home();
		double dx = p.x - c.x, dz = p.z - c.z, d = Math.sqrt(dx * dx + dz * dz);
		if (d <= maxR) return p;
		return new Vec3(c.x + dx / d * maxR, p.y, c.z + dz / d * maxR);
	}

	/** Moves toward goal by a fraction of the way each tick, at most {@code max} blocks a tick. */
	protected void flyTo(Vec3 goal, double rate, double max) {
		Vec3 d = goal.subtract(position()).scale(rate);
		max *= slow();
		if (d.length() > max) d = d.normalize().scale(max);
		setDeltaMovement(d);
	}

	/**
	 * An attack that leaves the ground. Air attacks share a gap ({@link #AIR_GAP}, phase 2 {@link #AIR_GAP_2}) so the
	 * fight stays mostly on the ground; none in the first 10 s; each one ends on the ground.
	 */
	protected abstract class AirMove extends Move {
		protected AirMove(String name, int action, int length, int cooldown) { super(name, action, length, cooldown); }
		@Override public final int weight(DragonBoss b, LivingEntity t, double d) {
			if (tickCount < airReadyAt) return 0;
			int w = airWeight(t, d);
			return phase() >= 2 ? w * 5 / 4 : w;
		}
		protected abstract int airWeight(LivingEntity t, double d);
		@Override public void end(DragonBoss b, ServerLevel level) {
			setFlying(false);
			stopBreath();
			airReadyAt = tickCount + airGap();
		}
	}

	public void sound(ServerLevel level, SoundEvent s, float volume, float pitch) {
		level.playSound(null, getX(), getY() + 2, getZ(), s, SoundSource.HOSTILE, volume, pitch);
	}

	public void freeze(LivingEntity e, int ticks) {
		e.setTicksFrozen(Math.max(e.getTicksFrozen(), e.getTicksRequiredToFreeze() + ticks));
		e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 1, false, true));
	}

	// --- damage, phases, death ----------------------------------------------------------------------------------

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource src, float amount) {
		boolean kill = src.is(DamageTypes.GENERIC_KILL);
		if (!kill) {
			if (phase() == 0 || current != null && current.invulnerable() || phaseChangePending) return false;
			// no free damage from the arena: falls (dives, landings), her own attacks, drowning, a head clipped into a pillar
			if (src.is(DamageTypes.FALL) || src.is(DamageTypes.DROWN) || src.is(DamageTypes.IN_WALL) || src.is(DamageTypes.CRAMMING)
					|| src.getEntity() == this) return false;
			amount /= damageScale * healthMult();
		}
		bypassFloor = kill;
		try {
			return super.hurtServer(level, src, amount);
		} finally {
			bypassFloor = false;
		}
	}

	@Override
	public void setHealth(float health) {
		if (!bypassFloor && level() != null && !level().isClientSide() && phase() == 1 && entityData != null) {
			float floor = getMaxHealth() * 0.5F;
			if (health <= floor) {
				health = floor;
				phaseChangePending = true;
			}
		}
		super.setHealth(health);
	}

	@Override
	protected void tickDeath() {
		deathTime++;
		if (level() instanceof ServerLevel sl) {
			if (deathTime == 1) {
				animate(ACTION_DEATH, 0);
				flight.clear();
				setFlying(false);
				noPhysics = false;
				setXRot(0.0F);
				stopBreath();
				onDeathStart(sl);
			}
			onDeathTick(sl, deathTime);
			if (deathTime >= DEATH_TICKS) remove(RemovalReason.KILLED);
		}
	}

	protected void onDeathStart(ServerLevel level) {}

	protected void onDeathTick(ServerLevel level, int t) {}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) {
			breathTicks = breathState().x() > 0.0F ? breathTicks + 1 : 0;
			bankO = bank;
			float want = isFlying() && !clinging() && !isDeadOrDying() ? Mth.clamp(Mth.wrapDegrees(yBodyRot - yBodyRotO) * 9.0F, -34.0F, 34.0F) : 0.0F;
			bank += (want - bank) * 0.12F;
		}
	}

	/** Client: ticks into the current action's animation. */
	public int actionTicks() {
		return tickCount - actionStart;
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (key == ACTION && level().isClientSide()) {
			int v = entityData.get(ACTION);
			clientAction = v & 0xFF;
			actionAnim.stop();
			actionStart = tickCount - (v >>> 16 & 0x7FFF);
			if (clientAction != ACTION_NONE) actionAnim.start(actionStart);
		}
	}

	// --- vanilla behaviour off ------------------------------------------------------------------------------------

	@Override
	public boolean removeWhenFarAway(double dist) {
		return false;
	}

	@Override
	public void checkDespawn() {}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean canBeLeashed() {
		return false;
	}

	@Override
	public boolean canUsePortal(boolean force) {
		return false;
	}

	@Override
	public boolean canFreeze() {
		return false;
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float mult, DamageSource src) {
		return false;
	}

	/** Levitation would break its flight; every other effect works, for at most {@link #EFFECT_CAP} ticks. */
	@Override
	public boolean canBeAffected(MobEffectInstance e) {
		return !e.is(MobEffects.LEVITATION) && super.canBeAffected(e);
	}

	@Override
	public boolean addEffect(MobEffectInstance e, Entity source) {
		boolean added = super.addEffect(capped(e), source);
		// another mod may add the potion's time to what is left (Season 6's potion_time): cap the sum too
		MobEffectInstance now = getEffect(e.getEffect());
		if (now != null && (now.isInfiniteDuration() || now.getDuration() > EFFECT_CAP)) {
			removeEffect(e.getEffect());
			super.addEffect(capped(now), source);
		}
		return added;
	}

	@Override
	public void forceAddEffect(MobEffectInstance e, Entity source) {
		super.forceAddEffect(capped(e), source);
	}

	private static MobEffectInstance capped(MobEffectInstance e) {
		if (!e.isInfiniteDuration() && e.getDuration() <= EFFECT_CAP) return e;
		return new MobEffectInstance(e.getEffect(), EFFECT_CAP, e.getAmplifier(), e.isAmbient(), e.isVisible(), e.showIcon());
	}

	@Override
	public boolean shouldShowName() {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putBoolean("standalone", standalone);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		standalone = in.getBooleanOr("standalone", false);
		if (standalone) wake(1);
	}
}
