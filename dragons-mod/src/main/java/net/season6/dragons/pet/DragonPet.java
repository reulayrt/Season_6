package net.season6.dragons.pet;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.serialization.Codec;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;

/**
 * A hatched dragon: bonded to the player who placed its egg, follows them like a dog (walking near them, flying after
 * them when they fly, glide or climb away, teleporting when left far behind), sits when told, fights what its owner
 * fights or what hurts them, and uses the moves it has learned ({@link PetMoves}). It levels up from what it helps kill
 * ({@link #addXp}); each level is a skill point for its tree ({@link PetSkills}), opened with sneak + right-click.
 * Stats come from its {@link Genes}, its level and its tree ({@link #refreshStats}). Two tamed dragons fed a golden
 * apple each lay an egg ({@link #spawnChildFromBreeding}).
 */
public class DragonPet extends TamableAnimal {
	public static final int MAX_LEVEL = 30;
	/** Ticks a parent waits after laying an egg before it can breed again (20 min). */
	public static final int BREED_COOLDOWN = 24000;
	/** Hurt cries: at most one every this many ticks (+ up to {@link #HURT_CRY_JITTER}). */
	private static final int HURT_CRY_GAP = 40, HURT_CRY_JITTER = 30;
	/** Second Wind: how long before it can save the dragon again (5 min). */
	private static final int SECOND_WIND_COOLDOWN = 6000;

	private static final EntityDataAccessor<Integer> DATA_PRIMARY = SynchedEntityData.defineId(DragonPet.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_SECONDARY = SynchedEntityData.defineId(DragonPet.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_HORN = SynchedEntityData.defineId(DragonPet.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_EYES = SynchedEntityData.defineId(DragonPet.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_LOOK = SynchedEntityData.defineId(DragonPet.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_LEVEL = SynchedEntityData.defineId(DragonPet.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_ACTION = SynchedEntityData.defineId(DragonPet.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> DATA_FLYING = SynchedEntityData.defineId(DragonPet.class, EntityDataSerializers.BOOLEAN);

	/** Synced move animations: each plays one of its boss's animations, sped up ({@code client.PetRenderer}; drakes use Vorgrath's). */
	public static final int ACT_NONE = 0, ACT_BITE = 1, ACT_BREATH = 2, ACT_SPIT = 3, ACT_SWEEP = 4, ACT_ROAR = 5, ACT_DASH = 6, ACT_HATCH = 7,
			ACT_NOVA = 8, ACT_DIVE = 9, ACT_SLAM = 10, ACT_SOAR = 11;
	private static final String[] ACTION_NAMES = { null, "bite", "breath", "spit", "sweep", "roar", "dash", "hatch", "nova", "dive", "slam", "soar" };

	public final PetKind kind;
	private Genes genes;
	private int xp;
	private final Map<String, Integer> skills = new HashMap<>();
	private final Map<String, Integer> readyAt = new HashMap<>();
	/** No move before this tick (a short gap after each move, so it still bites in between). */
	int movesReadyAt;
	PetMoves.Running running;
	/** What it has spat that is still flying (hits are worked out on the server). */
	final java.util.List<PetMoves.Shot> shots = new java.util.ArrayList<>();
	/** Where its breath left fire, rime or static on the ground (Lingering Breath; not saved). */
	final java.util.List<PetMoves.Patch> patches = new java.util.ArrayList<>();
	private int hitCount, nextHurtCry, secondWindAt, lastHurtTick = -1000, flightCheck;
	private boolean statsDirty = true;

	// the owner, watched every tick (server): how they move, whether they have stood still long enough to land beside
	private Vec3 ownerPrev, ownerVel = Vec3.ZERO, stillAnchor, landSpot;
	/** The height it flies over its owner from: their feet on the ground, eased (a jump doesn't lift it); in the air, their height. */
	private double ownerFloor = Double.NaN;
	private int ownerStill, landSearchAt;
	/** Server: it wants to land and is still up in the air: it comes down under control and lands once it's low. */
	boolean descending;

	private final PathNavigation groundNav, airNav;
	@SuppressWarnings("rawtypes")
	private final MoveControl groundMove;
	private final PetFlight airMove;

	// client: how it flies, worked out from how it moves (the server moves it): body pitch and bank, how much it
	// flaps (0 = gliding on spread wings, 1 = beating them), the wing-beat clock (in beats)
	public float bank, bankO, bodyPitch, bodyPitchO, flap, flapO, beat, beatO;
	private float lastSpeed, accel;
	private int burstIn = 40, burstLeft;

	// client: the current move's animation
	public final AnimationState actionAnim = new AnimationState();
	public int clientAction;
	private int actionSeq;

	public DragonPet(EntityType<? extends DragonPet> type, Level level, PetKind kind) {
		super(type, level);
		this.kind = kind;
		this.genes = kind.legendary() ? Genes.legendary(kind) : Genes.random(level.getRandom(), null);
		this.groundNav = navigation;
		this.groundMove = moveControl;
		FlyingPathNavigation air = new FlyingPathNavigation(this, level);
		air.setCanOpenDoors(false);
		air.setCanFloat(true);
		this.airNav = air;
		this.airMove = new PetFlight(this);
		if (fireImmune()) {
			setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR, 0.0F);
			setPathfindingMalus(PathType.FIRE, 0.0F);
			setPathfindingMalus(PathType.LAVA, 8.0F);
		}
		setPathfindingMalus(PathType.WATER, -1.0F);
		setTame(false, false);
		if (!level.isClientSide()) applyGenes();
	}

	public static AttributeSupplier.Builder attributes() {
		return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 30.0).add(Attributes.MOVEMENT_SPEED, 0.3)
				.add(Attributes.FLYING_SPEED, 0.5).add(Attributes.ATTACK_DAMAGE, 4.0).add(Attributes.ARMOR, 2.0)
				.add(Attributes.FOLLOW_RANGE, 32.0).add(Attributes.KNOCKBACK_RESISTANCE, 0.2).add(Attributes.STEP_HEIGHT, 1.0)
				.add(Attributes.SAFE_FALL_DISTANCE, 12.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		super.defineSynchedData(b);
		b.define(DATA_PRIMARY, 0x9E2A22);
		b.define(DATA_SECONDARY, 0xF2C84A);
		b.define(DATA_HORN, 0xEDE3CE);
		b.define(DATA_EYES, 0xFFC23A);
		b.define(DATA_LOOK, 0);
		b.define(DATA_LEVEL, 0);
		b.define(DATA_ACTION, ACT_NONE);
		b.define(DATA_FLYING, false);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(1, new FloatGoal(this));
		goalSelector.addGoal(2, new SitWhenOrderedToGoal(this));
		goalSelector.addGoal(3, new PetMoves.UseMoveGoal(this));
		goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.25, true));
		goalSelector.addGoal(5, new FollowGoal(this));
		goalSelector.addGoal(6, new BreedGoal(this, 1.0));
		goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8) {
			@Override
			public boolean canUse() {
				return !isFlying() && super.canUse();
			}
		});
		goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
		goalSelector.addGoal(9, new RandomLookAroundGoal(this));
		targetSelector.addGoal(1, new OwnerHurtByTargetGoal(this));
		targetSelector.addGoal(2, new OwnerHurtTargetGoal(this));
		targetSelector.addGoal(3, new HurtByTargetGoal(this).setAlertOthers());
		targetSelector.addGoal(4, new DefendGoal(this));
	}

	// ---- genes, level, skills ----------------------------------------------------------------------------------

	public Genes genes() {
		return genes;
	}

	public void setGenes(Genes g) {
		genes = g;
		applyGenes();
	}

	private void applyGenes() {
		entityData.set(DATA_PRIMARY, genes.primary());
		entityData.set(DATA_SECONDARY, genes.secondary());
		entityData.set(DATA_HORN, genes.horn());
		entityData.set(DATA_EYES, genes.eyes());
		entityData.set(DATA_LOOK, genes.look());
		statsDirty = true;
	}

	public int primaryColor() {
		return entityData.get(DATA_PRIMARY);
	}

	public int secondaryColor() {
		return entityData.get(DATA_SECONDARY);
	}

	public int hornColor() {
		return entityData.get(DATA_HORN);
	}

	public int eyeColor() {
		return entityData.get(DATA_EYES);
	}

	public int look() {
		return entityData.get(DATA_LOOK);
	}

	public int petLevel() {
		return entityData.get(DATA_LEVEL);
	}

	public int xp() {
		return xp;
	}

	/** Total XP a dragon needs to reach {@code level}: 110, 240, 390, ... 2000 at 10, 6000 at 20, 12000 at 30. */
	public static int xpFor(int level) {
		return 10 * level * level + 100 * level;
	}

	public Map<String, Integer> skills() {
		return skills;
	}

	public int rank(String id) {
		return skills.getOrDefault(id, 0);
	}

	public int points() {
		return petLevel() - PetSkills.spent(kind, skills);
	}

	public void addXp(int amount) {
		if (amount <= 0 || petLevel() >= MAX_LEVEL || !(level() instanceof ServerLevel level)) return;
		xp += amount;
		int lv = petLevel();
		while (lv < MAX_LEVEL && xp >= xpFor(lv + 1)) lv++;
		if (lv == petLevel()) return;
		entityData.set(DATA_LEVEL, lv);
		if (lv >= MAX_LEVEL) xp = xpFor(MAX_LEVEL);
		refreshStats();
		setHealth(getMaxHealth());
		level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, getX(), getY() + getBbHeight() * 0.7, getZ(), 30, 0.5, 0.5, 0.5, 0.35);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 0.8F, 0.8F);
		playSound(PetSounds.roar(kind), 1.2F, 1.0F);
		if (running == null) animate(ACT_ROAR);
		if (getOwner() instanceof ServerPlayer p)
			p.sendSystemMessage(Component.translatable("dragons.pet.level_up", getDisplayName(), lv).withStyle(ChatFormatting.GOLD));
	}

