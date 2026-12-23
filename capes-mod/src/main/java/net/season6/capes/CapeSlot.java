package net.season6.capes;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The cape slot. What a player wears is an attachment on the player ({@link #WORN}): saved with them, synced to every
 * client that sees them (so everyone sees the cape and its trail), copied on respawn only if it wasn't dropped (it
 * drops on death like armor, see {@code mixin.PlayerMixin}). The inventory screen shows it as one more slot of the
 * player's InventoryMenu, appended after the backpack's and wide_hotbar's slots ({@code mixin.InventoryMenuMixin}).
 */
public final class CapeSlot {
	public static final AttachmentType<ItemStack> WORN = AttachmentRegistry.create(Capes.id("worn"),
			b -> b.persistent(ItemStack.OPTIONAL_CODEC).copyOnDeath().syncWith(ItemStack.OPTIONAL_STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Slot position in the survival inventory, right of the player and above the offhand slot. */
	public static final int X = 77, Y = 44;
	/** Empty-slot icon (gui atlas). */
	public static final Identifier ICON = Capes.id("container/slot/cape");
	/** The 18×18 slot frame the screens draw under it (a slot frame on the inventory picture). */
	public static final Identifier FRAME = Capes.id("container/cape_slot");

	private CapeSlot() {
	}

	static void init() {
	}

	public static ItemStack get(Player player) {
		ItemStack s = player.getAttached(WORN);
		return s == null ? ItemStack.EMPTY : s;
	}

	/** The worn cape's type, or null. */
	public static CapeType type(Player player) {
		return get(player).getItem() instanceof CapeItem c ? c.type : null;
	}

	public static void set(Player player, ItemStack stack) {
		if (stack.isEmpty()) {
			player.removeAttached(WORN);
		} else {
			player.setAttached(WORN, stack);
		}
		if (!player.level().isClientSide()) CapeBuffs.apply(player);
	}

	/** Menu duck: where the cape slot is in a player's InventoryMenu (-1: none). */
	public interface MenuHolder {
		int capes$capeSlot();

		void capes$setCapeSlot(int index);
	}

	public static int slotIndex(AbstractContainerMenu menu) {
		return menu instanceof MenuHolder h ? h.capes$capeSlot() : -1;
	}

	/** The one-item container behind the slot: reads and writes the attachment. */
	public static final class CapeContainer implements Container {
		private final Player player;

		public CapeContainer(Player player) {
			this.player = player;
		}

		@Override
		public int getContainerSize() {
			return 1;
		}

		@Override
		public boolean isEmpty() {
			return get(player).isEmpty();
		}

		@Override
		public ItemStack getItem(int slot) {
			return get(player);
		}

		@Override
		public ItemStack removeItem(int slot, int count) {
			ItemStack s = get(player);
			if (s.isEmpty() || count <= 0) return ItemStack.EMPTY;
			ItemStack out = s.copy();
			set(player, ItemStack.EMPTY);
			return out;
		}

		@Override
		public ItemStack removeItemNoUpdate(int slot) {
			ItemStack s = get(player);
			player.removeAttached(WORN);
			return s;
		}

		@Override
		public void setItem(int slot, ItemStack stack) {
			set(player, stack);
		}

		@Override
		public int getMaxStackSize() {
			return 1;
		}

		@Override
		public void setChanged() {
			// the stack inside may have changed (renamed): store it again so it saves and syncs
			if (!player.level().isClientSide()) set(player, get(player).copy());
		}

		@Override
		public boolean stillValid(Player p) {
			return p == player;
		}

		@Override
		public void clearContent() {
			set(player, ItemStack.EMPTY);
		}
	}

	/** The slot itself: capes only, one at a time, with a cape outline when empty. */
	public static final class CapeSlotView extends Slot {
		public CapeSlotView(Container container, int x, int y) {
			super(container, 0, x, y);
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return stack.getItem() instanceof CapeItem;
		}

		@Override
		public int getMaxStackSize() {
			return 1;
		}

		@Override
		public Identifier getNoItemIcon() {
			return ICON;
		}
	}
}
