package net.season6.capes.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerCapeModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.season6.capes.client.CapeRenderer;
import net.season6.capes.client.CapeShapes;

/**
 * Our capes hang longer and a little wider than vanilla's: the cape part is scaled whenever the model is posed for a
 * player wearing one (the pose, scale included, is reset at the start of every {@code setupAnim}, so vanilla capes keep
 * their size).
 */
@Mixin(PlayerCapeModel.class)
abstract class PlayerCapeModelMixin {
	@Shadow
	@Final
	private ModelPart cape;

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void capes$size(AvatarRenderState state, CallbackInfo ci) {
		if (CapeRenderer.capeOf(state) == null) return;
		cape.xScale = CapeShapes.WIDTH;
		cape.yScale = CapeShapes.LENGTH;
	}
}
