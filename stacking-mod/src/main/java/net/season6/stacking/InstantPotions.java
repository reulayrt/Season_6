package net.season6.stacking;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.alchemy.PotionContents;

/**
 * Potions of Healing and Harming (any item in {@code #stacking:single_instant_potions} whose potion contents include
 * Instant Health or Instant Damage) stack to 1, whatever Sensible Stackables sets for potions. Other potions keep
 * their configured size, tipped arrows aren't in the tag.
 */
public final class InstantPotions {
	public static final TagKey<Item> SINGLE = TagKey.create(Registries.ITEM,
			Identifier.fromNamespaceAndPath("stacking", "single_instant_potions"));

	private InstantPotions() {
	}

	public static boolean onePerSlot(ItemInstance stack) {
		PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
		if (contents == null || !stack.is(SINGLE)) return false;
		for (MobEffectInstance effect : contents.getAllEffects()) {
			if (effect.is(MobEffects.INSTANT_HEALTH) || effect.is(MobEffects.INSTANT_DAMAGE)) return true;
		}
		return false;
	}
}
