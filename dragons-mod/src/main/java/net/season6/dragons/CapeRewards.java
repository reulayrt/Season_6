package net.season6.dragons;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The capes mod's dragon capes (looked up by id, so neither mod needs the other): every boss kill gives each player
 * inside the boss's cape ({@code capes:<dragon>_cape}) next to the egg, and the Ender Dragon gives the Dark Matter Cape
 * to every player in the End within {@link #END_RANGE} blocks of it when it dies (until its rework). Nothing without
 * the capes mod.
 */
public final class CapeRewards {
	/** Players this close to the Ender Dragon when it dies get the Dark Matter Cape. */
	public static final double END_RANGE = 192.0;

	private CapeRewards() {
	}

	private static ItemStack cape(String id) {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("capes", id + "_cape")).map(Item::getDefaultInstance)
				.orElse(ItemStack.EMPTY);
	}

	private static void give(ServerPlayer p, ItemStack cape, String message) {
		Component name = cape.getHoverName();
		if (!p.getInventory().add(cape)) p.drop(cape, false);
		p.sendSystemMessage(Component.translatable(message, name).withStyle(ChatFormatting.GOLD));
	}

	/** One player's cape for beating boss (with the egg). */
	public static void bossKill(ServerPlayer p, DragonKind boss) {
		ItemStack cape = cape(boss.id);
		if (cape.isEmpty()) return;
		give(p, cape, "dragons.victory.cape");
		Dragons.LOG.info("Dragons: {} got the {} cape", p.getName().getString(), boss.id);
	}

	/** The Ender Dragon died (its death animation is over, or it was killed by command). */
	public static void enderDragon(ServerLevel level, EnderDragon dragon) {
		if (cape("dark_matter").isEmpty()) return;
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || p.distanceToSqr(dragon) > END_RANGE * END_RANGE) continue;
			give(p, cape("dark_matter"), "dragons.victory.dark_matter");
			Dragons.LOG.info("Dragons: {} got the dark matter cape from the Ender Dragon", p.getName().getString());
		}
	}
}
