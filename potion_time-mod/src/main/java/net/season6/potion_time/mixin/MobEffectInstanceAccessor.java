package net.season6.potion_time.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MobEffectInstance.class)
public interface MobEffectInstanceAccessor {
	/** The weaker level vanilla keeps under a stronger one, resumed when the stronger one ends. */
	@Accessor("hiddenEffect")
	@Nullable MobEffectInstance potion_time$hiddenEffect();

	@Accessor("duration")
	void potion_time$setDuration(int duration);
}
