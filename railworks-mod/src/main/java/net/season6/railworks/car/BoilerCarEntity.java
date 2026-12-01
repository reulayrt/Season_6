package net.season6.railworks.car;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.season6.railworks.Railworks;
import net.season6.railworks.block.LitBodyBlock;
import net.season6.railworks.train.TrainCar;
import net.season6.railworks.train.Trains;

/** Extra engine power for long / heavy trains. Burns the train's fuel (from the locomotive) on every powered rail. */
public class BoilerCarEntity extends AbstractMinecart implements TrainCar {
	// Body-model points: stack top, firebox doors on both sides of the tank.
	private final EngineFx fx = new EngineFx(new double[] { 8, 23, 8 }, new double[] { 1.6, 8, 8 }, new double[] { 14.4, 8, 8 });

	public BoilerCarEntity(EntityType<?> type, Level level) {
		super(type, level);
	}

	@Override
	public double weight() {
		return 1.0;
	}

	@Override
	public double power() {
		return 3.0;
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) fx.tick(this, Boolean.TRUE.equals(getAttached(Trains.FUELED)));
	}

	@Override
	public BlockState getDefaultDisplayBlockState() {
		return Paint.apply(this, Railworks.BOILER_BODY.defaultBlockState()).setValue(LitBodyBlock.LIT, fx.lit());
	}

	@Override
	public int getDefaultDisplayOffset() {
		return 10;
	}

	@Override
	protected Item getDropItem() {
		return Railworks.BOILER_CAR_ITEM;
	}

	@Override
	public ItemStack getPickResult() {
		return new ItemStack(Railworks.BOILER_CAR_ITEM);
	}
}
