package net.season6.capes.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.item.ItemStack;
import net.season6.capes.CapeType;
import net.season6.capes.client.CapeRenderer;

/**
 * A player wearing one of our capes shows it instead of their own (Minecraft / Minecon) cape, on vanilla's cape model
 * with vanilla's swing; hidden like vanilla's when the cape part is turned off in the skin settings, when invisible and
 * under an elytra.
 */
@Mixin(CapeLayer.class)
abstract class CapeLayerMixin {
	@Shadow
	@Final
	private HumanoidModel<AvatarRenderState> model;

	@Shadow
	private boolean hasLayer(ItemStack stack, EquipmentClientInfo.LayerType layer) {
		throw new AssertionError();
	}

	@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V",
			at = @At("HEAD"), cancellable = true)
	private void capes$ourCape(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot, CallbackInfo ci) {
		CapeType cape = CapeRenderer.capeOf(state);
		if (cape == null) return;
		ci.cancel();
		if (state.isInvisible || !state.showCape || hasLayer(state.chestEquipment, EquipmentClientInfo.LayerType.WINGS)) return;
		pose.pushPose();
		if (hasLayer(state.chestEquipment, EquipmentClientInfo.LayerType.HUMANOID)) pose.translate(0.0F, -0.053125F, 0.06875F);
		CapeRenderer.submit(this.model, state, pose, collector, light, cape);
		pose.popPose();
	}
}
