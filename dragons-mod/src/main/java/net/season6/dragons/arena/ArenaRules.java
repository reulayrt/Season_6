package net.season6.dragons.arena;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.season6.dragons.DragonKind;
import net.season6.dragons.block.DragonFireBlock;

/**
 * What survival players (and explosions) may do to an arena's blocks. The same rules run on the server and in the
 * client's prediction (the layouts are pure functions of the position).
 * <ul>
 * <li>Placing: over the fighting floor (up to a block in from its edge), from {@link #FLOOR_DEPTH} blocks under the
 * floor up to {@link #BUILD_HEIGHT} blocks above it: forts and cover, filled cracks and holes. The ceiling is the sky
 * barrier: no towering out of the arena, and Vorgrath's wall cling stays out of sword reach.</li>
 * <li>Breaking: the floor's top {@link #FLOOR_DEPTH} layers (a way out of the lava) and anything built in that zone.
 * Never the walls, rim, moat, pillars, tunnel or gate.</li>
 * </ul>
 */
public final class ArenaRules {
	public static final int FLOOR_DEPTH = 4, BUILD_HEIGHT = 5;

	private record Arena(ArenaLayout layout, BlockPos origin) {}

	private ArenaRules() {}

	private static Arena arena(Level level, BlockPos pos) {
		DragonKind kind = level == null ? null : DragonKind.byArena(level.dimension());
		if (kind == null) return null;
		ArenaLayout layout = kind.layout();
		return new Arena(layout, layout.origin(Math.floorDiv(pos.getX() + 2048, 4096)));
	}

	/** Over the fighting floor, a block in from its edge (the Ash arena's rim, the Frost arena's cliff foot). */
	private static boolean overFloor(Arena a, BlockPos pos) {
		long dx = pos.getX() - a.origin.getX(), dz = pos.getZ() - a.origin.getZ();
		int r = a.layout.radius() - 1;
		return dx * dx + dz * dz <= (long) r * r;
	}

	/** Height above the floor surface (0 = the layer players stand in, -1 = the floor's top block). */
	private static int dy(Arena a, BlockPos pos) {
		return pos.getY() - a.origin.getY();
	}

	public static boolean mayPlace(Level level, BlockPos pos) {
		Arena a = arena(level, pos);
		if (a == null) return true;
		int dy = dy(a, pos);
		return overFloor(a, pos) && dy >= -FLOOR_DEPTH && dy < BUILD_HEIGHT;
	}

	public static boolean mayBreak(Level level, BlockPos pos) {
		Arena a = arena(level, pos);
		if (a == null) return true;
		if (!overFloor(a, pos)) return false;
		int dy = dy(a, pos);
		if (dy < -FLOOR_DEPTH || dy >= BUILD_HEIGHT) return false;
		return dy < 0 || level.getBlockState(pos) != a.layout.original(a.origin, pos);
	}

	/**
	 * A block players built above the floor (not the layout's own, not the dragons' fire, ice or snow): the dragons
	 * smash these when they walk, land or crash into them.
	 */
	public static boolean isBuilt(Level level, BlockPos pos, BlockState state) {
		if (state.isAir() || state.getBlock() instanceof LiquidBlock) return false;
		if (state.getBlock() instanceof DragonFireBlock || state.is(Blocks.FIRE) || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE)
				|| state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.MAGMA_BLOCK)) return false;
		Arena a = arena(level, pos);
		if (a == null || !overFloor(a, pos)) return false;
		int dy = dy(a, pos);
		return dy >= 0 && dy <= BUILD_HEIGHT && state != a.layout.original(a.origin, pos); // +1: a door's top half
	}
}
