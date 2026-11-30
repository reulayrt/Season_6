package net.season6.backpack;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** Season 6 backpack (ported from the Season 5 mod's backpack). */
public class BackpackMod implements ModInitializer {
	public static final String MOD_ID = "backpack";

	@Override
	public void onInitialize() {
		BackpackNetworking.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> registerCommands(dispatcher));
	}

	private static void registerCommands(final CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("backpack").executes(context -> openBackpack(context.getSource())));
		dispatcher.register(Commands.literal("bp").executes(context -> openBackpack(context.getSource())));
	}

	private static int openBackpack(final CommandSourceStack source) throws CommandSyntaxException {
		Backpack.open(source.getPlayerOrException());
		return 1;
	}
}
