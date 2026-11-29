package net.season6.explosives;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A thrown grenade: flies like a snowball, but bounces off blocks and mobs instead of breaking,
 * rolls to a stop, and explodes {@link ExplosiveTier#GRENADE}'s fuse (5 s) after the throw. No
 * lighting needed.
 */
public class GrenadeEntity extends Projectile implements ItemSupplier {
	private static final double GRAVITY = 0.05;
	private int fuse = ExplosiveTier.GRENADE.fuse();

	public GrenadeEntity(EntityType<? extends GrenadeEntity> type, Level level) {
		super(type, level);
	}

	public GrenadeEntity(Level level, LivingEntity owner) {
		this(Explosives.GRENADE_ENTITY, level);
		this.setOwner(owner);
		this.setPos(owner.getX(), owner.getEyeY() - 0.1F, owner.getZ());
	}

	public GrenadeEntity(Level level, double x, double y, double z) {
		this(Explosives.GRENADE_ENTITY, level);
		this.setPos(x, y, z);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {}

	@Override
	public ItemStack getItem() {
		return new ItemStack(Explosives.GRENADE);
	}

	@Override
	protected double getDefaultGravity() {
		return GRAVITY;
	}

	@Override
	public void tick() {
		super.tick();
		Vec3 motion = this.getDeltaMovement().add(0.0, -GRAVITY, 0.0);

		// Bounce off living things in the way (not the thrower right after the throw).
		Vec3 from = this.position();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(this.level(), this, from, from.add(motion),
				this.getBoundingBox().expandTowards(motion).inflate(0.3), this::canHitEntity);
		if (hit != null && hit.getEntity() instanceof LivingEntity) {
			motion = motion.scale(-0.3);
			this.playBounce(motion.length());
		}

		Vec3 before = this.position();
		this.setDeltaMovement(motion);
		this.move(MoverType.SELF, motion);
		// An axis hit a block if we moved less along it than asked (same test vanilla uses).
		Vec3 moved = this.position().subtract(before);
		double bx = motion.x, by = motion.y, bz = motion.z;
		boolean bounced = false;
		if (this.horizontalCollision) {
			if (Math.abs(moved.x - motion.x) > 1.0E-6) { bx = -motion.x * 0.45; bounced = Math.abs(motion.x) > 0.05; }
			if (Math.abs(moved.z - motion.z) > 1.0E-6) { bz = -motion.z * 0.45; bounced |= Math.abs(motion.z) > 0.05; }
		}
		if (this.verticalCollision) {
			if (Math.abs(motion.y) > 0.12) {
				by = -motion.y * 0.4;
				bounced = true;
			} else {
				by = 0.0;
			}
			if (this.onGround()) {
				bx *= 0.75;
				bz *= 0.75;
			}
		}
		if (bounced) this.playBounce(Math.abs(motion.y) + Math.abs(motion.x) + Math.abs(motion.z));
		double drag = this.isInWater() ? 0.8 : 0.99;
		this.setDeltaMovement(bx * drag, by * drag, bz * drag);

		if (this.level().isClientSide()) {
			this.level().addParticle(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.15, this.getZ(), 0.0, 0.02, 0.0);
			if (fuse < 30 && fuse % 3 == 0) {
				this.level().addParticle(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + 0.2, this.getZ(), 0.0, 0.1, 0.0);
			}
		}
		if (--fuse <= 0) {
			this.discard();
			if (this.level() instanceof ServerLevel level && level.getGameRules().get(GameRules.TNT_EXPLODES)) {
				BigExplosion.detonate(level, this, this.position().add(0.0, 0.1, 0.0), ExplosiveTier.GRENADE);
			}
		}
	}

	private void playBounce(double speed) {
		if (speed > 0.15 && !this.level().isClientSide()) {
			this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL,
					(float) Math.min(1.0, speed), 1.4F + this.random.nextFloat() * 0.3F);
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return super.canHitEntity(entity) && !(entity instanceof GrenadeEntity);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putShort("fuse", (short) fuse);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		fuse = input.getShortOr("fuse", (short) ExplosiveTier.GRENADE.fuse());
	}
}
