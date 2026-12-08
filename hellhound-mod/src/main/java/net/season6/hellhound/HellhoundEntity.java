package net.season6.hellhound;

import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.NonTameRandomTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariant;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;

/**
 * A wolf from the Nether. Everything a tamed wolf does (sit, follow, fight for its owner, collar, body
 * armor, breeding) comes from {@link Wolf}; on top of that it is fire immune, bigger and tougher, every
 * bite sets the target on fire for {@value #FIRE_SECONDS} s (Fire Aspect I, wild or tamed), wild ones hunt
 * baby piglins and hoglins, and they howl (an echoing {@link Hellhounds#HOWL}; nearby pack members join in).
 * Neutral to players like a wolf: only a player who hurts one gets attacked (the pack joins, Wolf's
 * {@code HurtByTargetGoal} alerts other hellhounds). Tamed with {@link Hellhounds#TAMING_ITEMS} (blaze rods,
 * 1 in 3), fed and bred with {@link Hellhounds#FOOD} (raw porkchops). Bones do nothing.
 */
public class HellhoundEntity extends Wolf {
	/** Fire Aspect I sets the target on fire for 4 seconds. */
	public static final float FIRE_SECONDS = 4.0F;
	public static final double WILD_HEALTH = 20.0, TAME_HEALTH = 40.0;
	/** Of its ambient sounds (one every ~4-8 s), 1 in this many is a howl (so a hound howls every few minutes). */
	public static final int WILD_HOWL_ODDS = 40, TAME_HOWL_ODDS = 120;
	/** Pack members within this many blocks join a howl, 0.5-2.5 s later. */
	public static final double CHORUS_RANGE = 32.0;
	/** Ambient howls: at most one per this many ticks (45 s). Battle howls (provoked, starting a hunt) wait
	 * {@link #BATTLE_HOWL_GAP} (15 s), so a long chase doesn't keep re-howling. */
	public static final int HOWL_COOLDOWN = 900, BATTLE_HOWL_GAP = 300;

	private long lastHowl = Long.MIN_VALUE / 2;
	private int howlIn = -1;

	private static final Identifier WILD = texture("hellhound"), TAME = texture("hellhound_tame"), ANGRY = texture("hellhound_angry"),
			WILD_BABY = texture("hellhound_baby"), TAME_BABY = texture("hellhound_tame_baby"), ANGRY_BABY = texture("hellhound_angry_baby");

