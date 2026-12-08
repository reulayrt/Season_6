package net.season6.lumen.item;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.season6.lumen.Lumen;
import net.season6.lumen.block.LightBlock;
import net.season6.lumen.block.LightBlockEntity;
import net.season6.lumen.block.LightScan;
import net.season6.lumen.light.LightColor;
import net.season6.lumen.light.LightSettings;

/**
 * Light Remote. Right-click the air: edit its colours / pattern / speed / brightness / motion, its
 * target and the group it sets. Right-click a light: apply them to that light, every touching light of
 * the same kind, or every light in that light's group (within {@value #GROUP_RANGE} blocks), and
 * put them into the remote's group (or only change the group). Sneak + right-click a light: copy its
 * settings into the remote.
 */
public class LightRemoteItem extends Item {
	/** Client hook: opens the remote screen (set by the client entrypoint). */
	public static Consumer<InteractionHand> openScreen = hand -> {};
	public static final int MAX_CONNECTED = 1024;
	public static final int GROUP_RANGE = 64;
	public static final int TARGET_THIS = 0, TARGET_CONNECTED = 1, TARGET_GROUP = 2;

	public LightRemoteItem(Properties properties) {
		super(properties);
	}

	public static LightSettings settings(ItemStack stack) {
		LightSettings s = stack.get(Lumen.REMOTE_SETTINGS);
		return s == null ? LightSettings.DEFAULT : s;
	}

	public static int target(ItemStack stack) {
		return Math.clamp(stack.getOrDefault(Lumen.REMOTE_TARGET, TARGET_THIS), TARGET_THIS, TARGET_GROUP);
	}

	/** Group the remote puts lights into: -1 = leave it, 0 = no group, 1-16. */
	public static int group(ItemStack stack) {
		return Math.clamp(stack.getOrDefault(Lumen.REMOTE_GROUP, -1), -1, LightBlockEntity.GROUPS);
	}

	public static boolean groupOnly(ItemStack stack) {
		return group(stack) >= 0 && Boolean.TRUE.equals(stack.get(Lumen.REMOTE_GROUP_ONLY));
	}

	/** The linked console's position, or null (not linked, or linked to a console in another dimension). */
	public static BlockPos console(ItemStack stack, Level level) {
		GlobalPos linked = stack.get(Lumen.REMOTE_CONSOLE);
		return linked != null && linked.dimension() == level.dimension() ? linked.pos() : null;
	}

	public static boolean linkedTo(ItemStack stack, Level level, BlockPos consolePos) {
		return consolePos.equals(console(stack, level));
	}

	/** Server: links the remote to the console at {@code consolePos}. */
	public static void link(Level level, Player player, ItemStack stack, BlockPos consolePos) {
		stack.set(Lumen.REMOTE_CONSOLE, GlobalPos.of(level.dimension(), consolePos.immutable()));
		say(player, Component.translatable("lumen.remote.linked", consoleName(consolePos)));
		level.playSound(null, consolePos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.5F, 1.8F);
	}

