package net.season6.angling.well;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.season6.angling.Angling;

/** Right-click a boat with a Live Well: it takes the back seat (needs a free seat; chest boats have none). */
public final class LiveWells {
	public static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (!stack.is(Angling.LIVE_WELL) || !(entity instanceof AbstractBoat boat)) return InteractionResult.PASS;
			if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
			for (Entity passenger : boat.getPassengers()) {
				if (passenger instanceof LiveWellEntity) {
					sp.sendOverlayMessage(Component.translatable("angling.well.already").withStyle(ChatFormatting.RED));
					return InteractionResult.FAIL;
				}
			}
			LiveWellEntity well = Angling.LIVE_WELL_ENTITY.create(server, net.minecraft.world.entity.EntitySpawnReason.SPAWN_ITEM_USE);
			if (well == null) return InteractionResult.FAIL;
			well.snapTo(boat.getX(), boat.getY(), boat.getZ(), boat.getYRot(), 0.0F);
			server.addFreshEntity(well);
			if (!well.startRiding(boat)) {
				well.discard();
				sp.sendOverlayMessage(Component.translatable("angling.well.no_room").withStyle(ChatFormatting.RED));
				return InteractionResult.FAIL;
			}
			stack.consume(1, player);
			server.playSound(null, boat.getX(), boat.getY(), boat.getZ(), SoundEvents.WOOD_PLACE, SoundSource.NEUTRAL, 1.0F, 1.0F);
			sp.sendOverlayMessage(Component.translatable("angling.well.attached").withStyle(ChatFormatting.AQUA));
			return InteractionResult.SUCCESS;
		});
	}

	private LiveWells() {}
}
