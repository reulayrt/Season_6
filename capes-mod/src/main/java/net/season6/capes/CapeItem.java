package net.season6.capes;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.season6.capes.Buffs.Perk;

/** A cape: worn in the cape slot (next to the player in the inventory), or put on by right-clicking it. */
public class CapeItem extends Item {
	public final CapeType type;

	public CapeItem(CapeType type, Properties properties) {
		super(properties);
		this.type = type;
	}

	@Override
	public Component getName(ItemStack stack) {
		return Component.translatable(getDescriptionId()).withStyle(s -> s.withColor(type.rarity.color));
	}

	/** Right-click: put it on (swapping with the cape you wear). */
	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		ItemStack worn = CapeSlot.get(player);
		if (!level.isClientSide()) {
			CapeSlot.set(player, held.copy());
			player.setItemInHand(hand, worn.copy());
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_ELYTRA.value(), SoundSource.PLAYERS, 1.0F, 1.1F);
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		out.accept(Component.translatable(type.rarity.key()).withStyle(s -> s.withColor(type.rarity.color)));
		if (type.rarity == CapeRarity.LEGENDARY || type.rarity == CapeRarity.MYTHIC) {
			out.accept(Component.translatable("item.capes." + type.id + "_cape.source").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
		}
		out.accept(Component.empty());
		out.accept(Component.translatable("capes.tooltip.worn").withStyle(ChatFormatting.GRAY));
		Buffs b = type.buffs;
		if (b.attack() > 0) out.accept(line("capes.buff.attack", num(b.attack())));
		if (b.resistance() > 0) out.accept(line("capes.buff.resistance", pct(b.resistance())));
		if (b.speed() > 0) out.accept(line("capes.buff.speed", pct(b.speed())));
		if (b.attackSpeed() > 0) out.accept(line("capes.buff.attack_speed", pct(b.attackSpeed())));
		if (b.mining() > 0) out.accept(line("capes.buff.mining", pct(b.mining())));
		if (b.health() > 0) out.accept(line("capes.buff.health", num(b.health())));
		if (b.regenTicks() > 0) out.accept(line("capes.buff.regen", num(b.regenTicks() / 20.0F)));
		if (b.knockback() > 0) out.accept(line("capes.buff.knockback", pct(b.knockback())));
		if (b.swim() > 0) out.accept(line("capes.buff.swim", pct(b.swim())));
		if (b.oxygen() > 0) out.accept(line("capes.buff.oxygen", num(b.oxygen())));
		if (b.submergedMining() > 0) out.accept(line("capes.buff.submerged_mining"));
		if (b.safeFall() > 0) out.accept(line("capes.buff.safe_fall", num(b.safeFall())));
		if (b.luck() > 0) out.accept(line("capes.buff.luck", num(b.luck())));
		for (Perk p : Perk.values()) {
			if (b.has(p)) out.accept(Component.translatable(p.key()).withStyle(ChatFormatting.GOLD));
		}
	}

	private static MutableComponent line(String key, Object... args) {
		return Component.translatable(key, args).withStyle(ChatFormatting.BLUE);
	}

	private static String pct(float f) {
		return Math.round(f * 100.0F) + "%";
	}

	private static String num(float f) {
		return f == Math.round(f) ? Integer.toString(Math.round(f)) : String.format(java.util.Locale.ROOT, "%.1f", f);
	}
}
