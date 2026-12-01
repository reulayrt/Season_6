package net.season6.railworks.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Station rail (straight only): a cart or train that reaches it stops, waits {@link #SECONDS} (right-click
 * to cycle 5/10/20/30 s) and is sent off again the way it came. While a redstone signal reaches the
 * rail it keeps waiting (signals / manual departure). The stop logic lives in {@code Stations}.
 */
public class StationRailBlock extends BaseRailBlock {
	public static final MapCodec<StationRailBlock> CODEC = simpleCodec(StationRailBlock::new);
	public static final EnumProperty<RailShape> SHAPE = BlockStateProperties.RAIL_SHAPE_STRAIGHT;
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	public static final IntegerProperty DELAY = IntegerProperty.create("delay", 0, 3);
	public static final int[] SECONDS = { 5, 10, 20, 30 };

	public StationRailBlock(Properties properties) {
		super(true, properties);
		registerDefaultState(stateDefinition.any().setValue(SHAPE, RailShape.NORTH_SOUTH).setValue(POWERED, false)
				.setValue(DELAY, 1).setValue(WATERLOGGED, false));
	}

	public static int seconds(BlockState state) {
		return SECONDS[state.getValue(DELAY)];
	}

	@Override
	protected MapCodec<? extends BaseRailBlock> codec() {
		return CODEC;
	}

	@Override
	public EnumProperty<RailShape> getShapeProperty() {
		return SHAPE;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(SHAPE, POWERED, DELAY, WATERLOGGED);
	}

	@Override
	protected void updateState(BlockState state, Level level, BlockPos pos, Block neighbor) {
		boolean powered = level.hasNeighborSignal(pos);
		if (powered != state.getValue(POWERED)) level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_ALL);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		BlockState next = state.cycle(DELAY);
		level.setBlock(pos, next, Block.UPDATE_ALL);
		level.playSound(null, pos, SoundEvents.COMPARATOR_CLICK, SoundSource.BLOCKS, 0.5F, 0.9F + 0.1F * next.getValue(DELAY));
		if (player instanceof ServerPlayer sp) {
			sp.sendOverlayMessage(Component.translatable("railworks.station.delay", seconds(next)).withStyle(ChatFormatting.AQUA));
		}
		return InteractionResult.SUCCESS;
	}
}
