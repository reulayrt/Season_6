package net.season6.dragons.mixin;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import net.season6.dragons.DragonKind;
import net.season6.dragons.arena.ArenaRules;

/** Explosions in an arena (TNT, beds, crystals...) only break what players may break: the floor and what was built. */
@Mixin(ServerExplosion.class)
abstract class ServerExplosionMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@ModifyVariable(method = "interactWithBlocks", at = @At("HEAD"), argsOnly = true)
	private List<BlockPos> dragons$arenaBlocks(List<BlockPos> blocks) {
		if (!DragonKind.isArena(level)) return blocks;
		List<BlockPos> out = new ArrayList<>(blocks.size());
		for (BlockPos p : blocks) if (ArenaRules.mayBreak(level, p)) out.add(p);
		return out;
	}
}
