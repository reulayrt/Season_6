package net.season6.dragons.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.ItemStack;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.world.LairMaps;

/**
 * Bartering: about 1 in 200 trades ({@link LairMaps#BARTER_CHANCE}) gives a map to the nearest Vorgrath lair instead
 * of the rolled loot, if the piglin can find one from where it stands (so only in the Nether).
 */
@Mixin(PiglinAi.class)
abstract class PiglinAiMixin {
	@Inject(method = "getBarterResponseItems", at = @At("RETURN"), cancellable = true)
	private static void dragons$lairMap(Piglin piglin, CallbackInfoReturnable<List<ItemStack>> cir) {
		if (!(piglin.level() instanceof ServerLevel level) || piglin.getRandom().nextFloat() >= LairMaps.BARTER_CHANCE) return;
		ItemStack map = LairMaps.create(level, DragonKind.VORGRATH, piglin.blockPosition());
		if (map.isEmpty()) return;
		Dragons.LOG.info("Dragons: a piglin at {} bartered a Vorgrath lair map", piglin.blockPosition().toShortString());
		cir.setReturnValue(List.of(map));
	}
}
