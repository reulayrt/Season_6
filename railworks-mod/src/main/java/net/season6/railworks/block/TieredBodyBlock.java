package net.season6.railworks.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** Cargo car body: tier 0-3 = 27/36/45/54 slots (taller crate stack). */
public class TieredBodyBlock extends PaintedBodyBlock {
	public static final IntegerProperty TIER = IntegerProperty.create("tier", 0, 3);

	public TieredBodyBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(TIER, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(TIER);
	}
}
