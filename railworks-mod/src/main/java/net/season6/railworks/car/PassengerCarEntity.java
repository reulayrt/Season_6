package net.season6.railworks.car;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.Minecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.season6.railworks.Railworks;
import net.season6.railworks.train.TrainCar;

/** Coach with two seats (front and back bench). */
public class PassengerCarEntity extends Minecart implements TrainCar {
	public static final int SEATS = 2;

	public PassengerCarEntity(EntityType<?> type, Level level) {
		super(type, level);
	}

	@Override
	public double weight() {
		return 1.0;
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return getPassengers().size() < SEATS;
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (player.isSecondaryUseActive() || getPassengers().size() >= SEATS || hasPassenger(player)) return InteractionResult.PASS;
		if (!level().isClientSide()) return player.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
		return InteractionResult.SUCCESS;
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		Vec3 base = super.getPassengerAttachmentPoint(passenger, dimensions, scale);
		int seat = getPassengers().indexOf(passenger);
		if (getPassengers().size() < 2 || seat < 0) return base;
		// Cart yaw: yRot = 180 - atan2(dz, dx), so the travel axis is (-cos yRot, sin yRot).
		double rad = Math.toRadians(getYRot());
		double along = seat == 0 ? 0.28 : -0.28;
		return base.add(-Math.cos(rad) * along, 0.0, Math.sin(rad) * along);
	}

	@Override
	public BlockState getDefaultDisplayBlockState() {
		return Paint.apply(this, Railworks.PASSENGER_BODY.defaultBlockState());
	}

	@Override
	public int getDefaultDisplayOffset() {
		return 6;
	}

	@Override
	protected Item getDropItem() {
		return Railworks.PASSENGER_CAR_ITEM;
	}

	@Override
	public ItemStack getPickResult() {
		return new ItemStack(Railworks.PASSENGER_CAR_ITEM);
	}
}
