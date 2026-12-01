package net.season6.railworks.car;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.Minecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.season6.railworks.Railworks;
import net.season6.railworks.block.LitBodyBlock;
import net.season6.railworks.train.TrainCar;
import net.season6.railworks.train.Trains;

/**
 * The engine: a rideable cart (the driver's seat) with a fuel tank. Right-click with fuel to fill it
 * (any furnace fuel; tenders top it up automatically). Each burn on a powered rail uses fuel.
 */
public class LocomotiveEntity extends Minecart implements TrainCar {
	/** Fuel in furnace ticks (coal = 1600). */
	public static final int MAX_FUEL = 64 * 1600;

	private int fuel;
	// Body-model points: stack top, firebox doors on both sides of the cab.
	private final EngineFx fx = new EngineFx(new double[] { 8, 27, -1 }, new double[] { 0.6, 7, 16 }, new double[] { 15.4, 7, 16 });

	public LocomotiveEntity(EntityType<?> type, Level level) {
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

	public int fuel() {
		return fuel;
	}

	public void addFuel(int ticks) {
		fuel = Math.min(MAX_FUEL, fuel + ticks);
	}

	/** Take fuel for a burn; false (nothing taken) if there isn't enough. */
	public boolean useFuel(int ticks) {
		if (fuel < ticks) return false;
		fuel -= ticks;
		return true;
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) fx.tick(this, Boolean.TRUE.equals(getAttached(Trains.FUELED)));
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		ItemStack stack = player.getItemInHand(hand);
		if (!player.isSecondaryUseActive() && level().fuelValues().isFuel(stack)) {
			if (level() instanceof ServerLevel level && player instanceof ServerPlayer sp) {
				int ticks = level.fuelValues().burnDuration(stack);
				if (fuel + ticks > MAX_FUEL) {
					sp.sendOverlayMessage(Component.translatable("railworks.loco.full").withStyle(ChatFormatting.YELLOW));
					return InteractionResult.SUCCESS;
				}
				addFuel(ticks);
				if (!player.getAbilities().instabuild) {
					if (stack.is(Items.LAVA_BUCKET)) player.setItemInHand(hand, new ItemStack(Items.BUCKET));
					else stack.shrink(1);
				}
				level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 0.3F, 1.2F);
				sp.sendOverlayMessage(Component.translatable("railworks.loco.fuel", String.format("%.1f", fuel / 1600.0)).withStyle(ChatFormatting.GOLD));
			}
			return InteractionResult.SUCCESS;
		}
		return super.interact(player, hand, location);
	}

	@Override
	public BlockState getDefaultDisplayBlockState() {
		return Paint.apply(this, Railworks.LOCOMOTIVE_BODY.defaultBlockState()).setValue(LitBodyBlock.LIT, fx.lit());
	}

	@Override
	public int getDefaultDisplayOffset() {
		return 10;
	}

	@Override
	protected Item getDropItem() {
		return Railworks.LOCOMOTIVE_ITEM;
	}

	@Override
	public ItemStack getPickResult() {
		return new ItemStack(Railworks.LOCOMOTIVE_ITEM);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Fuel", fuel);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		fuel = input.getIntOr("Fuel", 0);
	}
}
