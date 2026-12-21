package net.season6.dragons.pet;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.season6.dragons.Dragons;

/**
 * A dragon egg placed in the world (one block per kind). It hatches after {@link PetEggBlockEntity#HATCH_TICKS} of
 * warmth: heat for fire eggs, ice or snow for Glacius, a lightning rod for Mythrax ({@link PetEggBlockEntity#warm}).
 * Right-click shows how far along it is. Broken, it drops itself with its genes (loot table {@code copy_components}).
 */
public class PetEggBlock extends BaseEntityBlock {
	public static final MapCodec<PetEggBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			PetKind.CODEC.fieldOf("kind").forGetter(b -> b.kind), propertiesCodec()).apply(i, PetEggBlock::new));
	private static final VoxelShape SHAPE = Shapes.or(Block.box(5, 0, 5, 11, 1, 11), Block.box(4, 1, 4, 12, 6, 12),
			Block.box(4.5, 6, 4.5, 11.5, 8, 11.5), Block.box(5, 8, 5, 11, 10, 11), Block.box(6, 10, 6, 10, 11, 10));

	public final PetKind kind;

	public PetEggBlock(PetKind kind, Properties properties) {
		super(properties);
		this.kind = kind;
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return CODEC;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new PetEggBlockEntity(pos, state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof PetEggBlockEntity egg) egg.placedBy(placer);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		if (level.getBlockEntity(pos) instanceof PetEggBlockEntity egg) player.sendOverlayMessage(egg.status());
		return InteractionResult.SUCCESS_SERVER;
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, Pets.EGG_BE, (l, p, s, be) -> be.serverTick((ServerLevel) l));
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (!(level.getBlockEntity(pos) instanceof PetEggBlockEntity egg) || !egg.isWarm()) return;
		double x = pos.getX() + 0.5, y = pos.getY() + 0.35, z = pos.getZ() + 0.5;
		if (random.nextInt(3) != 0) return;
		double dx = random.nextGaussian() * 0.2, dz = random.nextGaussian() * 0.2;
		switch (kind.element) {
			case FROST -> level.addParticle(Dragons.FROST_GLINT, x + dx, y + random.nextDouble() * 0.4, z + dz, 0, 0.01, 0);
			case STORM -> level.addParticle(Dragons.SPARK, x + dx, y + random.nextDouble() * 0.4, z + dz, dx * 0.2, 0.05, dz * 0.2);
			case VOID -> level.addParticle(random.nextBoolean() ? ParticleTypes.REVERSE_PORTAL : Dragons.VOID_MOTE, x + dx, y + random.nextDouble() * 0.4, z + dz, 0, 0.02, 0);
			default -> level.addParticle(random.nextBoolean() ? ParticleTypes.SMALL_FLAME : Dragons.EMBER, x + dx, y + random.nextDouble() * 0.3, z + dz, 0, 0.01, 0);
		}
		if (egg.progress() > 0.85F && random.nextInt(4) == 0)
			level.addParticle(ParticleTypes.ITEM_SNOWBALL, x + dx, y + 0.3, z + dz, 0, 0.05, 0);
	}

	/** Shown when right-clicking an egg item's block or in its tooltip. */
	static Component warmthHint(PetKind kind) {
		return Component.translatable("dragons.egg.needs." + kind.element.name().toLowerCase(java.util.Locale.ROOT));
	}
}
