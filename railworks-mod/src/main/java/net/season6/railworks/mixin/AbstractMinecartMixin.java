package net.season6.railworks.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.season6.railworks.CartPhysics;
import net.season6.railworks.train.Trains;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractMinecart.class)
public abstract class AbstractMinecartMixin {
	/** Vanilla's improved minecart physics for every cart in every world (normally an experiment chosen at world creation). */
	@Inject(method = "useExperimentalMovement", at = @At("HEAD"), cancellable = true)
	private static void railworks$alwaysImprovedPhysics(Level level, CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(true);
	}

	/** Momentum-scaled friction + air drag instead of vanilla's flat factor. */
	@Inject(method = "applyNaturalSlowdown", at = @At("HEAD"), cancellable = true)
	private void railworks$drag(Vec3 velocity, CallbackInfoReturnable<Vec3> cir) {
		AbstractMinecart self = (AbstractMinecart) (Object) this;
		Vec3 out = CartPhysics.slowdown(self, velocity, self.getBehavior().getSlowdownFactor());
		if (self.isInWater()) out = out.scale(0.95F);
		cir.setReturnValue(out);
	}

	/** Cars coupled into a train can't be pushed (by players, mobs or other carts); plain minecarts still can. */
	@Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
	private void railworks$coupledNotPushable(CallbackInfoReturnable<Boolean> cir) {
		if (Trains.isCoupled((AbstractMinecart) (Object) this)) cir.setReturnValue(false);
	}

	@Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
	private void railworks$coupledNoPush(Entity other, CallbackInfo ci) {
		if (Trains.isCoupled((AbstractMinecart) (Object) this) || other instanceof AbstractMinecart cart && Trains.isCoupled(cart)) ci.cancel();
	}

	/** After every cart's server tick: station stops, then the train it leads (cars behind follow its track). */
	@Inject(method = "tick", at = @At("TAIL"))
	private void railworks$trains(CallbackInfo ci) {
		AbstractMinecart self = (AbstractMinecart) (Object) this;
		if (self.level() instanceof ServerLevel level && !self.isRemoved()) Trains.afterTick(level, self);
	}

	@Inject(method = "createMinecart", at = @At("RETURN"))
	private static void railworks$momentumFromItem(Level level, double x, double y, double z, EntityType<?> type, EntitySpawnReason reason,
			ItemStack stack, Player player, CallbackInfoReturnable<AbstractMinecart> cir) {
		AbstractMinecart cart = cir.getReturnValue();
		if (cart != null && stack != null && !level.isClientSide()) CartPhysics.fromItem(level.registryAccess(), stack, cart);
	}
}
