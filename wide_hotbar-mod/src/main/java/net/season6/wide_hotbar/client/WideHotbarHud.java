package net.season6.wide_hotbar.client;

import java.lang.reflect.Field;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.mixin.client.HudAccessor;

/**
 * Vanilla's hotbar (Hud.extractItemHotbar) with 15 slots: the same 20px slots, so the bar is wider (302px instead of
 * 182px) rather than the slots smaller. The bar is built from pieces of vanilla's hotbar sprite, so resource packs
 * still apply. Offhand slot and attack indicator move out with the bar's ends.
 */
public final class WideHotbarHud {
	private static final Identifier HOTBAR_SPRITE = Identifier.withDefaultNamespace("hud/hotbar");
	private static final Identifier HOTBAR_SELECTION_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_selection");
	private static final Identifier HOTBAR_OFFHAND_LEFT_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_offhand_left");
	private static final Identifier HOTBAR_OFFHAND_RIGHT_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_offhand_right");
	private static final Identifier HOTBAR_ATTACK_INDICATOR_BACKGROUND_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_background");
	private static final Identifier HOTBAR_ATTACK_INDICATOR_PROGRESS_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_progress");

	/** Vanilla sprite: 1px edge + 9 slots of 20px + 1px edge. */
	private static final int SPRITE_WIDTH = 182;
	private static final int SPRITE_HEIGHT = 22;
	public static final int WIDTH = 1 + WideHotbar.SIZE * 20 + 1;
	public static final int HALF_WIDTH = WIDTH / 2;

	private static final boolean IMMERSIVE_UI = FabricLoader.getInstance().isModLoaded("immersiveui");
	private static double shownPosition = -1;
	private static long lastFrameNanos;

	private WideHotbarHud() {
	}

	public static void extract(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!(minecraft.getCameraEntity() instanceof Player player)) {
			return;
		}
		HudAccessor hud = (HudAccessor) minecraft.gui.hud;
		Inventory inventory = player.getInventory();
		ItemStack offhand = player.getOffhandItem();
		HumanoidArm offhandArm = player.getMainArm().getOpposite();
		int screenCenter = graphics.guiWidth() / 2;
		int left = screenCenter - HALF_WIDTH;
		int right = left + WIDTH;
		int top = graphics.guiHeight() - 22;

		// Edge + slots 1-8, then six copies of a middle slot, then the last slot + edge.
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, SPRITE_WIDTH, SPRITE_HEIGHT, 0, 0, left, top, 161, SPRITE_HEIGHT);
		for (int k = 0; k < WideHotbar.EXTRA_SIZE; k++) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, SPRITE_WIDTH, SPRITE_HEIGHT, 21, 0, left + 161 + k * 20, top, 20, SPRITE_HEIGHT);
		}
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, SPRITE_WIDTH, SPRITE_HEIGHT, 161, 0, left + 161 + WideHotbar.EXTRA_SIZE * 20, top, 21, SPRITE_HEIGHT);

		int selected = WideHotbar.toPosition(inventory.getSelectedSlot());
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SELECTION_SPRITE, left - 1 + (int) Math.round(selectionPosition(selected) * 20), top - 1, 24, 23);

		if (!offhand.isEmpty()) {
			if (offhandArm == HumanoidArm.LEFT) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_OFFHAND_LEFT_SPRITE, left - 29, graphics.guiHeight() - 23, 29, 24);
			} else {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_OFFHAND_RIGHT_SPRITE, right, graphics.guiHeight() - 23, 29, 24);
			}
		}

		int seed = 1;
		int itemY = graphics.guiHeight() - 16 - 3;
		for (int position = 0; position < WideHotbar.SIZE; position++) {
			ItemStack stack = inventory.getItem(WideHotbar.toIndex(position));
			hud.wide_hotbar$extractSlot(graphics, left + 3 + position * 20, itemY, deltaTracker, player, stack, seed++);
		}
		if (!offhand.isEmpty()) {
			int x = offhandArm == HumanoidArm.LEFT ? left - 26 : right + 10;
			hud.wide_hotbar$extractSlot(graphics, x, itemY, deltaTracker, player, offhand, seed++);
		}

		if (minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR && minecraft.player != null) {
			float attackStrengthScale = minecraft.player.getAttackStrengthScale(0.0F);
			if (attackStrengthScale < 1.0F) {
				int y = graphics.guiHeight() - 20;
				int x = offhandArm == HumanoidArm.RIGHT ? left - 22 : right + 6;
				int progress = (int) (attackStrengthScale * 19.0F);
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_ATTACK_INDICATOR_BACKGROUND_SPRITE, x, y, 18, 18);
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_ATTACK_INDICATOR_PROGRESS_SPRITE, 18, 18, 0, 18 - progress, x, y + 18 - progress, 18, progress);
			}
		}
	}

	/**
	 * Where to draw the selection box. With Immersive UI (whose own sliding box only knows 9 slots) the box slides
	 * like theirs does; otherwise it jumps like vanilla.
	 */
	private static double selectionPosition(final int target) {
		long now = System.nanoTime();
		double seconds = lastFrameNanos == 0 ? 0 : Math.min((now - lastFrameNanos) / 1.0e9, 0.25);
		lastFrameNanos = now;
		if (shownPosition < 0 || !ImmersiveUiConfig.animate()) {
			shownPosition = target;
			return target;
		}
		double step = 1.0 - Math.exp(-seconds * 14.0 * ImmersiveUiConfig.speed());
		shownPosition += (target - shownPosition) * Mth.clamp(step, 0.0, 1.0);
		if (Math.abs(shownPosition - target) < 0.02) {
			shownPosition = target;
		}
		return shownPosition;
	}

	/** Reads Immersive UI's "hotbar selector animation" settings, if that mod is installed. */
	private static final class ImmersiveUiConfig {
		private static Field configField;
		private static Field inventoryField;
		private static Field enabledField;
		private static Field speedField;
		private static boolean failed = !IMMERSIVE_UI;

		static boolean animate() {
			if (!IMMERSIVE_UI) {
				return false;
			}
			Object category = category();
			try {
				return category == null || enabledField.getBoolean(category);
			} catch (ReflectiveOperationException | RuntimeException e) {
				return true;
			}
		}

		static double speed() {
			Object category = category();
			try {
				return category == null ? 1.0 : Mth.clamp(speedField.getDouble(category), 0.1, 10.0);
			} catch (ReflectiveOperationException | RuntimeException e) {
				return 1.0;
			}
		}

		private static Object category() {
			if (failed) {
				return null;
			}
			try {
				if (configField == null) {
					Class<?> main = Class.forName("it.hurts.shatterbyte.immersiveui.ImmersiveUI");
					configField = main.getField("CONFIG");
					Object config = configField.get(null);
					inventoryField = config.getClass().getField("inventory");
					Object category = inventoryField.get(config);
					enabledField = category.getClass().getField("enableHotbarSelectorAnimation");
					speedField = category.getClass().getField("hotbarSelectorSpeed");
				}
				return inventoryField.get(configField.get(null));
			} catch (ReflectiveOperationException | RuntimeException e) {
				failed = true;
				return null;
			}
		}
	}
}
