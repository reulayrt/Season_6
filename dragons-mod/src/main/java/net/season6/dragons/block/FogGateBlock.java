package net.season6.dragons.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.season6.dragons.DragonKind;
import net.season6.dragons.arena.Fights;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * The golden mist at a lair entrance, one block per dragon ({@code dragons:<id>_fog_gate}; a block-state property
 * would need at least two dragons). Walking into it takes you into that dragon's arena ({@link Fights#enterGate});
 * inside an arena it is the way out once the fight is over. {@code facing} points to the outside (where players come
 * from and are sent back to). Unbreakable, no drops, no collision; it glows and drifts gold specks.
 */
public class FogGateBlock extends HorizontalDirectionalBlock {
	public static final MapCodec<FogGateBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			StringRepresentable.fromEnum(DragonKind::values).fieldOf("dragon").forGetter(b -> b.kind),
			propertiesCodec()).apply(i, FogGateBlock::new));
	private static final DustParticleOptions GOLD = new DustParticleOptions(0xFFD873, 1.4F);

	public final DragonKind kind;

	public FogGateBlock(DragonKind kind, BlockBehaviour.Properties props) {
		super(props);
		this.kind = kind;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
	}

	/** {@code kind}'s mist, {@code facing} = towards the outside. */
	public static BlockState state(DragonKind kind, Direction facing) {
		return kind.gate().defaultBlockState().setValue(FACING, facing);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(FACING);
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return Shapes.empty();
	}

	@Override
	protected boolean skipRendering(BlockState state, BlockState neighbour, Direction dir) {
		return neighbour.is(this) || super.skipRendering(state, neighbour, dir);
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
		if (level instanceof ServerLevel sl && entity instanceof ServerPlayer player)
			Fights.touchGate(sl, pos, state, player);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(3) != 0) return;
		double x = pos.getX() + random.nextDouble(), y = pos.getY() + random.nextDouble(), z = pos.getZ() + random.nextDouble();
		level.addParticle(GOLD, x, y, z, 0, 0.02, 0);
		if (random.nextInt(4) == 0) level.addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD, x, y, z, 0, 0.01, 0);
	}
}
