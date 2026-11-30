package net.season6.angling;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * A special rod. Casting, Lure, Luck of the Sea, bait (Fish of Thieves) and the extras (books, junk,
 * treasure) all go through vanilla FishingRodItem / FishingHook; FishingHookMixin turns a bite into a
 * reel fight when one of this rod's fish takes it. While a fight runs, right-click does nothing here:
 * clicks are counted from fresh key presses the client sends (ReelClickPayload), so holding the
 * button doesn't count.
 */
public class AnglingRodItem extends FishingRodItem {
	private final RodType type;

	public AnglingRodItem(RodType type, Properties properties) {
		super(properties);
		this.type = type;
	}

	public RodType type() {
		return type;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player.fishing != null && (level.isClientSide() ? FightClientFlag.active : Fights.isFighting(player))) {
			return InteractionResult.SUCCESS; // reeling: arm swing only
		}
		return super.use(level, player, hand);
	}

	public static RodType typeOf(ItemStack stack) {
		return stack.getItem() instanceof AnglingRodItem rod ? rod.type : null;
	}
}
