package net.season6.lumen.block;

import java.util.EnumMap;
import java.util.Map;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.season6.lumen.Lumen;
import net.season6.lumen.light.LightColor;

/**
 * A light: points away from the face it was placed on (FACING; bulbs and moving heads only up / down),
 * emits a fixed light level (LEVEL, from its brightness; the colour animation is drawn, not lit).
 * Right-click with a dye: that colour. The Light Remote sets everything else.
 */
public class LightBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
	public static final IntegerProperty LEVEL = BlockStateProperties.LEVEL;

	public final LightKind kind;
	private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

	public LightBlock(LightKind kind, Properties properties) {
		super(properties.lightLevel(state -> state.getValue(LEVEL)));
		this.kind = kind;
		for (Direction d : Direction.values()) shapes.put(d, Facings.shape(kind.box, d));
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(LEVEL, kind.maxLight));
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(p -> new LightBlock(kind, p));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, LEVEL);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction face = context.getClickedFace();
		if (kind == LightKind.BULB || kind == LightKind.MOVING_HEAD) face = face == Direction.DOWN ? Direction.DOWN : Direction.UP;
		return defaultBlockState().setValue(FACING, face).setValue(LEVEL, kind.defaults().lightLevel(kind.maxLight));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return shapeFor(state);
	}

	protected VoxelShape shapeFor(BlockState state) {
		return shapes.get(state.getValue(FACING));
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LightBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() && kind == LightKind.FOG_MACHINE ? createTickerHelper(type, Lumen.LIGHT_BE, LightBlockEntity::clientTick) : null;
	}

	/** Dye: the light's first colour. */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		DyeColor dye = stack.get(DataComponents.DYE);
		if (dye == null || !(level.getBlockEntity(pos) instanceof LightBlockEntity light)) return InteractionResult.TRY_WITH_EMPTY_HAND;
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		int color = LightColor.ofDye(dye);
		if (light.settings().colorA() == color) return InteractionResult.SUCCESS;
		light.apply(light.settings().withColorA(color));
		if (!player.getAbilities().instabuild) stack.shrink(1);
		level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("lumen.dyed", LightColor.hex(color)));
		return InteractionResult.SUCCESS;
	}
}
