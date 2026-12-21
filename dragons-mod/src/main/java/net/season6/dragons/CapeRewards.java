package net.season6.dragons;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The capes mod's dragon capes (looked up by id, so neither mod needs the other): every boss kill gives each player
 * inside the boss's cape ({@code capes:<dragon>_cape}) next to the egg; the Ender Dragon Ascendant (1.17.0) gives the
 * Dark Matter Cape. The vanilla Ender Dragon gives no cape since 1.17.0 (1.13.0-1.16.0: the Dark Matter Cape to everyone
 * near it). Nothing without the capes mod.
 */
public final class CapeRewards {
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
		boolean ender = boss == DragonKind.ENDER;
		ItemStack cape = cape(ender ? "dark_matter" : boss.id);
		if (cape.isEmpty()) return;
		give(p, cape, ender ? "dragons.victory.dark_matter" : "dragons.victory.cape");
		Dragons.LOG.info("Dragons: {} got the {} cape", p.getName().getString(), boss.id);
	}
}
