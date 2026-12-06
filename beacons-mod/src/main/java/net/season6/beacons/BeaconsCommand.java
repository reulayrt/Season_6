package net.season6.beacons;

import java.util.LinkedHashMap;
import java.util.Map;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * {@code /beacons info <pos>} (ops): the pyramid under a beacon and the far beacons this dimension tracks.
 * {@code /beacons build <preset>|all} (ops): builds test pyramids in front of you (bottom layer at your
 * feet, beacon on top), {@code all} = every preset side by side, 25 blocks apart.
 */
final class BeaconsCommand {
	private static final Block I = Blocks.IRON_BLOCK, G = Blocks.GOLD_BLOCK, E = Blocks.EMERALD_BLOCK, D = Blocks.DIAMOND_BLOCK;
	/** Layers from the top down. */
	private static final Map<String, Block[]> PRESETS = new LinkedHashMap<>();
	static {
		// top layer first; "perfect" = diamond, gold, emerald, iron from the bottom up, twice (512)
		PRESETS.put("perfect", new Block[] { I, E, G, D, I, E, G, D });
		PRESETS.put("swapped", new Block[] { I, G, E, D, I, G, E, D });
		PRESETS.put("cheap_cycle", new Block[] { D, G, E, I, D, G, E, I });
		PRESETS.put("three_cycle", new Block[] { G, D, E, G, D, E, G, D });
		PRESETS.put("alternate", new Block[] { G, D, G, D, G, D, G, D });
		PRESETS.put("diamond", new Block[] { D, D, D, D, D, D, D, D });
		PRESETS.put("one_cycle", new Block[] { I, E, G, D });
		PRESETS.put("iron", new Block[] { I, I, I, I });
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("beacons").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("info").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(ctx -> {
					BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
					var level = ctx.getSource().getLevel();
					Pyramid p = Pyramid.scan(level, pos);
					var far = level.getAttached(FarBeacons.FAR);
					long tracked = far == null ? 0 : far.stream().filter(f -> f.pos().equals(pos)).count();
					String text = String.format("Beacon %s: %d layers, %d switches, score %.2f, range %d; far beacons here: %d (this one: %s)",
							pos.toShortString(), p.layers(), p.switches(), p.score(), p.range(), far == null ? 0 : far.size(), tracked > 0 ? "yes" : "no");
					ctx.getSource().sendSuccess(() -> Component.literal(text), false);
					return p.range();
				})))
				.then(Commands.literal("build").then(Commands.argument("preset", StringArgumentType.word())
						.suggests((ctx, b) -> SharedSuggestionProvider.suggest(
								java.util.stream.Stream.concat(PRESETS.keySet().stream(), java.util.stream.Stream.of("all")), b))
						.executes(BeaconsCommand::build))));
	}

	private static int build(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		String name = StringArgumentType.getString(ctx, "preset");
		var player = ctx.getSource().getPlayerOrException();
		ServerLevel level = ctx.getSource().getLevel();
		Direction ahead = player.getDirection(), side = ahead.getClockWise();
		BlockPos feet = player.blockPosition();
		BlockPos first = feet.relative(ahead, 14); // the biggest layer (21 wide) starts 4 blocks in front of you
		if (name.equals("all")) {
			int n = 0;
			for (var e : PRESETS.entrySet()) {
				buildOne(ctx.getSource(), level, first.relative(side, n * 25), e.getKey(), e.getValue());
				n++;
			}
			return n;
		}
		Block[] layers = PRESETS.get(name);
		if (layers == null) {
			ctx.getSource().sendFailure(Component.literal("Unknown preset. Try: " + String.join(", ", PRESETS.keySet()) + ", all"));
			return 0;
		}
		buildOne(ctx.getSource(), level, first, name, layers);
		return 1;
	}

	/** Bottom layer centred on {@code base} (at its y), beacon on top; terrain around it and the beam's path cleared. */
	private static void buildOne(CommandSourceStack source, ServerLevel level, BlockPos base, String name, Block[] layers) {
		int n = layers.length;
		BlockPos beacon = base.above(n);
		int bx = beacon.getX(), by = beacon.getY(), bz = beacon.getZ();
		// everything in a box one block wider than the pyramid, up to 3 above the beacon, that isn't pyramid → air
		for (int y = by - n; y <= by + 3; y++) {
			int i = by - y; // layer index (1 = right under the beacon)
			for (int dx = -n - 1; dx <= n + 1; dx++) {
				for (int dz = -n - 1; dz <= n + 1; dz++) {
					boolean pyramid = i >= 1 && Math.max(Math.abs(dx), Math.abs(dz)) <= i;
					if (!pyramid) level.setBlock(new BlockPos(bx + dx, y, bz + dz), Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
		for (int i = 1; i <= n; i++) {
			for (int dx = -i; dx <= i; dx++) {
				for (int dz = -i; dz <= i; dz++) level.setBlock(new BlockPos(bx + dx, by - i, bz + dz), layers[i - 1].defaultBlockState(), 2);
			}
		}
		for (int y = by + 4; y < level.getMaxY(); y++) {
			BlockPos p = beacon.atY(y);
			if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		}
		level.setBlock(beacon, Blocks.BEACON.defaultBlockState(), 3);
		Pyramid p = Pyramid.scan(level, beacon);
		source.sendSuccess(() -> Component.literal(String.format("Built %s at %s: %d layers, score %.0f, range %d blocks. Open the beacon to pick an effect.",
				name, beacon.toShortString(), p.layers(), p.score(), p.range())), true);
	}

	private BeaconsCommand() {}
}
