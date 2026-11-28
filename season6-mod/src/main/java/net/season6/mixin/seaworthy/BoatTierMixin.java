package net.season6.mixin.seaworthy;

import com.serilum.seaworthyboats_common_fabric.data.BoatTier;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.season6.seaworthy.BoatSpeedContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Seaworthy Boats upgrades with storage blocks instead of ingots/diamonds.
 * The cost is still Seaworthy's materialsPerUpgrade (netherite = half).
 * Every material check in Seaworthy (reinforce, shipyard HUD) goes through getTierForMaterial.
 */
@Mixin(value = BoatTier.class, remap = false)
public abstract class BoatTierMixin {

	@Inject(method = "getTierForMaterial", at = @At("HEAD"), cancellable = true)
	private static void season6$blocksAsMaterial(Item item, CallbackInfoReturnable<Integer> cir) {
		int tier = 0;
		// Any copper block counts: every oxidation stage, waxed or not.
		if (Items.COPPER_BLOCK.asList().contains(item)) tier = 1;
		else if (item == Items.GOLD_BLOCK) tier = 2;
		else if (item == Items.IRON_BLOCK) tier = 3;
		else if (item == Items.DIAMOND_BLOCK) tier = 4;
		else if (item == Items.NETHERITE_BLOCK) tier = 5;
		cir.setReturnValue(tier);
	}

	/**
	 * Tier speeds come from here, NOT from config/serilum/seaworthyboats.json: boats are steered client-side
	 * and Seaworthy doesn't sync its config, so each player's own (default) config was being used.
	 * Shipping the table in this jar keeps server and every client identical.
	 * Only applies in water; on ice/land the boat behaves like vanilla.
	 */
	@Inject(method = "getSpeedMultiplier", at = @At("HEAD"), cancellable = true)
	private static void season6$tierSpeed(int tier, CallbackInfoReturnable<Double> cir) {
		cir.setReturnValue(BoatSpeedContext.inWater ? BoatSpeedContext.speedFor(tier) : 1.0D);
	}

	@Inject(method = "getTierUnit", at = @At("HEAD"), cancellable = true)
	private static void season6$blockUnit(int tier, int amount, CallbackInfoReturnable<MutableComponent> cir) {
		cir.setReturnValue(Component.literal(amount == 1 ? "Block" : "Blocks"));
	}
}
