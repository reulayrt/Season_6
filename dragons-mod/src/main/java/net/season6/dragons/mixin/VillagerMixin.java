package net.season6.dragons.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.Level;
import net.season6.dragons.Dragons;

/**
 * A librarian reaching Master also rolls {@code dragons:librarian_dragon_maps} (data: binomial(1, 0.15) trades from
 * {@code #dragons:librarian_dragon_maps}), so about 1 in 7 Master librarians sells a dragon lair map. Master trades
 * are rolled once on level-up, so breaking the lectern can't reroll it.
 */
@Mixin(Villager.class)
abstract class VillagerMixin extends AbstractVillager {
	private VillagerMixin(EntityType<? extends AbstractVillager> type, Level level) {
		super(type, level);
	}

	@Inject(method = "updateTrades", at = @At("TAIL"))
	private void dragons$dragonMaps(ServerLevel level, CallbackInfo ci) {
		VillagerData data = ((Villager) (Object) this).getVillagerData();
		if (data.level() == 5 && data.profession().is(VillagerProfession.LIBRARIAN))
			addOffersFromTradeSet(level, getOffers(), Dragons.LIBRARIAN_DRAGON_MAPS);
	}
}
