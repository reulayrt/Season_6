package net.season6.dragons;

import java.util.Arrays;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.arena.Fight;
import net.season6.dragons.arena.Fights;
import net.season6.dragons.block.FogGateBlock;
import net.season6.dragons.boss.DragonBoss;

/**
 * Ops: {@code /dragons summon <dragon> [players]} (a boss right here, no arena, fights nearby survival players),
 * {@code /dragons gate <dragon>} (a 5x6 mist wall in front of you), {@code /dragons enter <dragon>} (start/join a fight
 * as if through a gate here), {@code /dragons map <dragon>} (a map to the nearest lair from here), {@code /dragons act <move>} (the nearest dragon plays a move now), {@code /dragons fights},
 * {@code /dragons end} (ends every fight, sends everyone back).
 */
final class DragonsCommand {
	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("dragons").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("summon").then(kindArg()
						.executes(ctx -> summon(ctx, 1))
						.then(Commands.argument("players", IntegerArgumentType.integer(1, Fight.MAX_SCALE))
								.executes(ctx -> summon(ctx, IntegerArgumentType.getInteger(ctx, "players"))))))
				.then(Commands.literal("gate").then(kindArg().executes(DragonsCommand::gate)))
				.then(Commands.literal("enter").then(kindArg().executes(DragonsCommand::enter)))
				.then(Commands.literal("map").then(kindArg().executes(DragonsCommand::map)))
				.then(Commands.literal("act").then(Commands.argument("move", StringArgumentType.word())
						.suggests((ctx, b) -> {
							DragonBoss boss = nearest(ctx.getSource());
							return SharedSuggestionProvider.suggest(boss == null ? java.util.List.<String>of() : boss.moveNames(), b);
						})
						.executes(DragonsCommand::act)))
				.then(Commands.literal("fights").executes(DragonsCommand::fights))
				.then(Commands.literal("end").executes(ctx -> {
					int n = 0;
					for (Fight f : Fights.all()) {
						f.end(true);
						n++;
					}
					int ended = n;
					ctx.getSource().sendSuccess(() -> Component.literal("Ended " + ended + " fight(s)"), true);
					return n;
				})));
	}

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> kindArg() {
		return Commands.argument("dragon", StringArgumentType.word())
				.suggests((ctx, b) -> SharedSuggestionProvider.suggest(Arrays.stream(DragonKind.values()).map(k -> k.id), b));
	}

	private static DragonKind kind(CommandContext<CommandSourceStack> ctx) {
		String id = StringArgumentType.getString(ctx, "dragon");
		for (DragonKind k : DragonKind.values()) if (k.id.equals(id)) return k;
		return null;
	}

	private static int summon(CommandContext<CommandSourceStack> ctx, int players) throws CommandSyntaxException {
		DragonKind k = kind(ctx);
		if (k == null) return 0;
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		ServerLevel level = p.level();
		DragonBoss boss = k.type().create(level, EntitySpawnReason.COMMAND);
		if (boss == null) return 0;
		Vec3 at = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(12));
		boss.snapTo(at.x, p.getY(), at.z, p.getYRot() + 180, 0);
		level.addFreshEntity(boss);
		boss.standalone(players);
		ctx.getSource().sendSuccess(() -> Component.literal("Summoned " + k.id + " (scale " + players + ")"), true);
		return 1;
	}

	private static int gate(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		DragonKind k = kind(ctx);
		if (k == null) return 0;
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		Direction face = p.getDirection();
		BlockPos c = p.blockPosition().relative(face, 4);
		Direction side = face.getClockWise();
		for (int s = -2; s <= 2; s++)
			for (int y = 0; y < 6; y++)
				p.level().setBlock(c.relative(side, s).above(y), FogGateBlock.state(k, face.getOpposite()), Block.UPDATE_ALL);
		ctx.getSource().sendSuccess(() -> Component.literal("Placed a " + k.id + " gate"), true);
		return 1;
	}

	private static int enter(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		DragonKind k = kind(ctx);
		if (k == null) return 0;
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		boolean ok = Fights.enter(p, k, GlobalPos.of(p.level().dimension(), p.blockPosition()), p.position(), p.getYRot());
		return ok ? 1 : 0;
	}

	/** A lair map from here (the same map a librarian or piglin would give). */
	private static int map(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		DragonKind k = kind(ctx);
		if (k == null) return 0;
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		net.minecraft.world.item.ItemStack map = net.season6.dragons.world.LairMaps.create(p.level(), k, p.blockPosition());
		if (map.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("No " + k.id + " lair found from here"));
			return 0;
		}
		p.getInventory().placeItemBackInInventory(map);
		ctx.getSource().sendSuccess(() -> Component.literal("Gave a map to the nearest " + k.id + " lair"), true);
		return 1;
	}

	private static DragonBoss nearest(CommandSourceStack src) {
		Vec3 at = src.getPosition();
		DragonBoss best = null;
		double bd = 96 * 96;
		for (DragonBoss b : src.getLevel().getEntitiesOfClass(DragonBoss.class, new net.minecraft.world.phys.AABB(at, at).inflate(96))) {
			double d = b.distanceToSqr(at);
			if (d < bd) {
				bd = d;
				best = b;
			}
		}
		return best;
	}

	/** Makes the nearest dragon (within 96 blocks) play a move now: for testing and showing moves. */
	private static int act(CommandContext<CommandSourceStack> ctx) {
		String move = StringArgumentType.getString(ctx, "move");
		DragonBoss boss = nearest(ctx.getSource());
		if (boss == null) {
			ctx.getSource().sendFailure(Component.literal("No dragon within 96 blocks"));
			return 0;
		}
		if (!boss.force(move)) {
			ctx.getSource().sendFailure(Component.literal("Can't play '" + move + "' now (moves: " + String.join(", ", boss.moveNames()) + ")"));
			return 0;
		}
		ctx.getSource().sendSuccess(() -> Component.literal("Playing " + move), false);
		return 1;
	}

	private static int fights(CommandContext<CommandSourceStack> ctx) {
		int n = 0;
		for (Fight f : Fights.all()) {
			n++;
			var boss = f.boss();
			String line = String.format("%s slot %d: %s, %d player(s) online, scale %d, boss %s", f.kind().id, f.slot(), f.state(),
					f.online().size(), f.scale(), boss == null ? "-" : String.format("%.0f/%.0f phase %d", boss.getHealth(), boss.getMaxHealth(), boss.phase()));
			ctx.getSource().sendSuccess(() -> Component.literal(line), false);
		}
		if (n == 0) ctx.getSource().sendSuccess(() -> Component.literal("No fights"), false);
		return n;
	}
}