	/** Learns one rank of a node (server). False if it can't (see {@link PetSkills#blocked}). */
	public boolean learn(String id) {
		PetSkills.Node n = PetSkills.node(kind, id);
		if (n == null || PetSkills.blocked(kind, n, skills, petLevel(), points()) != null) return false;
		skills.merge(id, 1, Integer::sum);
		refreshStats();
		return true;
	}

	/** Forgets every skill: all points back. */
	public void resetSkills() {
		skills.clear();
		readyAt.clear();
		refreshStats();
		if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
	}

	public boolean ready(String move) {
		return tickCount >= readyAt.getOrDefault(move, 0);
	}

	void cooldown(String move, int ticks) {
		readyAt.put(move, tickCount + ticks);
	}

	/** Stats from genes, level and the tree. Legendaries get 15% more health and bite on top of their perfect genes. */
	public void refreshStats() {
		statsDirty = false;
		int lv = petLevel();
		double legend = kind.legendary() ? 1.15 : 1.0;
		double speedUp = 1.0 + 0.08 * rank("swift") + 0.1 * rank("storm_charge");
		setBase(Attributes.MAX_HEALTH, (24.0 + 16.0 * genes.vigor() + lv) * legend + 5.0 * rank("health"));
		setBase(Attributes.ATTACK_DAMAGE, (3.0 + 3.0 * genes.might() + 0.15 * lv) * legend + 1.5 * rank("fangs"));
		// the tree adds to its pace (blocks a second), not to the attribute: a mob's pace goes with the square of it
		setBase(Attributes.MOVEMENT_SPEED, groundAttr(groundPace(0.27 + 0.08 * genes.swiftness()) * speedUp));
		setBase(Attributes.FLYING_SPEED, airAttr(airPace(0.42 + 0.18 * genes.swiftness()) * speedUp));
		setBase(Attributes.ARMOR, (kind.legendary() ? 4.0 : 2.0) + 2.0 * rank("armor"));
		setBase(Attributes.KNOCKBACK_RESISTANCE, Math.min(1.0, 0.2 + 0.4 * rank("toughness")));
		setBase(Attributes.SCALE, 0.9 + 0.25 * lv / MAX_LEVEL);
		if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
	}

	private void setBase(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> a, double v) {
		AttributeInstance i = getAttribute(a);
		if (i != null && i.getBaseValue() != v) i.setBaseValue(v);
	}

