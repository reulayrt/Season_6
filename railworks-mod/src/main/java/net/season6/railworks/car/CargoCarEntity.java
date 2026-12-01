package net.season6.railworks.car;

import net.minecraft.core.NonNullList;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.season6.railworks.Railworks;
import net.season6.railworks.block.TieredBodyBlock;
import net.season6.railworks.train.TrainCar;

/**
 * Freight car: 27 slots, +9 per upgrade (sneak + right-click with a chest) up to 54. Heavier when
 * bigger. Breaking it drops its contents and the upgrade chests.
 */
public class CargoCarEntity extends AbstractMinecartContainer implements TrainCar {
	public static final int MIN_ROWS = 3, MAX_ROWS = 6;
	private static final EntityDataAccessor<Integer> DATA_ROWS = SynchedEntityData.defineId(CargoCarEntity.class, EntityDataSerializers.INT);

	private NonNullList<ItemStack> cargo = NonNullList.withSize(MAX_ROWS * 9, ItemStack.EMPTY);

	public CargoCarEntity(EntityType<?> type, Level level) {
		super(type, level);
	}

	public int rows() {
		return entityData.get(DATA_ROWS);
	}

	/** One more row of slots (sneak + right-click with a chest). False if already at the maximum. */
	public boolean upgrade() {
		if (rows() >= MAX_ROWS) return false;
		entityData.set(DATA_ROWS, rows() + 1);
		return true;
	}

	@Override
	public double weight() {
		return 1.0 + 0.25 * (rows() - MIN_ROWS);
	}

	@Override
	public int getContainerSize() {
		return rows() * 9;
	}

	@Override
	public NonNullList<ItemStack> getItemStacks() {
		return cargo;
	}

	@Override
	public void clearItemStacks() {
		cargo = NonNullList.withSize(MAX_ROWS * 9, ItemStack.EMPTY);
	}

	@Override
	protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
		MenuType<ChestMenu> type = switch (rows()) {
			case 4 -> MenuType.GENERIC_9x4;
			case 5 -> MenuType.GENERIC_9x5;
			case 6 -> MenuType.GENERIC_9x6;
			default -> MenuType.GENERIC_9x3;
		};
		return new ChestMenu(type, id, inventory, this, rows());
	}

	@Override
	public void destroy(ServerLevel level, DamageSource source) {
		super.destroy(level, source);
		int chests = rows() - MIN_ROWS;
		if (chests > 0) spawnAtLocation(level, new ItemStack(Items.CHEST, chests));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_ROWS, MIN_ROWS);
	}

	@Override
	public BlockState getDefaultDisplayBlockState() {
		return Paint.apply(this, Railworks.CARGO_BODY.defaultBlockState()).setValue(TieredBodyBlock.TIER, rows() - MIN_ROWS);
	}

	@Override
	public int getDefaultDisplayOffset() {
		return 10;
	}

	@Override
	protected Item getDropItem() {
		return Railworks.CARGO_CAR_ITEM;
	}

	@Override
	public ItemStack getPickResult() {
		return new ItemStack(Railworks.CARGO_CAR_ITEM);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Rows", rows());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		entityData.set(DATA_ROWS, Math.clamp(input.getIntOr("Rows", MIN_ROWS), MIN_ROWS, MAX_ROWS));
		super.readAdditionalSaveData(input);
	}
}
