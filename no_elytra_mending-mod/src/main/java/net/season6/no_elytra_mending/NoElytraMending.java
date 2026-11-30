package net.season6.no_elytra_mending;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jspecify.annotations.Nullable;

/**
 * Mending can't be put on an elytra: {@link Enchantment#canEnchant} / {@link Enchantment#isSupportedItem}
 * say no for that pair (mixin.EnchantmentMixin), which is what the anvil, /enchant and loot
 * functions ask. Server-side only; elytras that already have Mending keep it.
 */
public class NoElytraMending implements ModInitializer {
	public static final String MOD_ID = "no_elytra_mending";

	/** The server's Mending (enchantments are a per-server dynamic registry, loaded before SERVER_STARTING). */
	private static volatile @Nullable Enchantment mending;

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> mending = server.registryAccess()
				.lookupOrThrow(Registries.ENCHANTMENT).getValue(Enchantments.MENDING));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> mending = null);
	}

	public static boolean isBlocked(Enchantment enchantment, ItemStack stack) {
		return enchantment == mending && stack.is(Items.ELYTRA);
	}
}