	/** "the console at 12, 64, -5". */
	public static Component consoleName(BlockPos consolePos) {
		return Component.translatable("lumen.console_at", consolePos.getX(), consolePos.getY(), consolePos.getZ());
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) openScreen.accept(hand);
		return InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		if (!(level.getBlockEntity(pos) instanceof LightBlockEntity light)) return InteractionResult.PASS;
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		Player player = context.getPlayer();
		interact(level, player, context.getItemInHand(), light, player != null && player.isSecondaryUseActive(), "lumen.remote.applied");
		return InteractionResult.SUCCESS;
	}

	/**
	 * Server: the remote used on {@code light}: copy its settings ({@code copy}), or apply the remote to
	 * the lights it targets from there. {@code appliedKey}: message for a plain apply ("N lights").
	 */
	public static void interact(Level level, Player player, ItemStack stack, LightBlockEntity light, boolean copy, String appliedKey) {
		BlockPos pos = light.getBlockPos();
		if (copy) {
			stack.set(Lumen.REMOTE_SETTINGS, light.settings());
			say(player, Component.translatable("lumen.remote.copied_from", groupOf(light)));
			level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4F, 1.6F);
			return;
		}
		LightSettings settings = settings(stack);
		int group = group(stack);
		boolean only = groupOnly(stack);
		BlockPos console = console(stack, level);
		if (group > 0 && console == null) {
			// a group always belongs to a console, so neighbours' consoles never share one
			say(player, Component.translatable("lumen.remote.no_console"));
			level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4F, 0.6F);
			return;
		}
		List<LightBlockEntity> targets = switch (target(stack)) {
			case TARGET_CONNECTED -> connectedLights(level, light);
			// the clicked light's group: same number AND same console
			case TARGET_GROUP -> light.group() > 0 ? LightScan.near(level, pos, GROUP_RANGE, light.group()).stream()
					.filter(l -> Objects.equals(l.console(), light.console())).toList() : List.of(light);
			default -> List.of(light);
		};
		for (LightBlockEntity target : targets) {
			if (!only) target.apply(settings);
			if (group >= 0) target.setGroup(group, console);
		}
		Component msg = only ? Component.translatable("lumen.remote.grouped", targets.size(), groupOf(light))
				: group >= 0 ? Component.translatable("lumen.remote.applied_grouped", targets.size(), groupOf(light))
				: Component.translatable(targets.size() == 1 ? appliedKey : "lumen.remote.applied", targets.size());
		say(player, msg);
		level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4F, 1.2F);
	}

	/** Every light of the same kind touching this one (edges and corners too), up to {@link #MAX_CONNECTED}. */
	private static List<LightBlockEntity> connectedLights(Level level, LightBlockEntity start) {
		List<LightBlockEntity> found = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(start.getBlockPos());
		seen.add(start.getBlockPos());
		while (!queue.isEmpty() && found.size() < MAX_CONNECTED) {
			BlockPos pos = queue.poll();
			if (!(level.getBlockEntity(pos) instanceof LightBlockEntity light) || light.kind() != start.kind()) continue;
			found.add(light);
			for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
				BlockPos next = pos.offset(dx, dy, dz);
				if (seen.add(next) && level.getBlockState(next).getBlock() instanceof LightBlock) queue.add(next);
			}
		}
		return found;
	}

	/** "group 3 of the console at x, y, z" / "group 3" (grouped before 1.4.0) / "no group". */
	public static Component groupOf(LightBlockEntity light) {
		return light.group() > 0 && light.console() != null
				? Component.translatable("lumen.group_of", light.group(), consoleName(light.console())) : groupName(light.group());
	}

	/** "group 3" / "no group". */
	public static Component groupName(int group) {
		return group > 0 ? Component.translatable("lumen.group", group) : Component.translatable("lumen.group.none");
	}

	private static void say(Player player, Component msg) {
		if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(msg.copy().withStyle(ChatFormatting.AQUA));
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
		LightSettings s = settings(stack);
		tooltip.accept(Component.translatable("lumen.remote.tooltip.colors", LightColor.hex(s.colorA()), LightColor.hex(s.colorB()))
				.withStyle(ChatFormatting.GRAY));
		tooltip.accept(Component.translatable("lumen.remote.tooltip.pattern", Component.translatable("lumen.pattern." + s.pattern().getSerializedName()),
				String.format("%.2f", s.speed()), Math.round(s.brightness() * 100)).withStyle(ChatFormatting.GRAY));
		tooltip.accept(Component.translatable("lumen.remote.tooltip.target." + target(stack)).withStyle(ChatFormatting.DARK_GRAY));
		int group = group(stack);
		if (group >= 0) tooltip.accept(Component.translatable(groupOnly(stack) ? "lumen.remote.tooltip.group_only" : "lumen.remote.tooltip.group", groupName(group)).withStyle(ChatFormatting.DARK_GRAY));
		GlobalPos linked = stack.get(Lumen.REMOTE_CONSOLE);
		tooltip.accept((linked == null ? Component.translatable("lumen.remote.tooltip.unlinked")
				: Component.translatable("lumen.remote.tooltip.linked", consoleName(linked.pos()))).withStyle(ChatFormatting.DARK_GRAY));
	}
}
