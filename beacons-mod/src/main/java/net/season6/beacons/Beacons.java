package net.season6.beacons;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;

/**
 * Beacons: pyramids up to 8 layers (two cycles of iron, gold, emerald, diamond), scored by material,
 * layer size and completed cycles ({@link Pyramid}), range up to 512 blocks, applied even where the
 * beacon's chunk isn't ticking ({@link FarBeacons}). Server only: effects, levels and the beacon screen
 * stay vanilla for clients.
 */
public class Beacons implements ModInitializer {
	public static final String MOD_ID = "beacons";

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		FarBeacons.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> BeaconsCommand.register(dispatcher));
		ServerTickEvents.END_LEVEL_TICK.register(FarBeacons::tick);
		// opening a beacon: say what its pyramid is worth
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!level.isClientSide() && player instanceof ServerPlayer sp && level.getBlockState(hit.getBlockPos()).is(Blocks.BEACON)) {
				Pyramid p = Pyramid.scan(level, hit.getBlockPos());
				Component msg = p.layers() == 0 ? Component.literal("Beacon: no pyramid yet.")
						: Component.literal(String.format("Beacon pyramid: %d layer%s, %d block switch%s (score %.1f) → range %d blocks",
								p.layers(), p.layers() == 1 ? "" : "s", p.switches(), p.switches() == 1 ? "" : "es", p.score(), p.range()));
				sp.sendSystemMessage(msg.copy().withStyle(ChatFormatting.AQUA));
			}
			return InteractionResult.PASS;
		});
	}
}
