package net.season6.capes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.season6.capes.CapeSlot;

/**
 * Appends the cape slot to the player's InventoryMenu. Client and server must append slots in the same order, and the
 * backpack (default priority, menu slots 46..72) and wide_hotbar (priority 1100, the next 12) hard-code theirs, so
 * this runs last (priority 1200): the cape slot is the menu's last slot (85 with both mods, 46 with neither). The
 * capes mod is on every client (it registers items), so the slot is always there on both sides.
 */
@Mixin(value = InventoryMenu.class, priority = 1200)
abstract class InventoryMenuMixin implements CapeSlot.MenuHolder {
	@Unique
	private int capes$capeSlot = -1;

	@Override
	public int capes$capeSlot() {
		return capes$capeSlot;
	}

	@Override
	public void capes$setCapeSlot(int index) {
		capes$capeSlot = index;
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void capes$addCapeSlot(Inventory inventory, boolean active, Player owner, CallbackInfo ci) {
		InventoryMenu self = (InventoryMenu) (Object) this;
		capes$capeSlot = self.slots.size();
		((AbstractContainerMenuAccessor) this).capes$addSlot(new CapeSlot.CapeSlotView(new CapeSlot.CapeContainer(owner), CapeSlot.X, CapeSlot.Y));
	}
}
