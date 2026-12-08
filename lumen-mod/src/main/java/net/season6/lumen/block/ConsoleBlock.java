package net.season6.lumen.block;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.season6.lumen.item.LightRemoteItem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.season6.lumen.Lumen;
import net.season6.lumen.net.ConsoleShowPayload;

/**
 * Light Console: a lighting desk. Right-click opens the show editor (the server sends the show); right-click
 * with a Light Remote links the remote to this console (once linked, it opens the editor); a redstone signal (rising edge)
 * starts the show from the top.
 */
public class ConsoleBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

	private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 7, 16), Block.box(0, 7, 10, 16, 11, 16));

	public ConsoleBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(ConsoleBlock::new);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, POWERED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
				.setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE_BY_FACING[state.getValue(FACING).get2DDataValue()];
	}

	private static final VoxelShape[] SHAPE_BY_FACING = new VoxelShape[4];
	static {
		// model faces north: the raised back (screen) is on the south side
		SHAPE_BY_FACING[Direction.SOUTH.get2DDataValue()] = Shapes.or(Block.box(0, 0, 0, 16, 7, 16), Block.box(0, 7, 0, 16, 11, 6));
		SHAPE_BY_FACING[Direction.WEST.get2DDataValue()] = Shapes.or(Block.box(0, 0, 0, 16, 7, 16), Block.box(10, 7, 0, 16, 11, 16));
		SHAPE_BY_FACING[Direction.NORTH.get2DDataValue()] = SHAPE;
		SHAPE_BY_FACING[Direction.EAST.get2DDataValue()] = Shapes.or(Block.box(0, 0, 0, 16, 7, 16), Block.box(0, 7, 0, 6, 11, 16));
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new ConsoleBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, Lumen.CONSOLE_BE, ConsoleBlockEntity::serverTick);
	}

	/** A Light Remote: link it to this console (its groups become this console's). Already linked: open the editor as usual. */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!(stack.getItem() instanceof LightRemoteItem) || LightRemoteItem.linkedTo(stack, level, pos)) return InteractionResult.TRY_WITH_EMPTY_HAND;
		if (!level.isClientSide()) LightRemoteItem.link(level, player, stack, pos);
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		// the server sends the whole show; the client opens the editor when it arrives
		if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof ConsoleBlockEntity console) {
			ServerPlayNetworking.send(sp, new ConsoleShowPayload(pos, console.show()));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, Orientation orientation, boolean moved) {
		boolean powered = level.hasNeighborSignal(pos);
		if (powered == state.getValue(POWERED)) return;
		level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
		if (powered && level.getBlockEntity(pos) instanceof ConsoleBlockEntity console) console.play();
	}
}
