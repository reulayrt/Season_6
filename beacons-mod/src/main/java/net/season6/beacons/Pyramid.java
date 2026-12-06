package net.season6.beacons;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A beacon's pyramid, measured up to {@link #MAX_LAYERS} layers (two cycles of the four base blocks; vanilla
 * stops at 4). The base blocks are diamond, gold, emerald and iron ({@code #beacon_base_blocks}, replaced by
 * this mod: no netherite). Layers are numbered from the top: layer {@code i} is (2i+1)² blocks.
 * <ul>
 * <li>Each layer is worth (average block value) × {@code i}: diamond 4, gold 3, emerald 2, iron 1, so a
 * pricier block in a bigger layer counts more.</li>
 * <li>A single-material layer of a different block than the layer above it adds {@link #SWITCH_BONUS} plus
 * up to {@link #CYCLE_BONUS} for how many of the other 3 blocks were used since that block's last layer (a
 * first use counts as a full cycle). Completing the cycle always pays most.</li>
 * </ul>
 * The best pyramid is two full cycles built (bottom up) diamond, gold, emerald, iron, diamond, gold, emerald,
 * iron; its score {@link #MAX_SCORE} maps to {@link #MAX_RANGE} (512). Range = 10 + 502 × score / max score,
 * never below vanilla's 10 + 10 per layer.
 */
public record Pyramid(int layers, int switches, double score, int range) {
	public static final int MAX_LAYERS = 8;
	public static final int MAX_RANGE = 512;
	public static final int KINDS = 4;
	public static final double SWITCH_BONUS = 8;
	public static final double CYCLE_BONUS = 16;
	public static final Pyramid NONE = new Pyramid(0, 0, 0, 0);
	/** Top layer first: iron, emerald, gold, diamond, twice (= diamond, gold, emerald, iron from the bottom up). */
	public static final List<Block> BEST = List.of(Blocks.IRON_BLOCK, Blocks.EMERALD_BLOCK, Blocks.GOLD_BLOCK, Blocks.DIAMOND_BLOCK,
			Blocks.IRON_BLOCK, Blocks.EMERALD_BLOCK, Blocks.GOLD_BLOCK, Blocks.DIAMOND_BLOCK);
	public static final double MAX_SCORE = scoreOf(BEST);

	public static double value(Block b) {
		if (b == Blocks.DIAMOND_BLOCK) return 4;
		if (b == Blocks.GOLD_BLOCK) return 3;
		if (b == Blocks.EMERALD_BLOCK) return 2;
		return 1; // iron (and anything else a datapack adds)
	}

	/** Score of single-material layers, top first (for the best-pyramid constant and tests). */
	public static double scoreOf(List<Block> layersTopFirst) {
		double score = 0;
		List<Block> above = new ArrayList<>();
		for (int i = 1; i <= layersTopFirst.size(); i++) {
			Block b = layersTopFirst.get(i - 1);
			score += value(b) * i + bonus(above, b);
			above.add(b);
		}
		return score;
	}

	public static Pyramid scan(Level level, BlockPos beacon) {
		int x = beacon.getX(), y = beacon.getY(), z = beacon.getZ();
		int layers = 0, switches = 0;
		double score = 0;
		List<Block> kinds = new ArrayList<>(); // per layer from the top; null = mixed layer
		for (int i = 1; i <= MAX_LAYERS; i++) {
			int ly = y - i;
			if (ly < level.getMinY()) break;
			double layerSum = 0;
			Block first = null;
			boolean uniform = true;
			for (int dx = -i; dx <= i; dx++) {
				for (int dz = -i; dz <= i; dz++) {
					BlockState state = level.getBlockState(new BlockPos(x + dx, ly, z + dz));
					if (!state.is(BlockTags.BEACON_BASE_BLOCKS)) return of(layers, switches, score);
					layerSum += value(state.getBlock());
					if (first == null) first = state.getBlock();
					else if (first != state.getBlock()) uniform = false;
				}
			}
			int count = (2 * i + 1) * (2 * i + 1);
			Block kind = uniform ? first : null;
			double bonus = bonus(kinds, kind);
			if (bonus > 0) switches++;
			kinds.add(kind);
			layers = i;
			score += layerSum / count * i + bonus;
		}
		return of(layers, switches, score);
	}

	/**
	 * Bonus for a single-material layer of {@code kind} under {@code above} (the layers so far, top first):
	 * none for the top layer, a mixed layer or the same block as the layer above; otherwise
	 * {@link #SWITCH_BONUS} plus {@link #CYCLE_BONUS} × (others used since its last layer − 1) / 2, i.e. all of
	 * it when the other 3 blocks came between (or it is the block's first layer).
	 */
	private static double bonus(List<Block> above, Block kind) {
		if (above.isEmpty() || kind == null || kind == above.getLast()) return 0;
		int last = above.lastIndexOf(kind);
		int between;
		if (last < 0) {
			between = KINDS - 1;
		} else {
			Set<Block> seen = new HashSet<>();
			for (int j = last + 1; j < above.size(); j++) if (above.get(j) != null) seen.add(above.get(j));
			between = Math.min(KINDS - 1, seen.size());
		}
		return SWITCH_BONUS + CYCLE_BONUS * Math.max(0, between - 1) / (KINDS - 2.0);
	}

	private static Pyramid of(int layers, int switches, double score) {
		if (layers == 0) return NONE;
		int range = (int) Math.round(10 + (MAX_RANGE - 10) * score / MAX_SCORE);
		return new Pyramid(layers, switches, score, Math.min(MAX_RANGE, Math.max(10 + 10 * layers, range)));
	}
}
