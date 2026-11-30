package net.season6.angling.well;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.season6.angling.Angling;

/**
 * A water tank that rides in a boat's back seat (any boat or raft with a free seat; Seaworthy tiers
 * too, they are vanilla boats). A live catch landed while STANDING on that boat goes into the tank
 * (saved as entity NBT) instead of flopping on deck; sitting in the boat still gives boat items.
 * Right-click (not holding a rod): show contents. Sneak + right-click: release the last fish into the
 * water beside the boat. Punch (empty tank): take it off. Boat gone: the tank drops and frees its fish.
 */
public class LiveWellEntity extends Entity {
	public static final int CAPACITY = 4;
	private static final EntityDataAccessor<Integer> FISH_COUNT = SynchedEntityData.defineId(LiveWellEntity.class, EntityDataSerializers.INT);

	private final List<CompoundTag> fish = new ArrayList<>();

	public LiveWellEntity(EntityType<?> type, Level level) {
		super(type, level);
	}

	/** The tank on the boat the player is standing on (not riding), if any. */
	public static LiveWellEntity standingOn(Player player) {
		if (player.isPassenger()) return null;
		AABB around = player.getBoundingBox().inflate(0.5, 0.8, 0.5);
		for (AbstractBoat boat : player.level().getEntitiesOfClass(AbstractBoat.class, around)) {
			AABB box = boat.getBoundingBox();
			if (player.getY() < box.minY - 0.1 || player.getY() > box.maxY + 0.6) continue;
			for (Entity passenger : boat.getPassengers()) if (passenger instanceof LiveWellEntity well) return well;
		}
		return null;
	}

	public int count() {
		return entityData.get(FISH_COUNT);
	}

	public boolean full() {
		return fish.size() >= CAPACITY;
	}

	/** Put a (just spawned) creature in the tank. False = didn't fit / couldn't be saved; the creature is left alone. */
	public boolean store(ServerLevel level, Entity caught) {
		if (full()) return false;
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		if (!caught.save(out)) return false;
		fish.add(out.buildResult());
		sync();
		caught.discard();
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.BUCKET_EMPTY_FISH, SoundSource.NEUTRAL, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.6, getZ(), 20, 0.3, 0.05, 0.3, 0.1);
		return true;
	}

	public Component nameOf(int index) {
		ValueInput in = TagValueInput.create(ProblemReporter.DISCARDING, level().registryAccess(), fish.get(index));
		return EntityType.by(in).map(EntityType::getDescription).orElse(Component.literal("?"));
	}

	public Component contents() {
		Component header = Component.translatable("item.angling.live_well").append(" (" + fish.size() + "/" + CAPACITY + ")");
		if (fish.isEmpty()) return header.copy().append(": ").append(Component.translatable("angling.well.empty")).withStyle(ChatFormatting.AQUA);
		var line = header.copy().append(": ");
		for (int i = 0; i < fish.size(); i++) {
			if (i > 0) line.append(", ");
			line.append(nameOf(i));
		}
		return line.withStyle(ChatFormatting.AQUA);
	}

	/** Let one fish out into the water beside the boat. */
	private void release(ServerLevel level, int index) {
		CompoundTag tag = fish.remove(index);
		sync();
		Vec3 spot = releaseSpot(level);
		Entity entity = EntityType.loadEntityRecursive(tag, level, new EntitySpawnRequest(EntitySpawnReason.LOAD, true), e -> {
			e.snapTo(spot.x, spot.y, spot.z, e.getYRot(), e.getXRot());
			return e;
		});
		if (entity == null) return;
		entity.setUUID(UUID.randomUUID());
		entity.setDeltaMovement(Vec3.ZERO);
		level.addFreshEntityWithPassengers(entity);
		level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.BUCKET_EMPTY_FISH, SoundSource.NEUTRAL, 1.0F, 0.9F);
		level.sendParticles(ParticleTypes.SPLASH, spot.x, spot.y + 0.5, spot.z, 25, 0.5, 0.1, 0.5, 0.1);
	}

	/** Two blocks to the boat's right, in the water there if there is any. */
	private Vec3 releaseSpot(ServerLevel level) {
		Entity boat = getVehicle();
		Vec3 base = boat != null ? boat.position() : position();
		float yaw = boat != null ? boat.getYRot() : getYRot();
		Vec3 side = Vec3.directionFromRotation(0.0F, yaw + 90.0F).scale(2.0);
		Vec3 at = base.add(side);
		BlockPos column = BlockPos.containing(at);
		for (int dy = 1; dy >= -4; dy--) {
			BlockPos pos = column.above(dy);
			if (level.getFluidState(pos).is(FluidTags.WATER)) return new Vec3(at.x, pos.getY() + 0.1, at.z);
		}
		return at;
	}

	/** Take the tank off (or it fell off): drop the item and free everything inside. */
	private void popOff(ServerLevel level, boolean dropItem) {
		while (!fish.isEmpty()) release(level, fish.size() - 1);
		if (dropItem) spawnAtLocation(level, new ItemStack(Angling.LIVE_WELL));
		discard();
	}

	private void sync() {
		entityData.set(FISH_COUNT, fish.size());
	}

	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel level) {
			// The boat broke / was picked up / threw its passengers off.
			if (!isPassenger() && tickCount > 2) popOff(level, true);
		} else if (count() > 0 && random.nextInt(6) == 0) {
			level().addParticle(ParticleTypes.BUBBLE_POP, getX() + (random.nextDouble() - 0.5) * 0.6, getY() + 0.55, getZ() + (random.nextDouble() - 0.5) * 0.6, 0.0, 0.02, 0.0);
		}
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
		// Holding a rod: let it cast / reel as usual.
		if (player.getItemInHand(hand).getItem() instanceof FishingRodItem) return InteractionResult.PASS;
		if (!(level() instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
		if (player.isShiftKeyDown() && !fish.isEmpty()) {
			Component name = nameOf(fish.size() - 1);
			release(level, fish.size() - 1);
			sp.sendOverlayMessage(Component.translatable("angling.well.released", name, fish.size(), CAPACITY).withStyle(ChatFormatting.AQUA));
		} else {
			sp.sendOverlayMessage(contents());
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (isRemoved() || !(source.getEntity() instanceof Player player)) return false;
		if (!fish.isEmpty()) {
			if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.translatable("angling.well.not_empty").withStyle(ChatFormatting.RED));
			return false;
		}
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.WOOD_BREAK, SoundSource.NEUTRAL, 1.0F, 1.0F);
		popOff(level, !player.getAbilities().instabuild);
		return true;
	}

	@Override
	public boolean isPickable() {
		return !isRemoved();
	}

	@Override
	public ItemStack getPickResult() {
		return new ItemStack(Angling.LIVE_WELL);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(FISH_COUNT, 0);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		ValueOutput.TypedOutputList<CompoundTag> list = out.list("Fish", CompoundTag.CODEC);
		for (CompoundTag tag : fish) list.add(tag);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		fish.clear();
		for (CompoundTag tag : in.listOrEmpty("Fish", CompoundTag.CODEC)) fish.add(tag);
		sync();
	}
}
