package net.season6.mosquito_swat.mixin.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCrimsonMosquito;
import net.season6.mosquito_swat.Swat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Game time until which a swatted mosquito won't latch on again (not saved; a few seconds only). */
@Mixin(EntityCrimsonMosquito.class)
public abstract class CrimsonMosquitoMixin implements Swat.Swattable {
	@Unique private long mosquito_swat$stunnedUntil = Long.MIN_VALUE;

	@Override
	public long mosquito_swat$stunnedUntil() { return mosquito_swat$stunnedUntil; }

	@Override
	public void mosquito_swat$setStunnedUntil(long gameTime) { mosquito_swat$stunnedUntil = gameTime; }
}
