package net.season6.backpack;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.AbstractMountInventoryMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * A personal 27-slot backpack per player.
 *
 * Players with the client mod see it as a panel above their inventory screen: its slots are appended to the
 * player's InventoryMenu (after vanilla's slot 45, so vanilla slot numbers never change). Everyone can also
 * open it as a regular chest window with /backpack or by sneaking and pressing the swap-hands key (F).
 */
public final class Backpack {
	public static final int SIZE = 27;
	/** Key in the player's save data. */
	public static final String SAVE_KEY = "backpack_items";

	/** Index of the first backpack slot in a player's InventoryMenu (vanilla uses 0..45). */
	public static final int FIRST_MENU_SLOT = InventoryMenu.SHIELD_SLOT + 1;
	public static final int END_MENU_SLOT = FIRST_MENU_SLOT + SIZE;

	// Layout of the panel drawn above the inventory screen, relative to the inventory window's top-left corner.
	// The panel is 78px tall (chest header + 3 rows + bottom border) and overlaps the window's top edge by 4px.
	public static final int PANEL_OFFSET = 74;
	public static final int SLOT_X = 8;
	public static final int SLOT_Y = -PANEL_OFFSET + 18;

	public static final Component TITLE = Component.translatableWithFallback("container.backpack.backpack", "Backpack");

	private Backpack() {
	}

	public static SimpleContainer get(final Player player) {
		return ((BackpackHolder) player).backpack$getBackpack();
	}

	/**
	 * Storage screens: chests of every size (incl. ender chest, barrel, chest boats/minecarts), shulker boxes, hoppers,
	 * dispensers/droppers. Their backpack panel always sits right of the window.
	 */
	public static boolean isStorageMenu(final AbstractContainerMenu menu) {
		return menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu || menu instanceof HopperMenu || menu instanceof DispenserMenu;
	}

	/**
	 * Every vanilla menu that shows the player inventory and adds it last with {@code addStandardInventorySlots}, so the
	 * backpack slots can go at the end without changing the menu's own slot numbers: storage menus, furnace / blast
	 * furnace / smoker, beacon, brewing stand, cartography table, crafting table, enchanting table, grindstone, horse /
	 * donkey / llama / camel / nautilus inventories, anvil, smithing table, loom, villager / wandering trader trading,
	 * stonecutter. The crafter adds a slot after the inventory ({@code CrafterMenuMixin}); Alex's Mobs' transmutation
	 * table adds the inventory with its own loop ({@code TransmutationTableMenuMixin}). The player's own InventoryMenu
	 * has its own layout.
	 */
	public static boolean addsInventoryLast(final AbstractContainerMenu menu) {
		return isStorageMenu(menu)
			|| menu instanceof AbstractFurnaceMenu
			|| menu instanceof BeaconMenu
			|| menu instanceof BrewingStandMenu
			|| menu instanceof CartographyTableMenu
			|| menu instanceof CraftingMenu
			|| menu instanceof EnchantmentMenu
			|| menu instanceof GrindstoneMenu
			|| menu instanceof AbstractMountInventoryMenu
			|| menu instanceof ItemCombinerMenu
			|| menu instanceof LoomMenu
			|| menu instanceof MerchantMenu
			|| menu instanceof StonecutterMenu;
	}

	/** Menu index of the first backpack slot in any menu other than the player's InventoryMenu, or -1. */
	public static int firstStorageMenuSlot(final AbstractContainerMenu menu) {
		return ((BackpackMenu) menu).backpack$getFirstSlot();
	}

	public static boolean isBackpackMenuSlot(final AbstractContainerMenu menu, final int slot) {
		int first = firstStorageMenuSlot(menu);
		return first >= 0 && slot >= first && slot < first + SIZE;
	}

	/**
	 * Set on the client while it builds the menu for a screen titled with our backpack title (the /backpack chest
	 * window): that chest already shows the backpack, so it gets no second backpack panel. The server decides the same
	 * by the chest's container.
	 */
	public static volatile boolean openingOwnBackpackScreen = false;

	public static boolean menuHasBackpack(final InventoryMenu menu) {
		return menu.slots.size() >= END_MENU_SLOT;
	}

	public static void open(final ServerPlayer player) {
		SimpleContainer container = get(player);
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.threeRows(id, inventory, container), TITLE));
	}

	public static void save(final SimpleContainer container, final ValueOutput output) {
		ValueOutput.TypedOutputList<ItemStackWithSlot> list = output.list(SAVE_KEY, ItemStackWithSlot.CODEC);
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack stack = container.getItem(i);
			if (!stack.isEmpty()) {
				list.add(new ItemStackWithSlot(i, stack));
			}
		}
	}

	public static void load(final SimpleContainer container, final ValueInput input) {
		container.clearContent();
		for (ItemStackWithSlot entry : input.listOrEmpty(SAVE_KEY, ItemStackWithSlot.CODEC)) {
			if (entry.isValidInContainer(container.getContainerSize())) {
				container.setItem(entry.slot(), entry.stack());
			}
		}
	}

	/** Same rules as the normal inventory on death: curse-of-vanishing items disappear, everything else drops. */
	public static void dropOnDeath(final Player player) {
		SimpleContainer container = get(player);
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack stack = container.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			container.setItem(i, ItemStack.EMPTY);
			if (!EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
				player.drop(stack, true, false);
			}
		}
	}

	public static void copy(final Player from, final Player to) {
		SimpleContainer source = get(from);
		SimpleContainer target = get(to);
		for (int i = 0; i < SIZE; i++) {
			target.setItem(i, source.getItem(i).copy());
		}
	}
}
