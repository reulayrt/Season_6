package net.season6.railworks.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartBehavior;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.season6.railworks.CartPhysics;
import net.season6.railworks.train.StepMark;
import net.season6.railworks.train.Trains;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NewMinecartBehavior.class)
public abstract class NewMinecartBehaviorMixin extends MinecartBehavior implements StepMark {
	@Shadow @Final public java.util.List<NewMinecartBehavior.MinecartStep> lerpSteps;

	@Unique private int railworks$stepMark;

	private NewMinecartBehaviorMixin(AbstractMinecart minecart) {
		super(minecart);
	}

	@Override
	public int railworks$stepMark() {
		return railworks$stepMark;
	}

	/** Server: cars coupled behind another are moved by their train, not by their own physics. */
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void railworks$trainCar(CallbackInfo ci) {
		railworks$stepMark = lerpSteps.size();
		if (minecart.level() instanceof ServerLevel && Trains.isFollower(minecart)) ci.cancel();
	}

	/** Same cap for every cart (instead of the max_minecart_speed gamerule); half in water like vanilla. */
	@Inject(method = "getMaxSpeed", at = @At("HEAD"), cancellable = true)
	private void railworks$maxSpeed(ServerLevel level, CallbackInfoReturnable<Double> cir) {
		cir.setReturnValue(CartPhysics.MAX_SPEED * (minecart.isInWater() ? 0.5 : 1.0));
	}

	/** Powered-rail boost of a moving cart (vanilla 0.06 b/t), scaled by Momentum / the train's power. */
	@ModifyConstant(method = "calculateBoostTrackSpeed", constant = @Constant(doubleValue = 0.06))
	private double railworks$kick(double boost) {
		return boost * CartPhysics.kick(minecart);
	}
}
