package net.season6.lumen.block;

import java.util.EnumMap;
import java.util.Map;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * LED strip: a thin line along the face it's on. ROTATED = the strip runs along the model X axis
 * instead of Z (on a wall: horizontal instead of vertical). Placed along where the player looks.
 */
public class StripBlock extends LightBlock {
	public static final BooleanProperty ROTATED = BooleanProperty.create("rotated");
	private static final double[] ACROSS = { 0, 0, 6.5, 16, 1, 9.5 };

	private final Map<Direction, VoxelShape> rotatedShapes = new EnumMap<>(Direction.class);

	public StripBlock(Properties properties) {
		super(LightKind.LED_STRIP, properties);
		for (Direction d : Direction.values()) rotatedShapes.put(d, Facings.shape(ACROSS, d));
		registerDefaultState(defaultBlockState().setValue(ROTATED, false));
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(StripBlock::new);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(ROTATED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = super.getStateForPlacement(context);
		Direction face = context.getClickedFace();
		Direction look = context.getHorizontalDirection();
		boolean rotated;
		if (face.getAxis().isVertical()) rotated = look.getAxis() == Direction.Axis.X; // floor/ceiling: along the look direction
		else rotated = !context.getPlayer().isShiftKeyDown(); // walls: horizontal, sneak for vertical
		return state.setValue(ROTATED, rotated);
	}

	@Override
	protected VoxelShape shapeFor(BlockState state) {
		return state.getValue(ROTATED) ? rotatedShapes.get(state.getValue(FACING)) : super.shapeFor(state);
	}
}
