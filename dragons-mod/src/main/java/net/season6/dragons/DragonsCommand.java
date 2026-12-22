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
import net.season6.dragons.pet.DragonPet;
import net.season6.dragons.pet.EggData;
import net.season6.dragons.pet.Genes;
import net.season6.dragons.pet.PetEggBlockEntity;
import net.season6.dragons.pet.PetEggItem;
import net.season6.dragons.pet.PetKind;
import net.season6.dragons.pet.PetRewards;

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
				.then(Commands.literal("endgate").executes(DragonsCommand::endGate))
				.then(Commands.literal("lairs").executes(DragonsCommand::lairs))
				.then(Commands.literal("trial").then(Commands.argument("what", StringArgumentType.word())
						.suggests((ctx, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(
								Arrays.stream(net.season6.dragons.arena.Trial.values()).map(t -> t.id), java.util.stream.Stream.of("win", "fail")), b))
						.executes(DragonsCommand::trial)))
				.then(Commands.literal("act").then(Commands.argument("move", StringArgumentType.word())
						.suggests((ctx, b) -> {
							DragonBoss boss = nearest(ctx.getSource());
							return SharedSuggestionProvider.suggest(boss == null ? java.util.List.<String>of() : boss.moveNames(), b);
						})
						.executes(DragonsCommand::act)))
				.then(Commands.literal("pet")
						.then(Commands.literal("egg").then(petArg().executes(DragonsCommand::petEgg)))
						.then(Commands.literal("hatch").then(petArg().executes(DragonsCommand::petHatch)))
						.then(Commands.literal("xp").then(Commands.argument("amount", IntegerArgumentType.integer(1, 1000000)).executes(DragonsCommand::petXp)))
						.then(Commands.literal("move").then(Commands.argument("move", StringArgumentType.word())
								.suggests((ctx, b) -> SharedSuggestionProvider.suggest(DragonPet.moveIds(), b)).executes(DragonsCommand::petMove)))
						.then(Commands.literal("warm").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(DragonsCommand::petWarm)))
						.then(Commands.literal("reward").then(kindArg().executes(ctx -> {
							DragonKind k = kind(ctx);
							if (k == null) return 0;
							PetRewards.bossKill(ctx.getSource().getPlayerOrException(), k);
							CapeRewards.bossKill(ctx.getSource().getPlayerOrException(), k);
							return 1;
						}))))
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

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> petArg() {
		return Commands.argument("kind", StringArgumentType.word())
				.suggests((ctx, b) -> SharedSuggestionProvider.suggest(Arrays.stream(PetKind.values()).map(k -> k.id), b));
	}

	private static PetKind petKind(CommandContext<CommandSourceStack> ctx) {
		String id = StringArgumentType.getString(ctx, "kind");
		for (PetKind k : PetKind.values()) if (k.id.equals(id) || k.eggId.equals(id)) return k;
		return null;
	}

	/** An egg of that kind with fresh genes (a drake's look and stats at random, a legendary's perfect). */
	private static int petEgg(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		PetKind k = petKind(ctx);
		if (k == null) return 0;
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		EggData d = EggData.fresh(k, null, p.getRandom());
		p.getInventory().placeItemBackInInventory(PetEggItem.stack(d));
		ctx.getSource().sendSuccess(() -> Component.literal("Gave ").append(PetEggItem.stack(d).getHoverName()).append(" (" + Genes.grade(d.genes().overall()) + ")"), true);
		return 1;
	}

	/** A hatchling of that kind right here, bonded to you. */
	private static int petHatch(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		PetKind k = petKind(ctx);
		if (k == null) return 0;
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		Vec3 at = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(3));
		DragonPet pet = DragonPet.hatch(p.level(), BlockPos.containing(at.x, p.getY(), at.z), EggData.fresh(k, null, p.getRandom()), p.getUUID());
		if (pet == null) return 0;
		ctx.getSource().sendSuccess(() -> Component.literal("Hatched a ").append(pet.getDisplayName()).append(" (" + Genes.grade(pet.genes().overall()) + ")"), true);
		return 1;
	}

	/** Your nearest dragon (24 blocks), or any dragon there. */
	private static DragonPet nearestPet(ServerPlayer p) {
		DragonPet best = null;
		double bd = Double.MAX_VALUE;
		for (DragonPet d : p.level().getEntitiesOfClass(DragonPet.class, p.getBoundingBox().inflate(24), DragonPet::isAlive)) {
			double dist = d.distanceToSqr(p) - (d.isOwnedBy(p) ? 1.0E6 : 0.0);
			if (dist < bd) {
				bd = dist;
				best = d;
			}
		}
		return best;
	}

	private static int petXp(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		DragonPet pet = nearestPet(ctx.getSource().getPlayerOrException());
		if (pet == null) return 0;
		pet.addXp(IntegerArgumentType.getInteger(ctx, "amount"));
		ctx.getSource().sendSuccess(() -> Component.empty().append(pet.getDisplayName()).append(" now level " + pet.petLevel() + " (" + pet.xp() + " xp)"), true);
		return 1;
	}

	/** Your nearest dragon plays a move now against the nearest other creature within 24 blocks. */
	private static int petMove(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		DragonPet pet = nearestPet(p);
		if (pet == null) return 0;
		net.minecraft.world.entity.LivingEntity t = null;
		double bd = Double.MAX_VALUE;
		for (net.minecraft.world.entity.LivingEntity e : p.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, pet.getBoundingBox().inflate(24),
				e -> e != pet && !(e instanceof ServerPlayer) && !(e instanceof DragonPet) && e.isAlive())) {
			double d = e.distanceToSqr(pet);
			if (d < bd) {
				bd = d;
				t = e;
			}
		}
		if (t == null) {
			ctx.getSource().sendFailure(Component.literal("Nothing to aim at within 24 blocks"));
			return 0;
		}
		pet.setTarget(t);
		boolean ok = pet.playMove(StringArgumentType.getString(ctx, "move"), t);
		return ok ? 1 : 0;
	}

	/** The egg you look at (or stand next to) is this far along. */
	private static int petWarm(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		float f = IntegerArgumentType.getInteger(ctx, "percent") / 100.0F;
		int n = 0;
		for (BlockPos q : BlockPos.betweenClosed(p.blockPosition().offset(-6, -3, -6), p.blockPosition().offset(6, 3, 6)))
			if (p.level().getBlockEntity(q) instanceof PetEggBlockEntity egg) {
				egg.setProgress(f);
				n++;
			}
		int count = n;
		ctx.getSource().sendSuccess(() -> Component.literal(count + " egg(s) set to " + Math.round(f * 100) + "%"), true);
		return n;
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

	/** Raises the Ender Dragon Ascendant's gate on the End's main island now (as if the vanilla dragon had died). */
	/** Each elemental dragon's lair direction, start distance (world.LairZones) and its one lair (world.LairSite). */
	private static int lairs(CommandContext<CommandSourceStack> ctx) {
		long seed = ctx.getSource().getServer().overworld().getSeed();
		for (DragonKind k : new DragonKind[] { DragonKind.GLACIUS, DragonKind.VORGRATH, DragonKind.MYTHRAX }) {
			double a = net.season6.dragons.world.LairZones.angle(k, seed);
			int d = net.season6.dragons.world.LairZones.startDist(k, seed);
			String where = k == DragonKind.VORGRATH
					? String.format(java.util.Locale.ROOT, "%,d+ Nether blocks (%,d+ Overworld)", d / 8, d) : String.format(java.util.Locale.ROOT, "%,d+ blocks", d);
			int deg = (int) Math.round(Math.toDegrees(Math.IEEEremainder(a, Math.PI * 2.0)));
			int x = (int) Math.round(Math.cos(a) * (k == DragonKind.VORGRATH ? d / 8 : d)), z = (int) Math.round(Math.sin(a) * (k == DragonKind.VORGRATH ? d / 8 : d));
			ctx.getSource().sendSuccess(() -> Component.literal(k.id + ": " + net.season6.dragons.world.LairZones.compass(a) + " (" + deg + "°, ±45°), from " + where
					+ ", wedge starts around " + x + ", " + z), false);
			// the one lair of this world (1.20.0): found the way maps find it
			net.minecraft.server.level.ServerLevel lv = ctx.getSource().getServer().getLevel(k == DragonKind.VORGRATH ? net.minecraft.world.level.Level.NETHER : net.minecraft.world.level.Level.OVERWORLD);
			net.minecraft.core.BlockPos lair = lv == null ? null : lv.findNearestMapStructure(net.season6.dragons.world.LairMaps.mapTag(k), new net.minecraft.core.BlockPos(x, 64, z), 100, false);
			ctx.getSource().sendSuccess(() -> Component.literal("  " + k.id + " lair: " + (lair == null ? "none found" : lair.getX() + ", " + lair.getZ() + (k == DragonKind.VORGRATH ? " (Nether)" : ""))), false);
		}
		return 1;
	}

	private static int endGate(CommandContext<CommandSourceStack> ctx) {
		net.minecraft.server.level.ServerLevel end = ctx.getSource().getServer().getLevel(net.minecraft.world.level.Level.END);
		if (end == null) {
			ctx.getSource().sendFailure(Component.literal("No End dimension"));
			return 0;
		}
		net.season6.dragons.world.EnderGate.place(end);
		ctx.getSource().sendSuccess(() -> Component.literal("Raised the Ender Dragon Ascendant's gate in the End at " + net.season6.dragons.world.EnderGate.X + ", " + net.season6.dragons.world.EnderGate.Z), true);
		return 1;
	}

	/** A lair map from here (the same map a librarian or piglin would give). */
	private static int map(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		DragonKind k = kind(ctx);
		if (k == null) return 0;
		if (!k.hasLair()) {
			ctx.getSource().sendFailure(Component.literal("The " + k.id + " dragon has no lair: its gate stands on the End's main island once the Ender Dragon has died (/dragons endgate)"));
			return 0;
		}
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

	/** The Ascendant's crystal trials (1.19.0): start one now ({@code /dragons trial <trial>}), or end the running one ({@code win} / {@code fail}). */
	private static int trial(CommandContext<CommandSourceStack> ctx) {
		String what = StringArgumentType.getString(ctx, "what");
		Vec3 at = ctx.getSource().getPosition();
		net.season6.dragons.boss.Ender boss = null;
		double bd = 320 * 320;
		for (net.season6.dragons.boss.Ender e : ctx.getSource().getLevel().getEntitiesOfClass(net.season6.dragons.boss.Ender.class, new net.minecraft.world.phys.AABB(at, at).inflate(320))) {
			double d = e.distanceToSqr(at);
			if (d < bd) {
				bd = d;
				boss = e;
			}
		}
		if (boss == null) {
			ctx.getSource().sendFailure(Component.literal("No Ascendant within 320 blocks"));
			return 0;
		}
		var trials = boss.trials();
		ServerLevel level = ctx.getSource().getLevel();
		if (what.equals("win") || what.equals("fail")) {
			if (!trials.forceEnd(level, what.equals("win"))) {
				ctx.getSource().sendFailure(Component.literal("No trial is running"));
				return 0;
			}
			ctx.getSource().sendSuccess(() -> Component.literal("Trial ended: " + what), true);
			return 1;
		}
		net.season6.dragons.arena.Trial t = net.season6.dragons.arena.Trial.byId(what);
		if (t == null) {
			ctx.getSource().sendFailure(Component.literal("Unknown trial '" + what + "'"));
			return 0;
		}
		if (!trials.forceStart(level, t)) {
			ctx.getSource().sendFailure(Component.literal("Can't start the " + t.id + " trial now (its crystal is gone, a trial runs, or no arena)"));
			return 0;
		}
		ctx.getSource().sendSuccess(() -> Component.literal("Started the " + t.id + " trial"), true);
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