	public HellhoundEntity(EntityType<? extends Wolf> type, Level level) {
		super(type, level);
		// fire immune: fire is just ground (lava stays avoided, like any land mob)
		setPathfindingMalus(PathType.FIRE, 0.0F);
		setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR, 0.0F);
	}

	private static Identifier texture(String name) {
		return Hellhounds.id("textures/entity/hellhound/" + name + ".png");
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Wolf.createAttributes()
				.add(Attributes.MAX_HEALTH, WILD_HEALTH)
				.add(Attributes.MOVEMENT_SPEED, 0.32)
				.add(Attributes.ATTACK_DAMAGE, 4.0)
				.add(Attributes.FOLLOW_RANGE, 24.0)
				.add(Attributes.SCALE, 1.15);
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		// players: only when provoked (Wolf's HurtByTargetGoal + anger). Prey: wild only, like a wolf hunting sheep
		targetSelector.addGoal(5, new NonTameRandomTargetGoal<>(this, LivingEntity.class, true, (target, level) -> isPrey(target)));
	}

	/** Hoglins (any age) and baby piglins; zombified piglins are left alone. */
	public static boolean isPrey(LivingEntity target) {
		return target.is(Hellhounds.PREY) || target.isBaby() && target.is(Hellhounds.BABY_PREY);
	}

	/** Fire Aspect I on every bite. */
	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) target.igniteForSeconds(FIRE_SECONDS);
		return hit;
	}

	/** Any armor made for wolves fits: vanilla wolf armor and Pet Armor's tiers (both allow {@code minecraft:wolf}). */
	@Override
	public boolean isEquippableInSlot(ItemStack stack, EquipmentSlot slot) {
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (slot == EquipmentSlot.BODY && equippable != null && equippable.slot() == EquipmentSlot.BODY
				&& equippable.canBeEquippedBy(EntityTypes.WOLF.builtInRegistryHolder())) return canUseSlot(slot);
		return super.isEquippableInSlot(stack, slot);
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!isTame()) {
			if (stack.is(Hellhounds.TAMING_ITEMS)) {
				if (isAngry()) return InteractionResult.PASS;
				if (level().isClientSide()) return InteractionResult.SUCCESS;
				stack.consume(1, player);
				tryToTame(player);
				return InteractionResult.SUCCESS_SERVER;
			}
			// Wolf would tame on a bone
			if (stack.is(Items.BONE)) return InteractionResult.PASS;
		}
		return super.mobInteract(player, hand);
	}

	private void tryToTame(Player player) {
		if (random.nextInt(3) == 0) {
			tame(player);
			stopBeingAngry();
			navigation.stop();
			setTarget(null);
			setOrderedToSit(true);
			level().broadcastEntityEvent(this, (byte) 7);
			howl();
		} else {
			level().broadcastEntityEvent(this, (byte) 6);
		}
	}

	@Override
	protected void applyTamingSideEffects() {
		AttributeInstance health = getAttribute(Attributes.MAX_HEALTH);
		if (health == null) return;
		if (isTame()) {
			health.setBaseValue(TAME_HEALTH);
			setHealth((float) TAME_HEALTH);
		} else {
			health.setBaseValue(WILD_HEALTH);
		}
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(Hellhounds.FOOD);
	}

	/** Only with another hellhound (Wolf would accept any wolf; the other side is {@code WolfMixin}). */
	@Override
	public boolean canMate(Animal other) {
		return other instanceof HellhoundEntity && super.canMate(other);
	}

	@Override
	public Wolf getBreedOffspring(ServerLevel level, AgeableMob partner) {
		HellhoundEntity pup = Hellhounds.HELLHOUND.create(level, EntitySpawnReason.BREEDING);
		if (pup == null) return null;
		if (isTame()) {
			pup.setOwnerReference(getOwnerReference());
			pup.setTame(true, true);
			DyeColor collar = partner instanceof Wolf other ? DyeColor.getMixedColor(level, getCollarColor(), other.getCollarColor()) : getCollarColor();
			pup.setComponent(DataComponents.WOLF_COLLAR, collar);
		}
		pup.useHellhoundSounds();
		return pup;
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData groupData) {
		SpawnGroupData data = super.finalizeSpawn(level, difficulty, reason, groupData);
		useHellhoundSounds();
		return data;
	}

	// ---- howling (server side) ----------------------------------------------------------------------

	/** Now and then an ambient sound is a howl instead (never while angry: then it growls). */
	@Override
	public void playAmbientSound() {
		if (level() instanceof ServerLevel && !isAngry() && random.nextInt(isTame() ? TAME_HOWL_ODDS : WILD_HOWL_ODDS) == 0 && startHowl(HOWL_COOLDOWN)) return;
		super.playAmbientSound();
	}

	/** A wild hellhound that starts a hunt or a fight (provoked, prey) calls its pack with a howl. */
	@Override
	public void setTarget(LivingEntity target) {
		boolean started = target != null && getTarget() == null;
		super.setTarget(target);
		if (started && !isTame() && level() instanceof ServerLevel) startHowl(BATTLE_HOWL_GAP);
	}

	/** Howls and gets the hellhounds around it (wild with wild, tamed with the same owner) to join in. */
	private boolean startHowl(int gap) {
		long now = level().getGameTime();
		if (now - lastHowl < gap || howlIn >= 0) return false;
		howl();
		for (HellhoundEntity other : level().getEntitiesOfClass(HellhoundEntity.class, getBoundingBox().inflate(CHORUS_RANGE), h -> h != this && h.isAlive()
				&& h.isTame() == isTame() && (!isTame() || Objects.equals(h.getOwnerReference(), getOwnerReference())))) {
			if (now - other.lastHowl >= gap && other.howlIn < 0) other.howlIn = 10 + random.nextInt(40);
		}
		return true;
	}

	private void howl() {
		lastHowl = level().getGameTime();
		ambientSoundTime = -getAmbientSoundInterval() * 2; // no bark right over the howl
		playSound(Hellhounds.HOWL, 1.0F, isBaby() ? 1.35F + random.nextFloat() * 0.1F : 0.92F + random.nextFloat() * 0.16F);
	}

	/** The growly "angry" wolf voice, pitched down. */
	void useHellhoundSounds() {
		registryAccess().lookupOrThrow(Registries.WOLF_SOUND_VARIANT).get(WolfSoundVariants.ANGRY)
				.ifPresent(sounds -> setComponent(DataComponents.WOLF_SOUND_VARIANT, (Holder<WolfSoundVariant>) sounds));
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * 0.75F;
	}

	@Override
	public Identifier getTexture() {
		boolean baby = isBaby();
		if (isTame()) return baby ? TAME_BABY : TAME;
		if (isAngry()) return baby ? ANGRY_BABY : ANGRY;
		return baby ? WILD_BABY : WILD;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		Level level = level();
		if (!level.isClientSide()) {
			if (howlIn >= 0 && --howlIn < 0 && isAlive()) howl();
			return;
		}
		// smouldering fur; more of it while angry
		if (random.nextInt(isAngry() ? 2 : 6) == 0)
			level.addParticle(ParticleTypes.SMOKE, getRandomX(0.6), getRandomY(), getRandomZ(0.6), 0.0, 0.02, 0.0);
		if (random.nextInt(40) == 0)
			level.addParticle(ParticleTypes.SMALL_FLAME, getRandomX(0.5), getY() + getBbHeight() * 0.7, getRandomZ(0.5), 0.0, 0.01, 0.0);
	}

	/** Wild hellhounds come and go like monsters (see {@link HellhoundSpawner}); tamed ones stay (Wolf: never). */
	@Override
	public boolean removeWhenFarAway(double distanceSqr) {
		return !isTame();
	}

	/** On the ground, not on a fungus cap (wart blocks, shroomlight) and not on blocks no mob spawns on. */
	public static boolean checkSpawnRules(EntityType<HellhoundEntity> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		BlockState below = level.getBlockState(pos.below());
		return !below.is(BlockTags.WART_BLOCKS) && !below.is(Blocks.SHROOMLIGHT) && checkMobSpawnRules(type, level, reason, pos, random);
	}
}
