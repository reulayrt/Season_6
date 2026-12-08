package net.season6.mosquito_swat.mixin.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCrimsonMosquito;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityCrimsonMosquito.class)
public interface CrimsonMosquitoAccessor {
	/** Negative = just took off (counts up); the mosquito's own dismount sets -15. */
	@Accessor("flightTicks")
	void mosquito_swat$setFlightTicks(int ticks);
}
