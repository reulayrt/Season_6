package net.season6.dragons.pet;

import com.mojang.serialization.Codec;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;

/**
 * What a boss kill gives: one egg per player. Usually a drake egg (its own random colours, sometimes the boss's, and
 * random genes); with a {@link #LEGENDARY_CHANCE} chance the boss's own legendary egg. The first kill that completes
 * the three elemental bosses (each "defeated" advancement) also gives one legendary egg on top, once per player
 * ({@link #GUARANTEED_GIVEN}): any of the three, equally likely. The Ender Dragon Ascendant (1.17.0) always gives its
 * legendary egg the first time a player beats it ({@link #ENDER_GIVEN}), then at the usual chance.
 */
public final class PetRewards {
	public static final float LEGENDARY_CHANCE = 0.05F;
	/** Whether this player has had the legendary that comes with beating every boss. Saved with the player. */
	public static final AttachmentType<Boolean> GUARANTEED_GIVEN = AttachmentRegistry.create(Dragons.id("guaranteed_legendary"),
			b -> b.persistent(Codec.BOOL).copyOnDeath());
	/** Whether this player has had the Ascendant's legendary egg from their first kill of it. Saved with the player. */
	public static final AttachmentType<Boolean> ENDER_GIVEN = AttachmentRegistry.create(Dragons.id("ender_legendary_given"),
			b -> b.persistent(Codec.BOOL).copyOnDeath());

	private PetRewards() {
	}

	static void init() {
	}

	/** One player's reward for beating boss (called after the boss's advancement is awarded). */
	public static void bossKill(ServerPlayer p, DragonKind boss) {
		RandomSource r = p.getRandom();
		PetKind legend = PetKind.of(boss);
		boolean lucky = r.nextFloat() < LEGENDARY_CHANCE;
		if (boss == DragonKind.ENDER && !Boolean.TRUE.equals(p.getAttached(ENDER_GIVEN))) {
			lucky = true; // the first kill always gives its legendary
			p.setAttached(ENDER_GIVEN, true);
		}
		EggData egg = lucky ? new EggData(legend, Genes.legendary(legend)) : EggData.fresh(PetKind.DRAKE, legend, r);
		give(p, egg);
		if (lucky) {
			p.sendSystemMessage(Component.translatable("dragons.victory.legendary_egg", legend.egg().getDefaultInstance().getHoverName()).withStyle(ChatFormatting.LIGHT_PURPLE));
			Dragons.LOG.info("Dragons: {} got a legendary {} egg from {}", p.getName().getString(), legend.id, boss.id);
		} else {
			p.sendSystemMessage(Component.translatable("dragons.victory.egg", boss.bossName()).withStyle(ChatFormatting.GOLD));
		}
		if (!Boolean.TRUE.equals(p.getAttached(GUARANTEED_GIVEN)) && beatAll(p)) {
			PetKind[] legends = { PetKind.GLACIUS, PetKind.VORGRATH, PetKind.MYTHRAX };
			PetKind k = legends[r.nextInt(legends.length)];
			give(p, new EggData(k, Genes.legendary(k)));
			p.setAttached(GUARANTEED_GIVEN, true);
			p.sendSystemMessage(Component.translatable("dragons.victory.guaranteed", k.egg().getDefaultInstance().getHoverName()).withStyle(ChatFormatting.LIGHT_PURPLE,
					ChatFormatting.BOLD));
			Dragons.LOG.info("Dragons: {} beat every dragon: guaranteed legendary {}", p.getName().getString(), k.id);
		}
	}

	/** Whether p has the three elemental bosses' "defeated" advancements (Glacius, Vorgrath, Mythrax). */
	public static boolean beatAll(ServerPlayer p) {
		for (DragonKind k : DragonKind.ELEMENTAL) {
			AdvancementHolder adv = p.level().getServer().getAdvancements().get(k.defeatAdvancement());
			if (adv == null || !p.getAdvancements().getOrStartProgress(adv).isDone()) return false;
		}
		return true;
	}

	static void give(ServerPlayer p, EggData egg) {
		ItemStack s = PetEggItem.stack(egg);
		if (!p.getInventory().add(s)) p.drop(s, false);
	}
}