	public double attack() {
		return getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	// ---- flight --------------------------------------------------------------------------------------------------

	public boolean isFlying() {
		return entityData.get(DATA_FLYING);
	}

	public void setFlying(boolean fly) {
		if (fly == isFlying()) return;
		navigation.stop();
		navigation = fly ? airNav : groundNav;
		moveControl = fly ? airMove : groundMove;
		setNoGravity(fly);
		entityData.set(DATA_FLYING, fly);
		if (fly && onGround()) setDeltaMovement(getDeltaMovement().add(0.0, 0.32, 0.0));
		if (!fly) descending = false;
	}

	/** How it flies ({@link PetFlight}: steers it only while it flies). */
	public PetFlight flight() {
		return airMove;
	}

	/**
	 * Flying (server), {@link PetFlight} has already set the velocity it flies at: it only moves, with no push or air
	 * drag on top (vanilla's flying push and drag were what made it bob).
	 */
	@Override
	public void travel(Vec3 input) {
		if (isFlying() && !level().isClientSide() && !isInWater() && !isInLava()) {
			move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
			return;
		}
		super.travel(input);
	}

	/** How high its feet are over the ground under it (or a lot, with none within 8 blocks). */
	double heightOverGround() {
		double g = airMove.groundTop(position(), 0.0);
		return g == Double.NEGATIVE_INFINITY ? 99.0 : getY() - g;
	}

	/** Solid ground within {@code depth} blocks under e. */
	static boolean groundUnder(Entity e, int depth) {
		BlockPos p = e.blockPosition();
		for (int i = 0; i <= depth; i++) {
			BlockPos q = p.below(i);
			BlockState s = e.level().getBlockState(q);
			if (!s.getCollisionShape(e.level(), q).isEmpty() || !s.getFluidState().isEmpty()) return true;
		}
		return false;
	}

	/** The owner standing this long (on the ground, within 1.5 blocks of one spot): the dragon lands beside them (1.15.0: 100). */
	static final int SETTLE_TICKS = 60;
	/** Free blocks it needs over its owner's feet to fly round them; with less (tunnels, low caves) it walks. */
	static final int ROOM = 4;
	/** It flies to a target farther than this (lands to fight it within {@link #LAND_NEAR}). */
	static final double FLY_FAR = 10.0, LAND_NEAR = 7.0;
	/** Something hitting it takes over as its target when its current one is farther than this. */
	static final double RETARGET = 6.0;

	/** Every tick (server): how its owner moves, and how long they have stood still. */
	private void trackOwner() {
		LivingEntity owner = getOwner();
		if (owner == null || owner.level() != level()) {
			ownerPrev = stillAnchor = landSpot = null;
			ownerFloor = Double.NaN;
			ownerStill = 0;
			return;
		}
		Vec3 op = owner.position();
		if (ownerPrev != null) ownerVel = ownerVel.scale(0.75).add(op.subtract(ownerPrev).scale(0.25));
		ownerPrev = op;
		boolean air = ownerAirborne(owner);
		if (Double.isNaN(ownerFloor) || Math.abs(op.y - ownerFloor) > 12.0) ownerFloor = op.y;
		else if (air || owner.onGround()) ownerFloor += (op.y - ownerFloor) * (air ? 0.25 : 0.15);
		if (stillAnchor == null || ownerAirborne(owner) || Mth.square(op.x - stillAnchor.x) + Mth.square(op.z - stillAnchor.z) > 1.5 * 1.5
				|| Math.abs(op.y - stillAnchor.y) > 1.2) {
			stillAnchor = op;
			ownerStill = 0;
			landSpot = null;
		} else ownerStill++;
	}

	static boolean ownerAirborne(LivingEntity owner) {
		return owner.isFallFlying() || owner instanceof Player p && p.getAbilities().flying || !groundUnder(owner, 3);
	}

	/** Whether its owner has stood still long enough (and there is somewhere to land): it comes down beside them. */
	boolean settled() {
		return ownerStill >= SETTLE_TICKS && landSpot() != null;
	}

	/** Where it lands beside its still owner: open ground 2-3.5 blocks from them, on its own side first; or null. */
	Vec3 landSpot() {
		if (ownerStill < SETTLE_TICKS || stillAnchor == null) return null;
		if (landSpot != null || tickCount < landSearchAt) return landSpot;
		landSearchAt = tickCount + 20;
		Vec3 o = stillAnchor;
		double base = Math.atan2(getZ() - o.z, getX() - o.x);
		for (int i = 0; i < 16; i++) {
			double a = base + (i % 2 == 0 ? 1 : -1) * (i / 2) * 0.45, r = 2.2 + (i % 3) * 0.6;
			double x = o.x + Math.cos(a) * r, z = o.z + Math.sin(a) * r;
			BlockPos top = BlockPos.containing(x, o.y + 2.0, z);
			for (int dy = 0; dy <= 5; dy++) {
				BlockPos p = top.below(dy);
				if (!level().getBlockState(p.below()).isFaceSturdy(level(), p.below(), Direction.UP)) continue;
				Vec3 at = new Vec3(x, p.getY(), z);
				if (level().getFluidState(p).isEmpty() && level().noCollision(this, getDimensions(getPose()).makeBoundingBox(at))) landSpot = at;
				break;
			}
			if (landSpot != null) return landSpot;
		}
		return null;
	}

	/** Free blocks straight up from e's feet (at most 6). */
	static int roomAbove(Entity e) {
		BlockPos p = e.blockPosition();
		int n = 0;
		while (n < 6 && e.level().getBlockState(p.above(n)).getCollisionShape(e.level(), p.above(n)).isEmpty()) n++;
		return n;
	}

	/**
	 * Every 5 ticks: in a fight, fly for moves that fly or a target in the air, land otherwise; following, fly round the
	 * owner like a bird (also when they fly, glide or are far above, below or away), come down beside them once they have
	 * stood still a while, and walk where there's no room to fly.
	 */
	private void updateFlight() {
		if (--flightCheck > 0) return;
		flightCheck = 5;
		if (isOrderedToSit() || isPassenger() || isLeashed()) {
			if (isFlying() && groundUnder(this, 1)) setFlying(false);
			return;
		}
		boolean want;
		LivingEntity target = getTarget();
		LivingEntity owner = getOwner();
		if (running != null && running.flies()) want = true;
		else if (target != null && target.isAlive()) {
			double d = distanceTo(target);
			want = !groundUnder(target, 3) || d > (isFlying() ? LAND_NEAR : FLY_FAR) || isFlying() && !groundUnder(this, 2);
		} else if (owner != null && owner.level() == level()) {
			double dy = owner.getY() - getY();
			double dh = Math.sqrt(Mth.square(owner.getX() - getX()) + Mth.square(owner.getZ() - getZ()));
			if (ownerAirborne(owner) || dy > 4.0 || dy < -6.0 || dh > 16.0) want = true;
			else if (settled() && dh < 10.0) {
				// on the ground it stays there; in the air it flies on to its landing spot and comes down there
				double sx = landSpot.x - getX(), sz = landSpot.z - getZ();
				want = isFlying() && (sx * sx + sz * sz > 2.25 || !groundUnder(this, 1));
			}
			else if (roomAbove(owner) >= ROOM) want = true;
			else want = isFlying() && (dh > 6.0 || Math.abs(dy) > 3.0 || !groundUnder(this, 8));
		} else {
			want = isFlying() && !groundUnder(this, 3);
		}
		if (isInWater() || isInLava() && !fireImmune()) want = true;
		if (!want && isFlying() && heightOverGround() > 0.9) {
			// it doesn't drop out of the sky: it comes down under control and lands once it's low
			descending = true;
			return;
		}
		descending = false;
		setFlying(want);
	}

	@Override
	protected boolean canFlyToOwner() {
		return isFlying();
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource src) {
		return false;
	}

	@Override
	protected void checkFallDamage(double dy, boolean onGround, BlockState state, BlockPos pos) {
	}

	// ---- ticking -----------------------------------------------------------------------------------------------

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(level() instanceof ServerLevel level)) return;
		if (statsDirty) refreshStats();
		trackOwner();
		updateFlight();
		if (running != null) running.tick(level);
		if (!shots.isEmpty()) PetMoves.tickShots(this, level);
		if (!patches.isEmpty()) PetMoves.tickPatches(this, level);
		// healing: Regeneration from the tree; otherwise slowly when nothing has hurt it for 10 s
		int regen = rank("regen");
		int every = regen >= 2 ? 30 : regen == 1 ? 60 : tickCount - lastHurtTick > 200 ? 200 : 0;
		if (every > 0 && tickCount % every == 0 && getHealth() < getMaxHealth() && isAlive()) heal(1.0F);
		if (isFlying() && tickCount % 4 == 0 && kind.element == PetKind.Element.FIRE && random.nextInt(3) == 0)
			level.sendParticles(ParticleTypes.SMALL_FLAME, getX(), getY() + getBbHeight() * 0.5, getZ(), 1, 0.3, 0.2, 0.3, 0.0);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) clientFlight();
	}

	/**
	 * Client, every tick: how its body and wings move in flight, from how it moves. Its body pitches nose-down into a
	 * dive and up into a climb (a little up while hovering) and banks into turns. Its wings beat while it climbs,
	 * hovers or speeds up, and in a short burst every few seconds; the rest of the time it glides on spread wings.
	 */
	private void clientFlight() {
		bankO = bank;
		bodyPitchO = bodyPitch;
		flapO = flap;
		beatO = beat;
		double vx = getX() - xo, vy = getY() - yo, vz = getZ() - zo;
		float speed = (float) Math.sqrt(vx * vx + vz * vz);
		accel += (speed - lastSpeed - accel) * 0.3F;
		lastSpeed = speed;
		float pitchWant = 0.0F, bankWant = 0.0F, flapWant = 0.0F;
		if (isFlying() && !isInSittingPose()) {
			float hover = Mth.clamp(1.0F - speed / 0.18F, 0.0F, 1.0F);
			pitchWant = Mth.clamp((float) (Mth.atan2(-vy, Math.max(speed, 0.12)) * Mth.RAD_TO_DEG) * 0.75F - 12.0F * hover, -30.0F, 30.0F);
			float turn = Mth.wrapDegrees(yBodyRot - yBodyRotO);
			bankWant = Mth.clamp(turn * 5.0F * Mth.clamp(speed / 0.25F, 0.0F, 1.0F), -40.0F, 40.0F);
			float climb = Mth.clamp(((float) vy - 0.015F) / 0.1F, 0.0F, 1.0F);
			float push = Mth.clamp(accel / 0.012F, 0.0F, 1.0F);
			if (--burstIn <= 0) {
				burstLeft = 20 + random.nextInt(16);
				burstIn = burstLeft + 60 + random.nextInt(100);
			}
			float burst = burstLeft-- > 0 ? 0.8F : 0.0F;
			flapWant = Math.max(Math.max(climb, hover * 0.9F), Math.max(push * 0.85F, burst));
			// sinking at speed it glides
			if (vy < -0.04 && hover < 0.5F) flapWant *= 0.4F;
			flapWant = Math.max(flapWant, 0.06F);
		}
		bodyPitch += (pitchWant - bodyPitch) * 0.15F;
		bank += (bankWant - bank) * 0.12F;
		flap += (flapWant - flap) * (flapWant > flap ? 0.2F : 0.07F);
		beat += 0.045F + 0.03F * flap;
		if (beat > 1000.0F) {
			beat -= 1000.0F;
			beatO -= 1000.0F;
		}
	}

	/** Ops: plays a move now against target ({@code /dragons pet move}). */
	public boolean playMove(String id, LivingEntity target) {
		return PetMoves.force(this, id, target);
	}

	public static java.util.List<String> moveIds() {
		return PetMoves.MOVES;
	}

	// ---- the move animation ------------------------------------------------------------------------------------

	public void animate(int action) {
		actionSeq++;
		entityData.set(DATA_ACTION, action & 0xFF | (actionSeq & 0xFF) << 8);
	}

	public static String actionName(int action) {
		return action > 0 && action < ACTION_NAMES.length ? ACTION_NAMES[action] : null;
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (key == DATA_ACTION && level().isClientSide()) {
			clientAction = entityData.get(DATA_ACTION) & 0xFF;
			actionAnim.stop();
			if (clientAction != ACT_NONE) actionAnim.start(tickCount);
		}
	}

	// ---- interaction -------------------------------------------------------------------------------------------

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(Pets.BREEDING_FOOD);
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (stack.is(Items.NAME_TAG) || stack.is(Items.LEAD)) return InteractionResult.PASS;
		if (!isTame()) {
			// a dragon nobody owns (spawn egg, /summon): a creative player can claim it
			if (player.isCreative() && hand == InteractionHand.MAIN_HAND) {
				if (!level().isClientSide()) {
					tame(player);
					setOrderedToSit(false);
				}
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		}
		if (!isOwnedBy(player)) return InteractionResult.PASS;
		if (level().isClientSide()) return InteractionResult.SUCCESS;
		if (player.isSecondaryUseActive()) {
			if (player instanceof ServerPlayer sp) Pets.openScreen(sp, this);
			return InteractionResult.SUCCESS_SERVER;
		}
		if (stack.is(Pets.FOOD) && getHealth() < getMaxHealth()) {
			var food = stack.get(net.minecraft.core.component.DataComponents.FOOD);
			heal(Math.max(3.0F, food == null ? 4.0F : food.nutrition() * 1.5F));
			stack.consume(1, player);
			playSound(SoundEvents.GENERIC_EAT.value(), 0.8F, 1.3F);
			((ServerLevel) level()).sendParticles(ParticleTypes.HEART, getX(), getY() + getBbHeight(), getZ(), 3, 0.3, 0.2, 0.3, 0.0);
			return InteractionResult.SUCCESS_SERVER;
		}
		if (isFood(stack)) {
			if (getAge() == 0 && canFallInLove()) {
				stack.consume(1, player);
				setInLove(player);
				return InteractionResult.SUCCESS_SERVER;
			}
			if (getAge() > 0)
				player.sendOverlayMessage(Component.translatable("dragons.pet.breed_wait", getDisplayName(), Math.max(1, getAge() / 1200)));
			return InteractionResult.SUCCESS_SERVER;
		}
		if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
		boolean sit = !isOrderedToSit();
		setOrderedToSit(sit);
		setInSittingPose(sit);
		jumping = false;
		navigation.stop();
		setTarget(null);
		if (sit && isFlying()) setFlying(false);
		player.sendOverlayMessage(Component.translatable(sit ? "dragons.pet.sit" : "dragons.pet.follow", getDisplayName()));
		return InteractionResult.SUCCESS_SERVER;
	}

	// ---- combat ------------------------------------------------------------------------------------------------

	/** Gives the owner credit for damage the dragon deals (vanilla only does that for tamed wolves): drops and XP orbs. */
	void credit(LivingEntity target) {
		EntityReference<LivingEntity> ref = getOwnerReference();
		if (ref != null) target.setLastHurtByPlayer(ref.getUUID(), 100);
	}

	/** Damage from one of its moves: credited to the owner, scaled by the dragon's attack. */
	public boolean hit(ServerLevel level, LivingEntity target, float amount) {
		credit(target);
		boolean hurt = target.hurtServer(level, damageSources().mobAttack(this), amount);
		if (hurt) lifesteal(amount);
		return hurt;
	}

	private void lifesteal(float dealt) {
		int r = rank("lifesteal");
		if (r > 0) heal(dealt * 0.1F * r);
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		if (target instanceof LivingEntity le) credit(le);
		float before = target instanceof LivingEntity le ? le.getHealth() : 0.0F;
		boolean hit = super.doHurtTarget(level, target);
		if (running == null) animate(ACT_BITE);
		playSound(PetSounds.bite(kind), 0.8F, 1.3F + random.nextFloat() * 0.2F);
		if (!hit || !(target instanceof LivingEntity le)) return hit;
		lifesteal(Math.max(0.0F, before - le.getHealth()));
		PetMoves.onBite(this, level, le);
		hitCount++;
		return true;
	}

	int hitCount() {
		return hitCount;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource src, float amount) {
		if (isInvulnerableTo(level, src)) return false;
		float k = 1.0F - 0.08F * rank("toughness") - 0.08F * rank("frost_armor");
		amount *= k;
		boolean hurt = super.hurtServer(level, src, amount);
		if (hurt) {
			lastHurtTick = tickCount;
			if (src.getDirectEntity() instanceof LivingEntity attacker && attacker != this) PetMoves.onHurtBy(this, level, attacker);
			// a mob biting it turns it round when what it was after is farther off (vanilla keeps chasing the first target
			// while the second one knocks it about)
			LivingEntity t = getTarget();
			if (src.getEntity() instanceof Mob m && m != t && m.isAlive() && !isOrderedToSit() && PetMoves.isEnemy(this, m)
					&& (t == null || !t.isAlive() || distanceToSqr(t) > RETARGET * RETARGET)) setTarget(m);
			if (isAlive() && rank("second_wind") > 0 && getHealth() < getMaxHealth() * 0.3F && tickCount >= secondWindAt) {
				secondWindAt = tickCount + SECOND_WIND_COOLDOWN;
				setHealth(getMaxHealth() * 0.6F);
				addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 100, 1));
				level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, getX(), getY() + getBbHeight() * 0.6, getZ(), 40, 0.5, 0.6, 0.5, 0.4);
				playSound(PetSounds.roar(kind), 1.3F, 1.0F);
				if (running == null) animate(ACT_ROAR);
			}
		}
		return hurt;
	}

	@Override
	public boolean wantsToAttack(LivingEntity target, LivingEntity owner) {
		if (target instanceof DragonPet other && other.isTame() && other.getOwner() == owner) return false;
		return super.wantsToAttack(target, owner);
	}

	@Override
	public boolean canBeLeashed() {
		return isTame();
	}

	@Override
	public boolean isInvulnerableTo(ServerLevel level, DamageSource src) {
		if (kind == PetKind.GLACIUS && src.is(net.minecraft.world.damagesource.DamageTypes.FREEZE)) return true;
		if (kind == PetKind.MYTHRAX && (src.is(net.minecraft.world.damagesource.DamageTypes.LIGHTNING_BOLT) || src.is(Dragons.DRAGON_LIGHTNING))) return true;
		if (kind == PetKind.ENDER && src.is(Dragons.DRAGON_VOID)) return true;
		return super.isInvulnerableTo(level, src);
	}

	@Override
	public boolean canFreeze() {
		return kind != PetKind.GLACIUS && super.canFreeze();
	}

	// ---- breeding ----------------------------------------------------------------------------------------------

	@Override
	public boolean canMate(Animal other) {
		return other != this && other instanceof DragonPet o && isTame() && o.isTame() && !isOrderedToSit() && !o.isOrderedToSit()
				&& isInLove() && o.isInLove();
	}

	@Override
	public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return null;
	}

	/**
	 * Lays an egg instead of a baby. Two legendaries give one of their two kinds (never a mix); anything else a drake,
	 * whose genes come from both parents (a legendary parent passes on its perfect stats and its colours).
	 */
	@Override
	public void spawnChildFromBreeding(ServerLevel level, Animal partner) {
		if (!(partner instanceof DragonPet o)) return;
		PetKind kid = kind.legendary() && o.kind.legendary() ? (random.nextBoolean() ? kind : o.kind) : PetKind.DRAKE;
		Genes g = kid.legendary() ? Genes.legendary(kid) : Genes.breed(genes, o.genes, random);
		ItemStack egg = PetEggItem.stack(new EggData(kid, g));
		Vec3 mid = position().add(o.position()).scale(0.5).add(0.0, 0.5, 0.0);
		spawnAtLocation(level, egg, mid.subtract(position())); // takes an offset from this dragon, not a position
		ServerPlayer cause = getLoveCause() != null ? getLoveCause() : o.getLoveCause();
		setAge(BREED_COOLDOWN);
		o.setAge(BREED_COOLDOWN);
		resetLove();
		o.resetLove();
		level.broadcastEntityEvent(this, (byte) 18);
		playSound(PetSounds.roar(kind), 1.0F, 1.2F);
		if (level.getGameRules().get(GameRules.MOB_DROPS)) level.addFreshEntity(new ExperienceOrb(level, mid.x, mid.y, mid.z, 4 + random.nextInt(7)));
		if (cause != null) cause.sendSystemMessage(Component.translatable("dragons.pet.laid_egg", getDisplayName(), o.getDisplayName(),
				kid.displayName()).withStyle(kid.legendary() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GOLD));
		Dragons.LOG.info("Dragons: {} and {} laid a {} egg at {}", kind.id, o.kind.id, kid.id, blockPosition().toShortString());
	}

	// ---- hatching ----------------------------------------------------------------------------------------------

	/** A dragon out of an egg at pos, bonded to owner (who may be offline). */
	/** Summoned or from a spawn egg: its own stats and full health at once (it would start at the default 30). */
	@Override
	public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor level,
			net.minecraft.world.DifficultyInstance difficulty, EntitySpawnReason reason, net.minecraft.world.entity.SpawnGroupData data) {
		net.minecraft.world.entity.SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data);
		refreshStats();
		setHealth(getMaxHealth());
		return out;
	}

	public static DragonPet hatch(ServerLevel level, BlockPos pos, EggData data, UUID owner) {
		DragonPet p = data.kind().type().create(level, EntitySpawnReason.BREEDING);
		if (p == null) return null;
		p.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		p.setGenes(data.genes());
		if (owner != null) {
			p.setTame(true, true);
			p.setOwnerReference(EntityReference.of(owner));
		}
		p.setPersistenceRequired();
		p.refreshStats();
		p.setHealth(p.getMaxHealth());
		level.addFreshEntity(p);
		p.animate(ACT_HATCH);
		return p;
	}

	// ---- saving ------------------------------------------------------------------------------------------------

	private static final Codec<Map<String, Integer>> SKILLS_CODEC = Codec.unboundedMap(Codec.STRING, Codec.INT);

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.store("genes", Genes.CODEC, genes);
		out.putInt("xp", xp);
		out.putInt("pet_level", petLevel());
		out.store("skills", SKILLS_CODEC, new HashMap<>(skills));
		out.putBoolean("flying", isFlying());
		out.putInt("second_wind", Math.max(0, secondWindAt - tickCount));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		in.read("genes", Genes.CODEC).ifPresent(g -> genes = kind.legendary() ? Genes.legendary(kind) : g);
		xp = Math.max(0, in.getIntOr("xp", 0));
		entityData.set(DATA_LEVEL, Mth.clamp(in.getIntOr("pet_level", 0), 0, MAX_LEVEL));
		skills.clear();
		in.read("skills", SKILLS_CODEC).ifPresent(m -> m.forEach((id, r) -> {
			PetSkills.Node n = PetSkills.node(kind, id);
			if (n != null && r > 0) skills.put(id, Math.min(r, n.maxRank()));
		}));
		// a tree that no longer fits (points changed between versions): start it over
		if (points() < 0) skills.clear();
		secondWindAt = tickCount + in.getIntOr("second_wind", 0);
		applyGenes();
		refreshStats();
		if (in.getBooleanOr("flying", false) && !isOrderedToSit()) setFlying(true);
	}

	// ---- sounds, misc -------------------------------------------------------------------------------------------

	@Override
	protected SoundEvent getAmbientSound() {
		return isOrderedToSit() && random.nextInt(3) > 0 ? null : PetSounds.ambient(kind);
	}

	@Override
	public int getAmbientSoundInterval() {
		return 320;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource src) {
		return PetSounds.hurt(kind);
	}

	@Override
	protected SoundEvent getDeathSound() {
		return PetSounds.death(kind);
	}

	@Override
	protected void playHurtSound(DamageSource src) {
		if (tickCount < nextHurtCry) return;
		nextHurtCry = tickCount + HURT_CRY_GAP + random.nextInt(HURT_CRY_JITTER);
		super.playHurtSound(src);
	}

	@Override
	public boolean removeWhenFarAway(double dist) {
		return !isTame();
	}

	@Override
	public int getMaxHeadYRot() {
		return 45;
	}

	/** How fast it runs after its owner (the follow goal's x{@value FollowGoal#HURRY}), blocks a second. A mob's speed
	 *  attribute is also how hard it pushes, so on the ground it settles where v = s² / (1 - 0.546) a tick (a zombie at
	 *  0.23 walks 2.3 b/s). */
	public static double groundPace(double attr) {
		double s = Math.min(1.0, attr * FollowGoal.HURRY);
		return 20.0 * s * s / (1.0 - 0.546);
	}

	static double groundAttr(double pace) {
		return Math.sqrt(pace * (1.0 - 0.546) / 20.0) / FollowGoal.HURRY;
	}

	/** The same in flight: a tenth of its flying speed along a forward + up input (normalised past length 1), air drag 0.91. */
	public static double airPace(double attr) {
		double s = attr * FollowGoal.HURRY;
		return 20.0 * 0.1 * s * Math.min(s, FORWARD) / (1.0 - 0.91);
	}

	static double airAttr(double pace) {
		double k = pace * (1.0 - 0.91) / (20.0 * 0.1), s = Math.sqrt(k);
		return (s <= FORWARD ? s : k / FORWARD) / FollowGoal.HURRY;
	}

	private static final double FORWARD = Math.sqrt(0.5);

	/** Flying, this far behind an owner with no ground near them, the dragon comes in through the air. */
	static final double AIR_TELEPORT = 20.0;

	/**
	 * With nothing to fight, takes on the nearest mob within {@link #RANGE} that is going for its owner, itself or the
	 * owner's other dragons: after a kill it turns to the next one at once (vanilla's owner goals wait for the next hit),
	 * and an owner nothing can hurt (creative, Resistance V) is still defended. Creepers are left alone, like wolves do.
	 */
	static final class DefendGoal extends TargetGoal {
		static final double RANGE = 16.0;
		private final DragonPet pet;
		private LivingEntity found;
		private int nextScan;

		DefendGoal(DragonPet pet) {
			super(pet, false);
			this.pet = pet;
			setFlags(EnumSet.of(Flag.TARGET));
		}

		@Override
		public boolean canUse() {
			if (!pet.isTame() || pet.isOrderedToSit() || pet.getTarget() != null || pet.tickCount < nextScan) return false;
			nextScan = pet.tickCount + 10;
			LivingEntity owner = pet.getOwner();
			if (owner == null || owner.level() != pet.level()) return false;
			found = null;
			double best = RANGE * RANGE;
			for (Mob m : pet.level().getEntitiesOfClass(Mob.class, pet.getBoundingBox().inflate(RANGE), m -> m.isAlive() && !(m instanceof Creeper))) {
				LivingEntity t = m.getTarget();
				boolean ours = t != null && (t == owner || t == pet || t instanceof DragonPet d && d.isTame() && d.getOwner() == owner);
				if (!ours || !pet.wantsToAttack(m, owner) || !pet.canAttack(m)) continue;
				double d = m.distanceToSqr(pet);
				if (d < best) {
					best = d;
					found = m;
				}
			}
			return found != null;
		}

		@Override
		public void start() {
			pet.setTarget(found);
			targetMob = found;
			super.start();
		}
	}

	/**
	 * Follows its owner like a bird. Flying (whenever there's room over them), it flies loops round them: a lazy circle
	 * while they stand, and while they move an oval stretched along their way and set a little ahead of them, flown
	 * faster than they go: it sweeps past them, banks round in a glide and comes back down the other side
	 * ({@link #escort}; {@link PetFlight} does the flying, with momentum and arcing turns). It comes down beside them
	 * once they have stood still a while ({@link #settled}). Farther than {@link #NEAR}, or with something between them,
	 * it flies back by path. On foot (no room to fly) it runs after them like a dog. It teleports when left far behind
	 * (into the air beside an owner with no ground near them).
	 */
	static final class FollowGoal extends Goal {
		/** Speed modifier when it flies or has fallen behind. */
		static final double HURRY = 1.4;
		/** Closer than this (and in sight of its owner), a flying dragon flies its loops round them. */
		static final double NEAR = 20.0;
		/** Size of its loops round its owner (blocks), how fast it circles one standing still, and how much faster than a
		 *  moving owner it flies its loops (blocks a tick). */
		static final double LOOP = 4.8, CIRCLE_PACE = 0.24, ESCORT_PACE = 0.2;
		/** Speed modifier it flies to its landing spot at once its owner has stood still (1.15.0: 0.7). */
		static final double LAND_PACE = 0.9;

		private final DragonPet pet;
		private LivingEntity owner;
		private int recalc, turn = 1, sightAt, glanceUntil;
		private boolean inSight, pathed;
		/** The way its owner last went (a unit vector), kept while they stand. */
		private double headX = 1.0, headZ = 0.0;

		FollowGoal(DragonPet pet) {
			this.pet = pet;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		private boolean valid(LivingEntity o) {
			return o != null && !o.isSpectator() && !pet.unableToMoveToOwner() && o.level() == pet.level() && !pet.isInLove();
		}

		@Override
		public boolean canUse() {
			LivingEntity o = pet.getOwner();
			if (!valid(o)) return false;
			if (!pet.isFlying() && pet.distanceToSqr(o) < 8.0 * 8.0) return false;
			owner = o;
			return true;
		}

		@Override
		public boolean canContinueToUse() {
			return valid(owner) && owner == pet.getOwner() && (pet.isFlying() || pet.distanceToSqr(owner) > 3.0 * 3.0);
		}

		@Override
		public void start() {
			recalc = 0;
			pathed = false;
			sightAt = 0;
		}

		@Override
		public void stop() {
			owner = null;
			pet.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (pet.isFlying() && pet.distanceTo(owner) < NEAR && sees()) {
				if (!pet.getNavigation().isDone()) pet.getNavigation().stop();
				pathed = false;
				escort();
				return;
			}
			if (pet.isFlying()) {
				// coming back from far, or round something: by its path, or straight at them where there's none
				if (!pathed || pet.getNavigation().isDone())
					pet.flight().toward(owner.position().add(0.0, 2.5, 0.0), pet.flight().cruise(HURRY), false);
				Vec3 m = pet.getDeltaMovement();
				pet.getLookControl().setLookAt(pet.getX() + m.x * 20.0, pet.getEyeY() + m.y * 10.0, pet.getZ() + m.z * 20.0);
			} else pet.getLookControl().setLookAt(owner, 10.0F, pet.getMaxHeadXRot());
			if (--recalc > 0) return;
			recalc = adjustedTickDelay(10);
			// flying, it only jumps to them when it has really fallen behind (it flies back otherwise)
			if (pet.shouldTryTeleportToOwner() && (!pet.isFlying() || pet.distanceToSqr(owner) > NEAR * NEAR)) {
				// vanilla's teleport needs ground next to the owner: an owner in the air (elytra, creative flight) has
				// none, so a flying dragon far behind comes in through the air instead, and otherwise keeps flying
				pet.tryToTeleportToOwner();
				if (pet.distanceToSqr(owner) < 12.0 * 12.0) return;
				if (pet.isFlying() && pet.distanceToSqr(owner) > AIR_TELEPORT * AIR_TELEPORT && teleportInAir()) return;
			}
			double speed = pet.isFlying() || pet.distanceToSqr(owner) > 12 * 12 ? HURRY : 1.1;
			if (pet.isFlying()) pathed = pet.getNavigation().moveTo(owner.getX(), owner.getY() + 2.5, owner.getZ(), speed);
			else pet.getNavigation().moveTo(owner, speed);
		}

		/** Whether it can see over its owner's head (checked every 5 ticks). */
		private boolean sees() {
			if (pet.tickCount >= sightAt) {
				sightAt = pet.tickCount + 5;
				Vec3 from = pet.position().add(0.0, pet.getBbHeight() * 0.5, 0.0), to = owner.position().add(0.0, 2.0, 0.0);
				inSight = pet.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pet)).getType() == HitResult.Type.MISS;
			}
			return inSight;
		}

		/**
		 * One tick of flying round its owner. In their moving frame it flies an oval (a circle while they stand) round a
		 * point a little ahead of them, at a pace past theirs: what it wants is their velocity, plus the oval's tangent at
		 * that pace, plus a pull back onto the oval. It keeps a glide's pace while they move, so it turns round in a
		 * banked glide rather than stopping to turn. The height (2.3-3.6 blocks over them, eased, under any roof) drifts
		 * slowly; each dragon has its own rhythm. Once they have stood still a while it comes down on its landing spot.
		 */
		private void escort() {
			PetFlight f = pet.flight();
			Vec3 land = pet.settled() ? pet.landSpot : null;
			if (land != null) {
				f.toward(land.add(0.0, 0.2, 0.0), f.cruise(LAND_PACE), true, Vec3.ZERO, true);
				f.face(owner.position());
				pet.getLookControl().setLookAt(owner, 10.0F, pet.getMaxHeadXRot());
				return;
			}
			Vec3 o = owner.position(), v = pet.ownerVel;
			double osp = Math.sqrt(v.x * v.x + v.z * v.z), moving = Mth.clamp(osp / 0.2, 0.0, 1.0);
			if (osp > 0.03) {
				headX = v.x / osp;
				headZ = v.z / osp;
			}
			double cruise = f.cruise(HURRY);
			int t = pet.tickCount + pet.getId() * 37;
			if (pet.getRandom().nextInt(700) == 0) turn = -turn;
			// the oval: a (along their way) by b (across), centred a little ahead of them
			double r = LOOP + 0.8 * Math.sin(t * 0.013) - 0.5 * moving;
			double a = r * (1.0 + 0.7 * moving), b = r * (1.0 - 0.2 * moving);
			double cx = o.x + headX * a * 0.3 * moving, cz = o.z + headZ * a * 0.3 * moving;
			double rx = pet.getX() - cx, rz = pet.getZ() - cz;
			double along = rx * headX + rz * headZ, across = rz * headX - rx * headZ;
			double ea = along / a, ec = across / b, rho = Math.sqrt(ea * ea + ec * ec);
			if (rho < 0.05) {
				ea = 1.0;
				ec = 0.0;
				rho = 0.05;
			}
			double th = Math.atan2(ec, ea);
			double ta = -a * Math.sin(th) * turn, tc = b * Math.cos(th) * turn, tl = Math.sqrt(ta * ta + tc * tc);
			double na = Math.cos(th) / a, nc = Math.sin(th) / b, nl = Math.sqrt(na * na + nc * nc);
			ta /= tl;
			tc /= tl;
			na /= nl;
			nc /= nl;
			// round the oval (slower far off it, where it first comes in), and back onto it
			double pace = Mth.lerp(moving, CIRCLE_PACE, Math.max(0.24, Math.min(cruise - osp, osp + ESCORT_PACE))) * Mth.clamp(2.2 - rho, 0.2, 1.0);
			double pull = Mth.clamp(0.08 * (1.0 - rho) * r, -cruise, cruise);
			double wx = v.x + (ta * headX - tc * headZ) * pace + (na * headX - nc * headZ) * pull;
			double wz = v.z + (ta * headZ + tc * headX) * pace + (na * headZ + nc * headX) * pull;
			double k = Math.sqrt(wx * wx + wz * wz);
			if (k > cruise) {
				wx *= cruise / k;
				wz *= cruise / k;
			}
			double h = Mth.lerp(moving, 3.0 + 0.6 * Math.sin(t * 0.017), 2.6 + 0.3 * Math.sin(t * 0.05));
			h = Mth.clamp(h, 1.5, Math.max(1.5, roomAbove(owner) - pet.getBbHeight() - 0.3));
			double floor = Double.isNaN(pet.ownerFloor) ? owner.getY() : pet.ownerFloor;
			double wy = PetFlight.arriveY(floor + h - pet.getY());
			f.velocity(new Vec3(wx, wy, wz), 0.17 * moving);
			// it looks where it's flying, now and then at its owner
			if (pet.tickCount < glanceUntil) pet.getLookControl().setLookAt(owner, 10.0F, pet.getMaxHeadXRot());
			else {
				if (pet.getRandom().nextInt(140) == 0) glanceUntil = pet.tickCount + 30 + pet.getRandom().nextInt(30);
				pet.getLookControl().setLookAt(pet.getX() + wx * 20.0, pet.getEyeY() + wy * 10.0, pet.getZ() + wz * 20.0);
			}
		}

		/** An open spot in the air near the owner (2-4 blocks to the side, up to 3 above): the dragon catches up. */
		private boolean teleportInAir() {
			var r = pet.getRandom();
			for (int i = 0; i < 12; i++) {
				int dx = r.nextIntBetweenInclusive(-4, 4), dz = r.nextIntBetweenInclusive(-4, 4);
				if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
				Vec3 to = new Vec3(Math.floor(owner.getX()) + dx + 0.5, owner.getY() + r.nextIntBetweenInclusive(0, 3), Math.floor(owner.getZ()) + dz + 0.5);
				if (!pet.level().noCollision(pet, pet.getBoundingBox().move(to.subtract(pet.position())))) continue;
				if (!pet.level().getFluidState(BlockPos.containing(to)).isEmpty()) continue;
				pet.snapTo(to.x, to.y, to.z, pet.getYRot(), pet.getXRot());
				pet.getNavigation().stop();
				return true;
			}
			return false;
		}
	}
}
