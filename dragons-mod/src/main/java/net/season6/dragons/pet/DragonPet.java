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
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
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
	private int ownerStill, landSearchAt, steeredAt = -100;

	private final PathNavigation groundNav, airNav;
	private final MoveControl groundMove, airMove;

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
		this.airMove = new FlyingMoveControl(this, 20, true);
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
		if (fly && onGround()) setDeltaMovement(getDeltaMovement().add(0.0, 0.45, 0.0));
	}

	/**
	 * In the air vanilla mobs push with a fixed 0.02 a tick (~4.4 blocks a second, whatever their flying speed);
	 * flying, ours push with a tenth of the speed its move control sets from the flying speed (0.5 → ~11 blocks a second).
	 */
	@Override
	protected float getFlyingSpeed() {
		return isFlying() ? getSpeed() * 0.1F : super.getFlyingSpeed();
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

	/** The owner standing this long (on the ground, within 1.5 blocks of one spot): the dragon lands beside them. */
	static final int SETTLE_TICKS = 100;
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
			ownerStill = 0;
			return;
		}
		Vec3 op = owner.position();
		if (ownerPrev != null) ownerVel = ownerVel.scale(0.75).add(op.subtract(ownerPrev).scale(0.25));
		ownerPrev = op;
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
			else if (settled() && dh < 10.0) want = isFlying() && !groundUnder(this, 1);
			else if (roomAbove(owner) >= ROOM) want = true;
			else want = isFlying() && (dh > 6.0 || Math.abs(dy) > 3.0 || !groundUnder(this, 8));
		} else {
			want = isFlying() && !groundUnder(this, 3);
		}
		if (isInWater() || isInLava() && !fireImmune()) want = true;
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
		if (isFlying() && !level().isClientSide() && getNavigation().isDone() && getTarget() == null && running == null && tickCount - steeredAt > 2) {
			// hover gently instead of drifting
			Vec3 d = getDeltaMovement();
			setDeltaMovement(d.x * 0.9, d.y * 0.6 + Math.sin(tickCount * 0.15) * 0.008, d.z * 0.9);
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
	 * Follows its owner like a bird: flying, it circles loosely over them while they stand, keeps alongside and a little
	 * ahead while they move, and comes down beside them once they have stood still a while ({@link #settled}); farther
	 * than {@link #NEAR} it flies straight back. On foot (no room to fly) it runs after them like a dog. It teleports when
	 * left far behind (into the air beside an owner with no ground near them).
	 */
	static final class FollowGoal extends Goal {
		/** Speed modifier when it flies or has fallen behind. */
		static final double HURRY = 1.4;
		/** Closer than this, a flying dragon circles its owner. */
		static final double NEAR = 14.0;

		private final DragonPet pet;
		private LivingEntity owner;
		private int recalc, turn = 1;
		private double angle;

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
			angle = Math.atan2(pet.getZ() - owner.getZ(), pet.getX() - owner.getX());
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
			if (pet.isFlying() && pet.distanceTo(owner) < NEAR) {
				glide();
				return;
			}
			pet.getLookControl().setLookAt(owner, 10.0F, pet.getMaxHeadXRot());
			if (--recalc > 0) return;
			recalc = adjustedTickDelay(10);
			if (pet.shouldTryTeleportToOwner()) {
				// vanilla's teleport needs ground next to the owner: an owner in the air (elytra, creative flight) has
				// none, so a flying dragon far behind comes in through the air instead, and otherwise keeps flying
				pet.tryToTeleportToOwner();
				if (pet.distanceToSqr(owner) < 12.0 * 12.0) return;
				if (pet.isFlying() && pet.distanceToSqr(owner) > AIR_TELEPORT * AIR_TELEPORT && teleportInAir()) return;
			}
			double speed = pet.isFlying() || pet.distanceToSqr(owner) > 12 * 12 ? HURRY : 1.1;
			if (pet.isFlying()) {
				// past the pathfinder's reach, fly straight at them
				if (!pet.getNavigation().moveTo(owner.getX(), owner.getY() + 2.5, owner.getZ(), speed))
					pet.getMoveControl().setWantedPosition(owner.getX(), owner.getY() + 2.5, owner.getZ(), speed);
			} else pet.getNavigation().moveTo(owner, speed);
		}

		/** Steers toward its spot by the owner: straight there through open air, by a path round what's in the way. */
		private void glide() {
			Vec3 spot = wingSpot();
			Vec3 at = pet.position();
			double d = spot.distanceTo(at);
			double speed = d > 6.0 ? HURRY : Mth.clampedLerp(0.3, HURRY, d / 6.0);
			pet.steeredAt = pet.tickCount;
			Vec3 lift = new Vec3(0, pet.getBbHeight() * 0.5, 0);
			if (pet.level().clip(new ClipContext(at.add(lift), spot.add(lift), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pet)).getType() == HitResult.Type.MISS) {
				if (!pet.getNavigation().isDone()) pet.getNavigation().stop();
				pet.getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, speed);
				recalc = 0;
			} else if (--recalc <= 0) {
				recalc = 10;
				if (!pet.getNavigation().moveTo(spot.x, spot.y, spot.z, speed)) pet.getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, speed);
			}
			if (d < 3.0 && pet.distanceTo(owner) < 8.0) pet.getLookControl().setLookAt(owner, 10.0F, pet.getMaxHeadXRot());
			else pet.getLookControl().setLookAt(spot.x, spot.y + pet.getEyeHeight(), spot.z);
		}

		/**
		 * Where it wants to be now: its landing spot once the owner has stood still a while; otherwise a point on a loose,
		 * drifting circle round them (4-5.5 blocks out, 2-4 up while they stand; tighter, lower and a little ahead of them
		 * while they move), kept under whatever is over their head.
		 */
		private Vec3 wingSpot() {
			Vec3 land = pet.settled() ? pet.landSpot : null;
			if (land != null) return land.add(0.0, 0.3, 0.0);
			Vec3 o = owner.position(), v = pet.ownerVel;
			double sp = Math.sqrt(v.x * v.x + v.z * v.z), move = Mth.clamp(sp / 0.2, 0.0, 1.0);
			int t = pet.tickCount;
			if (pet.getRandom().nextInt(600) == 0) turn = -turn;
			angle += turn * Mth.lerp(move, 0.03 + 0.012 * Math.sin(t * 0.011), 0.012);
			double r = Mth.lerp(move, 4.6 + 1.0 * Math.sin(t * 0.013), 2.8);
			double h = Mth.lerp(move, 3.0 + 0.9 * Math.sin(t * 0.021), 2.3 + 0.3 * Math.sin(t * 0.05));
			h = Mth.clamp(h, 1.2, Math.max(1.2, roomAbove(owner) - pet.getBbHeight() - 0.3));
			Vec3 lead = new Vec3(v.x, 0.0, v.z).scale(10.0);
			if (lead.length() > 4.0) lead = lead.normalize().scale(4.0);
			Vec3 c = o.add(lead);
			Vec3 spot = c.add(Math.cos(angle) * r, h, Math.sin(angle) * r);
			for (int i = 0; i < 3 && !free(spot); i++) spot = spot.add(0.0, 1.0, 0.0);
			if (!free(spot)) spot = c.add(Math.cos(angle) * r * 0.5, h, Math.sin(angle) * r * 0.5);
			if (!free(spot)) spot = o.add(0.0, h, 0.0);
			return spot;
		}

		private boolean free(Vec3 at) {
			return pet.level().noCollision(pet, pet.getDimensions(pet.getPose()).makeBoundingBox(at));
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
