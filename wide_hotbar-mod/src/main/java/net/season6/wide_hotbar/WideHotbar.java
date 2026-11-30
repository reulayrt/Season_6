package net.season6.wide_hotbar;

import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * A 15-slot hotbar (vanilla's 9 plus 6 on its right) and 6 tool slots (above the hotbar's left end).
 *
 * <p>Hotbar <b>positions</b> 0..14 are what the player sees, left to right. Positions 0..8 are vanilla's inventory
 * slots 0..8; positions 9..14 are new slots stored in the player's {@link Inventory} as inventory <b>indices</b>
 * 43..48 (vanilla uses 0..35 for items and 36..42 for equipment). The 6 tool slots are indices 49..54 and only take
 * items in the {@code #wide_hotbar:tool_slot} item tag. {@code Inventory.selected} holds the index, so everything
 * that does {@code inventory.getItem(inventory.getSelectedSlot())} keeps working.
 *
 * <p>Only players whose client has the mod (handshake in {@link WideHotbarNetworking}) can select the new slots or
 * have items put into them; the slots exist for everyone so nothing is lost when switching clients.
 */
public final class WideHotbar {
	public static final String MOD_ID = "wide_hotbar";

	public static final int VANILLA_SIZE = Inventory.SELECTION_SIZE;
	/** Hotbar slots 10-15. */
	public static final int EXTRA_SIZE = 6;
	public static final int TOOL_SIZE = 6;
	/** Everything this mod stores in the Inventory: hotbar slots 10-15, then tool slots 1-6. */
	public static final int ADDED_SIZE = EXTRA_SIZE + TOOL_SIZE;
	/** Hotbar positions. */
	public static final int SIZE = VANILLA_SIZE + EXTRA_SIZE;

	/** Inventory index of hotbar slot 10: right after vanilla's items (0..35) and equipment (36..42). */
	public static final int FIRST_EXTRA_INDEX = Inventory.INVENTORY_SIZE + Inventory.EQUIPMENT_SLOT_MAPPING.size();
	public static final int FIRST_TOOL_INDEX = FIRST_EXTRA_INDEX + EXTRA_SIZE;
	public static final int END_ADDED_INDEX = FIRST_EXTRA_INDEX + ADDED_SIZE;

	/** Scroll-wheel order: tool slots 1-6, then hotbar slots 1-15, then around again. */
	private static final int[] SCROLL_ORDER = new int[TOOL_SIZE + SIZE];

	static {
		for (int i = 0; i < TOOL_SIZE; i++) {
			SCROLL_ORDER[i] = FIRST_TOOL_INDEX + i;
		}
		for (int position = 0; position < SIZE; position++) {
			SCROLL_ORDER[TOOL_SIZE + position] = toIndex(position);
		}
	}

	/** Items allowed in the tool slots (data/wide_hotbar/tags/item/tool_slot.json). */
	public static final TagKey<Item> TOOL_TAG = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, "tool_slot"));

	/** Key in the player's save data: slots 0..5 = hotbar 10-15, 6..11 = tool slots 1-6. */
	public static final String SAVE_KEY = "wide_hotbar_items";

	private WideHotbar() {
	}

	/** Hotbar slots 10-15. */
	public static boolean isExtra(final int index) {
		return index >= FIRST_EXTRA_INDEX && index < FIRST_TOOL_INDEX;
	}

	public static boolean isTool(final int index) {
		return index >= FIRST_TOOL_INDEX && index < END_ADDED_INDEX;
	}

	/** Any slot this mod adds (hotbar 10-15 or a tool slot). */
	public static boolean isAdded(final int index) {
		return index >= FIRST_EXTRA_INDEX && index < END_ADDED_INDEX;
	}

	public static boolean isToolItem(final ItemStack stack) {
		return stack.is(TOOL_TAG);
	}

	/** Hotbar position (0..14) → inventory index. */
	public static int toIndex(final int position) {
		return position < VANILLA_SIZE ? position : FIRST_EXTRA_INDEX + position - VANILLA_SIZE;
	}

	/** Inventory index → hotbar position (0..14); anything else (tool slots included) maps to 0. */
	public static int toPosition(final int index) {
		if (index >= 0 && index < VANILLA_SIZE) {
			return index;
		}
		return isExtra(index) ? VANILLA_SIZE + index - FIRST_EXTRA_INDEX : 0;
	}

	public static int scrollSize() {
		return SCROLL_ORDER.length;
	}

	/** Inventory index → place in the scroll order (unknown → hotbar slot 1). */
	public static int toScrollPosition(final int index) {
		for (int i = 0; i < SCROLL_ORDER.length; i++) {
			if (SCROLL_ORDER[i] == index) {
				return i;
			}
		}
		return TOOL_SIZE;
	}

	public static int fromScrollPosition(final int scrollPosition) {
		return SCROLL_ORDER[Math.floorMod(scrollPosition, SCROLL_ORDER.length)];
	}

	public static boolean enabled(final Player player) {
		return player != null && WideHotbarNetworking.isEnabled(player);
	}

	/** The 12 stored slots: index - FIRST_EXTRA_INDEX. */
	public static NonNullList<ItemStack> added(final Inventory inventory) {
		return ((ExtraSlotsHolder) inventory).wide_hotbar$getExtras();
	}

	/** Menu index of the first added slot (hotbar 10-15, then tools 1-6) in an InventoryMenu or storage menu, or -1. */
	public static int firstMenuSlot(final AbstractContainerMenu menu) {
		return ((ExtraMenuHolder) menu).wide_hotbar$getFirstExtraSlot();
	}

	/**
	 * Storage screens that also show the added slots: chests of every size (incl. ender chest, barrel, chest
	 * boats/minecarts), shulker boxes, hoppers, dispensers/droppers. Same list as the backpack mod's.
	 */
	public static boolean isStorageMenu(final AbstractContainerMenu menu) {
		return menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu || menu instanceof HopperMenu || menu instanceof DispenserMenu;
	}

	public static boolean isAddedMenuSlot(final AbstractContainerMenu menu, final int slot) {
		int first = firstMenuSlot(menu);
		return first >= 0 && slot >= first && slot < first + ADDED_SIZE;
	}

	public static boolean isToolMenuSlot(final AbstractContainerMenu menu, final int slot) {
		return isAddedMenuSlot(menu, slot) && slot - firstMenuSlot(menu) >= EXTRA_SIZE;
	}

	public static void save(final Inventory inventory, final ValueOutput output) {
		NonNullList<ItemStack> added = added(inventory);
		ValueOutput.TypedOutputList<ItemStackWithSlot> list = output.list(SAVE_KEY, ItemStackWithSlot.CODEC);
		for (int i = 0; i < added.size(); i++) {
			ItemStack stack = added.get(i);
			if (!stack.isEmpty()) {
				list.add(new ItemStackWithSlot(i, stack));
			}
		}
	}

	public static void load(final Inventory inventory, final ValueInput input) {
		NonNullList<ItemStack> added = added(inventory);
		added.clear();
		for (ItemStackWithSlot entry : input.listOrEmpty(SAVE_KEY, ItemStackWithSlot.CODEC)) {
			if (entry.isValidInContainer(added.size())) {
				added.set(entry.slot(), entry.stack());
			}
		}
	}
}
