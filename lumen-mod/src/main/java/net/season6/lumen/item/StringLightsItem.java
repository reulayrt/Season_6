package net.season6.lumen.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.season6.lumen.Lumen;
import net.season6.lumen.block.LightBlockEntity;
import net.season6.lumen.block.LightKind;

/** String Lights: right-click a light hook, then another hook up to {@link #MAX_LENGTH} blocks away. */
public class StringLightsItem extends Item {
	public static final double MAX_LENGTH = 24.0;

	public StringLightsItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		if (!(level.getBlockEntity(pos) instanceof LightBlockEntity hook) || hook.kind() != LightKind.HOOK) return InteractionResult.PASS;
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		Player player = context.getPlayer();
		ItemStack stack = context.getItemInHand();
		BlockPos start = stack.get(Lumen.HOOK_START);
		if (start == null || !(level.getBlockEntity(start) instanceof LightBlockEntity first) || first.kind() != LightKind.HOOK) {
			stack.set(Lumen.HOOK_START, pos.immutable());
			say(player, "lumen.string.first", ChatFormatting.AQUA);
			return InteractionResult.SUCCESS;
		}
		stack.remove(Lumen.HOOK_START);
		if (start.equals(pos)) {
			say(player, "lumen.string.cancelled", ChatFormatting.GRAY);
			return InteractionResult.SUCCESS;
		}
		if (Math.sqrt(start.distSqr(pos)) > MAX_LENGTH) {
			say(player, "lumen.string.too_far", ChatFormatting.RED);
			return InteractionResult.SUCCESS;
		}
		if (first.linkedTo(pos)) {
			say(player, "lumen.string.already", ChatFormatting.RED);
			return InteractionResult.SUCCESS;
		}
		if (!first.addSpan(pos)) {
			say(player, "lumen.string.full", ChatFormatting.RED);
			return InteractionResult.SUCCESS;
		}
		hook.addIncoming(start);
		if (player == null || !player.getAbilities().instabuild) stack.shrink(1);
		level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8F, 1.4F);
		say(player, "lumen.string.done", ChatFormatting.GREEN);
		return InteractionResult.SUCCESS;
	}

	private static void say(Player player, String key, ChatFormatting color) {
		if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.translatable(key).withStyle(color));
	}
}
