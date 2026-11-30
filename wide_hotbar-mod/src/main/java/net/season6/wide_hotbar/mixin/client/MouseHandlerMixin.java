package net.season6.wide_hotbar.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.ScrollWheelHandler;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.client.WideHotbarClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	/** The scroll wheel cycles through all 15 slots (positions), not vanilla's 9. */
	@WrapOperation(
		method = "onScroll",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ScrollWheelHandler;getNextScrollWheelSelection(DII)I")
	)
	private int wide_hotbar$scrollThrough15(final double wheel, final int currentSelected, final int limit, final Operation<Integer> original) {
		if (!WideHotbarClient.enabled()) {
			return original.call(wheel, currentSelected, limit);
		}
		int next = original.call(wheel, WideHotbar.toPosition(currentSelected), WideHotbar.SIZE);
		return WideHotbar.toIndex(next);
	}
}
