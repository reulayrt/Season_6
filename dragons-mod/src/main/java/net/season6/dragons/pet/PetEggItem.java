package net.season6.dragons.pet;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

/**
 * A dragon egg in the inventory: place it to hatch it ({@link PetEggBlock}). Carries its genes ({@code dragons:egg});
 * the tooltip shows what it will be and its grades. The drake egg's icon is tinted with its colours
 * ({@code custom_model_data} colours, set by {@link #stack}).
 */
public class PetEggItem extends BlockItem {
	public final PetKind kind;

	public PetEggItem(Block block, PetKind kind, Properties properties) {
		super(block, properties);
		this.kind = kind;
	}

	/** An egg item holding these genes. */
	public static ItemStack stack(EggData data) {
		ItemStack s = new ItemStack(data.kind().egg());
		s.set(Pets.EGG_DATA, data);
		s.set(DataComponents.CUSTOM_MODEL_DATA, colors(data));
		return s;
	}

	/** Tints for the item icon: shell = body colour, spots = marking colour. */
	static CustomModelData colors(EggData data) {
		Genes g = data.genes();
		return new CustomModelData(List.of(), List.of(), List.of(), List.of(g.primary(), g.secondary()));
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		EggData d = stack.get(Pets.EGG_DATA);
		out.accept(Component.translatable("item.dragons." + kind.eggId + ".lore").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
		if (kind.legendary()) out.accept(Component.translatable("item.dragons.egg.legendary").withStyle(ChatFormatting.LIGHT_PURPLE));
		if (d != null && !kind.legendary()) {
			Genes g = d.genes();
			out.accept(Component.translatable("item.dragons.egg.grades", grade(g.vigor()), grade(g.might()), grade(g.swiftness()))
					.withStyle(ChatFormatting.GRAY));
			if (g.ember()) out.accept(Component.translatable("item.dragons.egg.ember").withStyle(ChatFormatting.GOLD));
		}
		out.accept(PetEggBlock.warmthHint(kind).copy().withStyle(ChatFormatting.DARK_GRAY));
	}

	private static Component grade(float v) {
		return Component.literal(Genes.grade(v)).withColor(Genes.gradeColor(v) & 0xFFFFFF);
	}
}
