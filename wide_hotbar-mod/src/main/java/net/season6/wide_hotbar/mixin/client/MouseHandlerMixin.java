package net.season6.wide_hotbar.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MouseHandler;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.client.WideHotbarClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	/**
	 * The scroll wheel goes through all 21 slots: tool slots 1-6, then hotbar slots 1-15, then around again (down from
	 * hotbar slot 15 is tool slot 1, up from hotbar slot 1 is tool slot 6).
	 */
	@WrapOperation(
		method = "onScroll",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ScrollWheelHandler;getNextScrollWheelSelection(DII)I")
	)
	private int wide_hotbar$scrollThroughAll(final double wheel, final int currentSelected, final int limit, final Operation<Integer> original) {
		if (!WideHotbarClient.enabled()) {
			return original.call(wheel, currentSelected, limit);
		}
		int next = original.call(wheel, WideHotbar.toScrollPosition(currentSelected), WideHotbar.scrollSize());
		return WideHotbar.fromScrollPosition(next);
	}
}
