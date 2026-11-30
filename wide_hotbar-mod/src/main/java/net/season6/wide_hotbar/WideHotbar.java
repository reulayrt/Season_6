package net.season6.wide_hotbar;

import net.minecraft.core.NonNullList;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * A 15-slot hotbar: vanilla's 9 plus 6 extra slots on its right.
 *
 * <p>Hotbar <b>positions</b> 0..14 are what the player sees, left to right. Positions 0..8 are vanilla's inventory
 * slots 0..8; positions 9..14 are 6 new slots stored in the player's {@link Inventory}, addressed as inventory
 * <b>indices</b> 43..48 (vanilla uses 0..35 for items and 36..42 for equipment). {@code Inventory.selected} holds the
 * index, so everything that does {@code inventory.getItem(inventory.getSelectedSlot())} keeps working.
 *
 * <p>Only players whose client has the mod (handshake in {@link WideHotbarNetworking}) can select the extra slots or
 * have items put into them; the slots exist for everyone so nothing is lost when switching clients.
 */
public final class WideHotbar {
	public static final String MOD_ID = "wide_hotbar";

	public static final int VANILLA_SIZE = Inventory.SELECTION_SIZE;
	public static final int EXTRA_SIZE = 6;
	public static final int SIZE = VANILLA_SIZE + EXTRA_SIZE;
	/** Inventory index of the first extra slot: right after vanilla's items (0..35) and equipment (36..42). */
	public static final int FIRST_EXTRA_INDEX = Inventory.INVENTORY_SIZE + Inventory.EQUIPMENT_SLOT_MAPPING.size();
	public static final int END_EXTRA_INDEX = FIRST_EXTRA_INDEX + EXTRA_SIZE;

	/** Key in the player's save data. */
	public static final String SAVE_KEY = "wide_hotbar_items";

	private WideHotbar() {
	}

	public static boolean isExtra(final int index) {
		return index >= FIRST_EXTRA_INDEX && index < END_EXTRA_INDEX;
	}

	/** Hotbar position (0..14) → inventory index. */
	public static int toIndex(final int position) {
		return position < VANILLA_SIZE ? position : FIRST_EXTRA_INDEX + position - VANILLA_SIZE;
	}

	/** Inventory index → hotbar position (0..14); anything else maps to 0. */
	public static int toPosition(final int index) {
		if (index >= 0 && index < VANILLA_SIZE) {
			return index;
		}
		return isExtra(index) ? VANILLA_SIZE + index - FIRST_EXTRA_INDEX : 0;
	}

	public static boolean enabled(final Player player) {
		return player != null && WideHotbarNetworking.isEnabled(player);
	}

	public static NonNullList<ItemStack> extras(final Inventory inventory) {
		return ((ExtraSlotsHolder) inventory).wide_hotbar$getExtras();
	}

	/** Menu index of the first extra slot in this player's InventoryMenu, or -1 if it has none. */
	public static int firstMenuSlot(final AbstractContainerMenu menu) {
		return menu instanceof InventoryMenu && menu instanceof ExtraMenuHolder holder ? holder.wide_hotbar$getFirstExtraSlot() : -1;
	}

	public static boolean isExtraMenuSlot(final AbstractContainerMenu menu, final int slot) {
		int first = firstMenuSlot(menu);
		return first >= 0 && slot >= first && slot < first + EXTRA_SIZE;
	}

	public static void save(final Inventory inventory, final ValueOutput output) {
		NonNullList<ItemStack> extras = extras(inventory);
		ValueOutput.TypedOutputList<ItemStackWithSlot> list = output.list(SAVE_KEY, ItemStackWithSlot.CODEC);
		for (int i = 0; i < extras.size(); i++) {
			ItemStack stack = extras.get(i);
			if (!stack.isEmpty()) {
				list.add(new ItemStackWithSlot(i, stack));
			}
		}
	}

	public static void load(final Inventory inventory, final ValueInput input) {
		NonNullList<ItemStack> extras = extras(inventory);
		extras.clear();
		for (ItemStackWithSlot entry : input.listOrEmpty(SAVE_KEY, ItemStackWithSlot.CODEC)) {
			if (entry.isValidInContainer(extras.size())) {
				extras.set(entry.slot(), entry.stack());
			}
		}
	}
}
