package net.season6.dragons.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.season6.dragons.DragonKind;
import net.season6.dragons.arena.ArenaRules;

/**
 * In an arena survival players place blocks only over the fighting floor and under the build ceiling
 * ({@link ArenaRules#mayPlace}). Checked on the final placement position (after scaffolding etc. moved it), both sides.
 */
@Mixin(BlockItem.class)
abstract class BlockItemMixin {
	@WrapOperation(method = "place", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/BlockItem;getPlacementState(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState dragons$arenaPlacement(BlockItem self, BlockPlaceContext ctx, Operation<BlockState> op) {
		Player p = ctx.getPlayer();
		if (p != null && !p.isCreative() && !p.isSpectator() && DragonKind.isArena(ctx.getLevel()) && !ArenaRules.mayPlace(ctx.getLevel(), ctx.getClickedPos()))
			return null; // place() then fails
		return op.call(self, ctx);
	}
}
