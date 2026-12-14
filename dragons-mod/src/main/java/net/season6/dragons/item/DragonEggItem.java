package net.season6.dragons.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemLore;
import net.season6.dragons.DragonKind;

/**
 * A dragon's egg: one per player per kill. Hatching (once the player has defeated all four dragons) and riding
 * are a separate mod; for now it is a trophy with its lore.
 */
public class DragonEggItem extends Item {
	private final DragonKind kind;

	public DragonEggItem(DragonKind kind, Item.Properties props) {
		super(props.component(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("item.dragons." + kind.id + "_egg.lore").withStyle(ChatFormatting.GRAY),
				Component.translatable("item.dragons.egg.hatch").withStyle(ChatFormatting.DARK_PURPLE)))));
		this.kind = kind;
	}

	public DragonKind kind() {
		return kind;
	}
}
