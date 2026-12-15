package net.season6.dragons.block;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.season6.dragons.Dragons;

/**
 * Dragon fire on the ground ({@code dragons:dragon_fire}): tall flames (vanilla's fire textures on a taller model),
 * light 15, no collision, can't be targeted or broken. Burns until the time it was lit for runs out, then goes out by
 * itself (a scheduled tick checks {@link #EXPIRY}; after a restart there's no entry and it goes out at once). Purely a
 * look and a light: the bosses hurt players standing in their burning patches themselves.
 */
public class DragonFireBlock extends Block {
	/** Per level: block position → game time it goes out. */
	private static final Map<ServerLevel, Map<Long, Long>> EXPIRY = new WeakHashMap<>();

	public DragonFireBlock(Properties props) {
		super(props);
	}

	/**
	 * Lights dragon fire at pos for {@code ticks} (extends fire already burning there). Only in air above a block with a
	 * sturdy top face. Returns whether it burns there now.
	 */
	public static boolean ignite(ServerLevel level, BlockPos pos, int ticks) {
		BlockState here = level.getBlockState(pos);
		boolean burning = here.is(Dragons.FIRE_BLOCK);
		if (!burning) {
			if (!here.isAir() || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return false;
			if (!level.setBlock(pos, Dragons.FIRE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS)) return false;
		}
		long until = level.getGameTime() + ticks;
		Map<Long, Long> m = EXPIRY.computeIfAbsent(level, l -> new HashMap<>());
		Long was = m.get(pos.asLong());
		if (was == null || was < until) m.put(pos.asLong(), until);
		if (!burning) level.scheduleTick(pos, Dragons.FIRE_BLOCK, ticks);
		return true;
	}

	/** Lights the floor in a disc of radius r around c (searching a block up and down for the floor). */
	public static int igniteDisc(ServerLevel level, Vec3 c, double r, int ticks, RandomSource random) {
		int n = 0;
		int ri = (int) Math.ceil(r);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int y0 = (int) Math.floor(c.y + 0.25);
		for (int dx = -ri; dx <= ri; dx++) {
			for (int dz = -ri; dz <= ri; dz++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				// ragged edge: the outer ring only partly
				if (d > r + 0.3 || d > r - 0.6 && random.nextFloat() < 0.45F) continue;
				int x = (int) Math.floor(c.x) + dx, z = (int) Math.floor(c.z) + dz;
				for (int y = y0 + 1; y >= y0 - 2; y--) {
					p.set(x, y, z);
					BlockState s = level.getBlockState(p);
					if (s.isAir() || s.is(Dragons.FIRE_BLOCK)) {
						BlockState below = level.getBlockState(p.below());
						if (!below.isAir() && !below.is(Dragons.FIRE_BLOCK)) {
							if (ignite(level, p.immutable(), ticks + random.nextInt(20))) n++;
							break;
						}
					} else {
						break;
					}
				}
			}
		}
		return n;
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		Map<Long, Long> m = EXPIRY.get(level);
		Long until = m == null ? null : m.get(pos.asLong());
		long now = level.getGameTime();
		if (until != null && until > now) {
			level.scheduleTick(pos, this, (int) Math.min(Integer.MAX_VALUE, until - now));
			return;
		}
		if (m != null) m.remove(pos.asLong());
		level.removeBlock(pos, false);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(18) == 0)
			level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS,
					0.9F + random.nextFloat() * 0.6F, 0.6F + random.nextFloat() * 0.4F, false);
		if (random.nextInt(8) == 0)
			level.addParticle(ParticleTypes.SMOKE, pos.getX() + random.nextDouble(), pos.getY() + 1.3 + random.nextDouble() * 0.5,
					pos.getZ() + random.nextDouble(), 0.0, 0.03, 0.0);
		if (random.nextInt(4) == 0)
			level.addParticle(Dragons.EMBER, pos.getX() + random.nextDouble(), pos.getY() + 0.8 + random.nextDouble(), pos.getZ() + random.nextDouble(),
					(random.nextDouble() - 0.5) * 0.03, 0.06 + random.nextDouble() * 0.05, (random.nextDouble() - 0.5) * 0.03);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return Shapes.empty();
	}

	@Override
	protected boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
		return true;
	}

	@Override
	protected boolean canBeReplaced(BlockState state, Fluid fluid) {
		return true;
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}
}
