package net.season6.lumen.client;

import java.util.Objects;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.season6.lumen.Lumen;
import net.season6.lumen.block.BeatMachineBlock;
import net.season6.lumen.block.BeatMachineBlockEntity;
import net.season6.lumen.client.audio.BeatAudio;
import net.season6.lumen.net.ConsoleShowPayload;
import net.season6.lumen.net.PadPayload;
import net.season6.lumen.block.LightBlockEntity;
import net.season6.lumen.item.LightRemoteItem;

public class LumenClient implements ClientModInitializer {
	private static BlockPos shownFor;
	private static int shownState;

	@Override
	public void onInitializeClient() {
		BlockEntityRenderers.register(Lumen.LIGHT_BE, LightRenderer::new);
		ParticleProviderRegistry.getInstance().register(Lumen.HAZE,
				sprites -> (type, level, x, y, z, xd, yd, zd, random) -> new HazeParticle(level, x, y, z, xd, yd, zd, sprites));
		LightRemoteItem.openScreen = RemoteUse::use;
		// the server sends a console's whole show when the player opens it
		ClientPlayNetworking.registerGlobalReceiver(ConsoleShowPayload.TYPE, (payload, context) -> Minecraft.getInstance().gui.setScreen(new ConsoleScreen(payload.pos(), payload.show())));
		BeatMachineBlock.openScreen = pos -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null && mc.level.getBlockEntity(pos) instanceof BeatMachineBlockEntity machine) mc.gui.setScreen(new BeatMachineScreen(pos, machine));
		};
		ClientTickEvents.END_CLIENT_TICK.register(LumenClient::showGroupInfo);
		ClientTickEvents.END_CLIENT_TICK.register(BeatAudio::tick);
		ClientPlayNetworking.registerGlobalReceiver(PadPayload.TYPE, (payload, context) -> BeatAudio.pad(payload.pos(), payload.pad()));
	}

	/** Holding a Light Remote and looking at a light: its kind and group on the action bar (once per light). */
	private static void showGroupInfo(Minecraft mc) {
		if (mc.player == null || mc.level == null || mc.gui.screen() != null) return;
		ItemStack remote = null;
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = mc.player.getItemInHand(hand);
			if (remote == null && stack.getItem() instanceof LightRemoteItem) remote = stack;
		}
		HitResult hit = mc.hitResult;
		if (remote == null || !(hit instanceof BlockHitResult bhr) || hit.getType() != HitResult.Type.BLOCK
				|| !(mc.level.getBlockEntity(bhr.getBlockPos()) instanceof LightBlockEntity light)) {
			shownFor = null;
			return;
		}
		// a remote set to "group only" never changes a light's look: say so, it is easy to forget
		int mode = LightRemoteItem.groupOnly(remote) ? LightRemoteItem.group(remote) : -1;
		BlockPos linked = LightRemoteItem.console(remote, mc.level);
		int state = Objects.hash(light.group(), light.console(), mode, linked, LightRemoteItem.group(remote));
		if (light.getBlockPos().equals(shownFor) && state == shownState) return;
		shownFor = light.getBlockPos();
		shownState = state;
		MutableComponent info = Component.translatable("lumen.info", light.getBlockState().getBlock().getName(), LightRemoteItem.groupOf(light))
				.withStyle(ChatFormatting.GRAY);
		if (mode >= 0) info.append(Component.translatable("lumen.info.group_only", LightRemoteItem.groupName(mode)).withStyle(ChatFormatting.GOLD));
		// the remote sets groups but isn't linked: clicking will be refused
		if (LightRemoteItem.group(remote) > 0 && linked == null) info.append(Component.translatable("lumen.info.unlinked").withStyle(ChatFormatting.GOLD));
		mc.gui.hud.setOverlayMessage(info, false);
	}
}
