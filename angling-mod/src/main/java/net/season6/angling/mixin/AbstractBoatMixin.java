package net.season6.angling.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import net.season6.angling.well.LiveWellEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The Live Well always sits in the back seat (vanilla puts a lone passenger in the middle). */
@Mixin(AbstractBoat.class)
public abstract class AbstractBoatMixin {
	@Inject(method = "getPassengerAttachmentPoint", at = @At("RETURN"), cancellable = true)
	private void angling$wellInTheBack(Entity passenger, EntityDimensions dimensions, float scale, CallbackInfoReturnable<Vec3> cir) {
		if (!(passenger instanceof LiveWellEntity)) return;
		AbstractBoat self = (AbstractBoat) (Object) this;
		cir.setReturnValue(new Vec3(0.0, cir.getReturnValue().y, -0.6).yRot(-self.getYRot() * ((float) Math.PI / 180.0F)));
	}
}
