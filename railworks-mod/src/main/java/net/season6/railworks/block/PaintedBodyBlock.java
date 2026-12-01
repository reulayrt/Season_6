package net.season6.railworks.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.season6.railworks.car.Paint;

/**
 * Model drawn inside a train car (like the furnace in a furnace minecart). Never placed, no item.
 * body / trim = the car's livery (multipart blockstate picks the coloured parts).
 */
public class PaintedBodyBlock extends Block {
	public static final EnumProperty<Paint> BODY = EnumProperty.create("body", Paint.class);
	public static final EnumProperty<Paint> TRIM = EnumProperty.create("trim", Paint.class);

	public PaintedBodyBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(BODY, Paint.NONE).setValue(TRIM, Paint.NONE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BODY, TRIM);
	}
}
