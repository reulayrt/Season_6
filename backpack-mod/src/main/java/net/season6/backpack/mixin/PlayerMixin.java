package net.season6.backpack.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.season6.backpack.Backpack;
import net.season6.backpack.BackpackHolder;

@Mixin(Player.class)
abstract class PlayerMixin implements BackpackHolder {
	@Unique
	private SimpleContainer backpack$backpack;

	@Override
	public SimpleContainer backpack$getBackpack() {
		// Lazy so it exists even while the Player constructor is still building the InventoryMenu.
		if (this.backpack$backpack == null) {
			this.backpack$backpack = new SimpleContainer(Backpack.SIZE);
		}
		return this.backpack$backpack;
	}

	@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
	private void backpack$saveBackpack(final ValueOutput output, final CallbackInfo ci) {
		Backpack.save(this.backpack$getBackpack(), output);
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void backpack$loadBackpack(final ValueInput input, final CallbackInfo ci) {
		Backpack.load(this.backpack$getBackpack(), input);
	}

	@Inject(method = "dropEquipment", at = @At("TAIL"))
	private void backpack$dropBackpack(final ServerLevel level, final CallbackInfo ci) {
		if (!level.getGameRules().get(GameRules.KEEP_INVENTORY)) {
			Backpack.dropOnDeath((Player) (Object) this);
		}
	}
}
