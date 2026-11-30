package net.season6.angling;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/**
 * The rod enchantments (data/angling/enchantment/*.json, special rods only). Their effects are
 * applied here, by level:
 *   Strong Reel    +20% bar per click per level
 *   Steady Line    -15% drain and +1.5 s per level
 *   Lure of the Deep  +5% of bites are rod fish (not junk) and rarer fish x(1 + 0.3 per level)
 *   Trophy Hunter  15% per level: an extra fish / the trophy items on top of a live catch
 */
public final class AnglingEnchants {
	public static final ResourceKey<Enchantment> STRONG_REEL = key("strong_reel");
	public static final ResourceKey<Enchantment> STEADY_LINE = key("steady_line");
	public static final ResourceKey<Enchantment> LURE_OF_THE_DEEP = key("lure_of_the_deep");
	public static final ResourceKey<Enchantment> TROPHY_HUNTER = key("trophy_hunter");

	public static int level(ServerLevel level, ItemStack rod, ResourceKey<Enchantment> key) {
		return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(key)
				.map(holder -> EnchantmentHelper.getItemEnchantmentLevel(holder, rod)).orElse(0);
	}

	private static ResourceKey<Enchantment> key(String name) {
		return ResourceKey.create(Registries.ENCHANTMENT, Angling.id(name));
	}

	private AnglingEnchants() {}
}
