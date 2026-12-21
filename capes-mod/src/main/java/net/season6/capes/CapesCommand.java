package net.season6.capes;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * Ops: {@code /capes give <cape> [players]}, {@code /capes wear <cape>} (put it on now), {@code /capes roll <tier> [n]}
 * (simulates n chests of that loot tier: how many capes and of which rarity).
 */
final class CapesCommand {
	private CapesCommand() {
	}

	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("capes").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("give").then(capeArg().executes(ctx -> give(ctx, java.util.List.of(ctx.getSource().getPlayerOrException())))
						.then(Commands.argument("players", EntityArgument.players()).executes(ctx -> give(ctx, EntityArgument.getPlayers(ctx, "players"))))))
				.then(Commands.literal("wear").then(capeArg().executes(CapesCommand::wear)))
				.then(Commands.literal("roll").then(Commands.argument("tier", StringArgumentType.word())
						.suggests((ctx, b) -> SharedSuggestionProvider.suggest(Arrays.stream(CapeLoot.Tier.values()).map(t -> t.name().toLowerCase()), b))
						.executes(ctx -> roll(ctx, 1000))
						.then(Commands.argument("count", IntegerArgumentType.integer(1, 1_000_000)).executes(ctx -> roll(ctx, IntegerArgumentType.getInteger(ctx, "count")))))));
	}

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> capeArg() {
		return Commands.argument("cape", StringArgumentType.word())
				.suggests((ctx, b) -> SharedSuggestionProvider.suggest(Arrays.stream(CapeType.values()).map(c -> c.id), b));
	}

	private static CapeType cape(CommandContext<CommandSourceStack> ctx) {
		CapeType c = CapeType.byId(StringArgumentType.getString(ctx, "cape"));
		if (c == null) ctx.getSource().sendFailure(Component.literal("No such cape"));
		return c;
	}

	private static int give(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> players) {
		CapeType c = cape(ctx);
		if (c == null) return 0;
		for (ServerPlayer p : players) {
			ItemStack s = new ItemStack(c.item);
			if (!p.getInventory().add(s)) p.drop(s, false);
		}
		ctx.getSource().sendSuccess(() -> Component.literal("Gave " + c.id + " cape to " + players.size() + " player(s)"), true);
		return players.size();
	}

	private static int wear(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		CapeType c = cape(ctx);
		if (c == null) return 0;
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		CapeSlot.set(p, new ItemStack(c.item));
		ctx.getSource().sendSuccess(() -> Component.literal(p.getName().getString() + " wears the " + c.id + " cape"), true);
		return 1;
	}

	/** Rolls the extra cape pool of a tier n times (as a chest at the source position). */
	private static int roll(CommandContext<CommandSourceStack> ctx, int n) {
		CapeLoot.Tier tier;
		try {
			tier = CapeLoot.Tier.valueOf(StringArgumentType.getString(ctx, "tier").toUpperCase());
		} catch (IllegalArgumentException e) {
			ctx.getSource().sendFailure(Component.literal("Tier: low, mid or high"));
			return 0;
		}
		LootTable table = LootTable.lootTable().withPool(CapeLoot.pool(tier)).build();
		LootParams params = new LootParams.Builder(ctx.getSource().getLevel())
				.withParameter(LootContextParams.ORIGIN, ctx.getSource().getPosition()).create(LootContextParamSets.CHEST);
		Map<CapeRarity, Integer> byRarity = new EnumMap<>(CapeRarity.class);
		Map<CapeType, Integer> byCape = new EnumMap<>(CapeType.class);
		int total = 0;
		for (int i = 0; i < n; i++) {
			for (ItemStack s : table.getRandomItems(params)) {
				if (s.getItem() instanceof CapeItem ci) {
					total++;
					byRarity.merge(ci.type.rarity, 1, Integer::sum);
					byCape.merge(ci.type, 1, Integer::sum);
				}
			}
		}
		int t = total;
		ctx.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT, "%s: %d capes in %d chests (%.2f%%) %s %s", tier, t, n,
				100.0 * t / n, byRarity, byCape)), false);
		Capes.LOG.info("Capes roll {} x{}: {} capes {} {}", tier, n, t, byRarity, byCape);
		return t;
	}
}
