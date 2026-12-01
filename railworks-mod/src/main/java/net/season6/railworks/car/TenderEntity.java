package net.season6.railworks.car;

import net.minecraft.server.level.ServerLevel;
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
import net.season6.railworks.Railworks;
import net.season6.railworks.train.TrainCar;

/** Fuel car: 9 slots (right-click to open). The train's locomotive tops its tank up from here. */
public class TenderEntity extends AbstractMinecartContainer implements TrainCar {
	public TenderEntity(EntityType<?> type, Level level) {
		super(type, level);
	}

	@Override
	public double weight() {
		return 1.0;
	}

	/** Take one fuel item; returns its burn time in furnace ticks (0 = no fuel here). Lava buckets leave a bucket. */
	public int takeFuel(ServerLevel level) {
		for (int i = 0; i < getContainerSize(); i++) {
			ItemStack stack = getItem(i);
			if (stack.isEmpty() || !level.fuelValues().isFuel(stack)) continue;
			int ticks = level.fuelValues().burnDuration(stack);
			if (stack.is(Items.LAVA_BUCKET)) setItem(i, new ItemStack(Items.BUCKET));
			else removeItem(i, 1);
			return ticks;
		}
		return 0;
	}

	/** Fuel stored here, in furnace ticks. */
	public int storedFuel(ServerLevel level) {
		int total = 0;
		for (int i = 0; i < getContainerSize(); i++) {
			ItemStack stack = getItem(i);
			if (!stack.isEmpty()) total += level.fuelValues().burnDuration(stack) * stack.getCount();
		}
		return total;
	}

	@Override
	public int getContainerSize() {
		return 9;
	}

	@Override
	protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
		return new ChestMenu(MenuType.GENERIC_9x1, id, inventory, this, 1);
	}

	@Override
	public BlockState getDefaultDisplayBlockState() {
		return Paint.apply(this, Railworks.TENDER_BODY.defaultBlockState());
	}

	@Override
	public int getDefaultDisplayOffset() {
		return 10;
	}

	@Override
	protected Item getDropItem() {
		return Railworks.TENDER_ITEM;
	}

	@Override
	public ItemStack getPickResult() {
		return new ItemStack(Railworks.TENDER_ITEM);
	}
}
