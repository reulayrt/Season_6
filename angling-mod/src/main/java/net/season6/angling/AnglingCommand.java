package net.season6.angling;

import java.util.Map;
import java.util.TreeMap;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

/**
 * Admin / test tools (permission level 2):
 *   /angling roll <rod> [count]   simulate bites at your position: which of the rod's fish would bite here
 * Also logs, on server start, how many fish each rod has (skipping fish whose mod isn't installed).
 */
public final class AnglingCommand {
	private static final Logger LOGGER = LogUtils.getLogger();

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("angling").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("roll")
						.then(Commands.argument("rod", StringArgumentType.word())
								.executes(c -> roll(c.getSource(), StringArgumentType.getString(c, "rod"), 200))
								.then(Commands.argument("count", IntegerArgumentType.integer(1, 5000))
										.executes(c -> roll(c.getSource(), StringArgumentType.getString(c, "rod"), IntegerArgumentType.getInteger(c, "count")))))));
	}

	private static int roll(CommandSourceStack source, String rodName, int count) {
		RodType type = null;
		for (RodType t : RodType.values()) if (t.id.equals(rodName) || t.id.equals(rodName + "_rod")) type = t;
		if (type == null) {
			source.sendFailure(Component.literal("Unknown rod: " + rodName + " (freshwater, reef, deep_sea, magma)"));
			return 0;
		}
		ServerLevel level = source.getLevel();
		FishingHook hook = new FishingHook(EntityTypes.FISHING_BOBBER, level);
		hook.setPos(source.getPosition());
		ItemStack rod = new ItemStack(Angling.RODS.get(type));
		Map<String, Integer> tally = new TreeMap<>();
		int none = 0;
		for (int i = 0; i < count; i++) {
			FishPicker.Pick pick = FishPicker.pick(level, hook, rod, type, 0);
			if (pick == null) none++;
			else tally.merge(pick.name().getString(), 1, Integer::sum);
		}
		final int nothing = none;
		final RodType rodType = type;
		source.sendSuccess(() -> Component.literal(count + " bites on " + rodType.id + " at "
				+ level.getBiome(hook.blockPosition()).unwrapKey().map(k -> k.identifier().toString()).orElse("?")
				+ (nothing > 0 ? " (" + nothing + " with no rod fish → extras only)" : "") + ": " + tally), false);
		return tally.size();
	}

	public static void logFish(MinecraftServer server) {
		Map<String, Integer> perRod = new TreeMap<>();
		int total = 0;
		for (FishDef def : server.registryAccess().lookupOrThrow(Angling.FISH)) {
			perRod.merge(def.rod().getPath(), 1, Integer::sum);
			total++;
		}
		LOGGER.info("Angling: {} fish definitions {}", total, perRod);
	}

	private AnglingCommand() {}
}
