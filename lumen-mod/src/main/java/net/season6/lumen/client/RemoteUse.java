package net.season6.lumen.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.season6.lumen.block.LightBlock;
import net.season6.lumen.block.LightBlockEntity;
import net.season6.lumen.block.LightKind;
import net.season6.lumen.light.StringSpans;
import net.season6.lumen.net.StringTargetPayload;

/**
 * Light Remote right-click that didn't hit a block: if the player aims at a string light (wire or
 * bulbs, within {@link #REACH} blocks), the server applies the remote to (or, sneaking, copies from)
 * that string's hook; otherwise the remote's screen opens.
 */
final class RemoteUse {
	static final double REACH = 8.0;
	private static final double HIT = 0.33;

	static void use(InteractionHand hand) {
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (player == null || mc.level == null) return;
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getViewVector(1.0F).scale(REACH));
		BlockPos best = null;
		double bestAlong = Double.MAX_VALUE;
		int cx = player.blockPosition().getX() >> 4, cz = player.blockPosition().getZ() >> 4;
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
			LevelChunk chunk = mc.level.getChunk(cx + dx, cz + dz);
			for (BlockEntity be : chunk.getBlockEntities().values()) {
				if (!(be instanceof LightBlockEntity hook) || hook.kind() != LightKind.HOOK || hook.spans().isEmpty()) continue;
				BlockPos pos = hook.getBlockPos();
				Vec3 a = Vec3.atLowerCornerOf(pos).add(StringSpans.anchor(hook.getBlockState().getValue(LightBlock.FACING)));
				for (BlockPos to : hook.spans()) {
					BlockState other = mc.level.getBlockState(to);
					if (!(other.getBlock() instanceof LightBlock l) || l.kind != LightKind.HOOK) continue;
					Vec3 b = Vec3.atLowerCornerOf(to).add(StringSpans.anchor(other.getValue(LightBlock.FACING)));
					double length = a.distanceTo(b), sag = StringSpans.sag(length);
					int segments = Math.max(4, (int) Math.ceil(length * 3));
					Vec3 prev = StringSpans.point(a, b, 0, sag);
					for (int i = 1; i <= segments; i++) {
						Vec3 next = StringSpans.point(a, b, (double) i / segments, sag);
						double[] d = StringSpans.segmentDistance(eye, end, prev, next.add(0, -0.06, 0));
						if (d[0] < HIT && d[1] < bestAlong) {
							bestAlong = d[1];
							best = pos;
						}
						prev = next;
					}
				}
			}
		}
		if (best != null) {
			ClientPlayNetworking.send(new StringTargetPayload(best, player.isSecondaryUseActive(), hand == InteractionHand.MAIN_HAND));
			player.swing(hand);
		} else {
			mc.gui.setScreen(new RemoteScreen(hand));
		}
	}

	private RemoteUse() {}
}
