package net.season6.potion_time.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;
import net.season6.potion_time.PotionTime;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(PotionContents.class)
abstract class PotionContentsMixin {
	/**
	 * {@code onConsume} is where a drunk potion's effects are applied (vanilla potions and any other consumable item
	 * carrying potion contents). Splash/lingering potions, tipped arrows, witches drinking and mobs use other paths.
	 */
	@WrapMethod(method = "onConsume")
	private void potion_time$markDrinker(Level level, LivingEntity entity, ItemStack stack, Consumable consumable,
			Operation<Void> original) {
		LivingEntity previous = PotionTime.startDrinking(entity instanceof ServerPlayer ? entity : null);
		try {
			original.call(level, entity, stack, consumable);
		} finally {
			PotionTime.stopDrinking(previous);
		}
	}
}
