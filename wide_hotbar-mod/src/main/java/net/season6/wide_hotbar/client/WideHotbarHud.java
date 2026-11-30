package net.season6.wide_hotbar.client;

import java.lang.reflect.Field;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import net.minecraft.client.gui.contextualbar.ExperienceBar;
import net.minecraft.client.gui.contextualbar.JumpableVehicleBar;
import net.minecraft.client.gui.contextualbar.LocatorBar;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.WaypointStyle;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.waypoints.PartialTickSupplier;
import net.minecraft.world.waypoints.TrackedWaypoint;
import net.minecraft.world.waypoints.Waypoint;
import net.season6.wide_hotbar.ToolSlot;
import net.season6.wide_hotbar.WideHotbar;
import net.season6.wide_hotbar.mixin.client.HudAccessor;

/**
 * The HUD with the wide hotbar (when the handshake is on):
 * <pre>
 *  [armor            ]
 *  [hearts           ]                              [air         ]
 *  [tool slots 1-6   ]                              [food        ]
 *  [                 ][===== XP / locator / jump =====]
 *  [hotbar slots 1-15 .......................................... ]
 * </pre>
 * The hotbar (302px, vanilla 182) and the tool row are built from pieces of vanilla's hotbar sprite, so resource packs
 * still apply, with the same 20px slots. Hearts and armour are vanilla's drawing moved left/up (other mods drawing
 * inside them, like DetailArmorBar, move along); food, air and mount hearts are moved right. The contextual bar is
 * redrawn narrower between the tool row and the food.
 */
public final class WideHotbarHud {
	private static final Identifier HOTBAR_SPRITE = Identifier.withDefaultNamespace("hud/hotbar");
	private static final Identifier HOTBAR_SELECTION_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_selection");
	private static final Identifier HOTBAR_OFFHAND_LEFT_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_offhand_left");
	private static final Identifier HOTBAR_OFFHAND_RIGHT_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_offhand_right");
	private static final Identifier HOTBAR_ATTACK_INDICATOR_BACKGROUND_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_background");
	private static final Identifier HOTBAR_ATTACK_INDICATOR_PROGRESS_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_progress");
	private static final Identifier EXPERIENCE_BAR_BACKGROUND_SPRITE = Identifier.withDefaultNamespace("hud/experience_bar_background");
	private static final Identifier EXPERIENCE_BAR_PROGRESS_SPRITE = Identifier.withDefaultNamespace("hud/experience_bar_progress");
	private static final Identifier JUMP_BAR_BACKGROUND_SPRITE = Identifier.withDefaultNamespace("hud/jump_bar_background");
	private static final Identifier JUMP_BAR_COOLDOWN_SPRITE = Identifier.withDefaultNamespace("hud/jump_bar_cooldown");
	private static final Identifier JUMP_BAR_PROGRESS_SPRITE = Identifier.withDefaultNamespace("hud/jump_bar_progress");
	private static final Identifier LOCATOR_BAR_BACKGROUND = Identifier.withDefaultNamespace("hud/locator_bar_background");
	private static final Identifier LOCATOR_BAR_ARROW_UP = Identifier.withDefaultNamespace("hud/locator_bar_arrow_up");
	private static final Identifier LOCATOR_BAR_ARROW_DOWN = Identifier.withDefaultNamespace("hud/locator_bar_arrow_down");

	/** Vanilla hotbar sprite: 1px edge + 9 slots of 20px + 1px edge. */
	private static final int SPRITE_WIDTH = 182;
	private static final int SPRITE_HEIGHT = 22;
	public static final int WIDTH = 1 + WideHotbar.SIZE * 20 + 1;
	public static final int HALF_WIDTH = WIDTH / 2;
	private static final int VANILLA_HALF_WIDTH = 91;
	public static final int TOOL_ROW_WIDTH = 1 + WideHotbar.TOOL_SIZE * 20 + 1;
	/** Space between the tool row and the hotbar. */
	private static final int ROW_GAP = 2;
	/** Distance from the bottom of the screen to the top of the tool row. */
	private static final int TOOL_ROW_TOP = SPRITE_HEIGHT + ROW_GAP + SPRITE_HEIGHT;

	/** Hearts + armour: vanilla x is centre-91, ours the hotbar's left end; vanilla y is bottom-39, ours above the tool row. */
	private static final int LEFT_SHIFT = VANILLA_HALF_WIDTH - HALF_WIDTH;
	private static final int HEARTS_RAISE = (TOOL_ROW_TOP + 10) - 39;
	/** Food, air, mount hearts: right-aligned with the hotbar's right end. */
	private static final int RIGHT_SHIFT = HALF_WIDTH - VANILLA_HALF_WIDTH;
	/** Food row is 10 icons, 8px apart, 9px wide. */
	private static final int FOOD_WIDTH = 9 * 8 + 9;
	/** Contextual bar (XP etc.): from the tool row's right end to the food's left end, 1px gap each side. */
	private static final int BAR_LEFT = -HALF_WIDTH + TOOL_ROW_WIDTH + 1;
	private static final int BAR_WIDTH = (HALF_WIDTH - FOOD_WIDTH - 1) - BAR_LEFT;
	private static final int BAR_SPRITE_WIDTH = 182;

	private static final boolean IMMERSIVE_UI = FabricLoader.getInstance().isModLoaded("immersiveui");
	private static double shownPosition = -1;
	private static boolean shownToolRow;
	private static long lastFrameNanos;

	private WideHotbarHud() {
	}

	static void register() {
		HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, vanilla -> (graphics, deltaTracker) -> {
			if (WideHotbarClient.enabled()) {
				extractHotbar(graphics, deltaTracker);
			} else {
				vanilla.extractRenderState(graphics, deltaTracker);
			}
		});
		HudElementRegistry.replaceElement(VanillaHudElements.HEALTH_BAR, vanilla -> shifted(vanilla, LEFT_SHIFT, -HEARTS_RAISE));
		HudElementRegistry.replaceElement(VanillaHudElements.ARMOR_BAR, vanilla -> shifted(vanilla, LEFT_SHIFT, -HEARTS_RAISE));
		HudElementRegistry.replaceElement(VanillaHudElements.FOOD_BAR, vanilla -> shifted(vanilla, RIGHT_SHIFT, 0));
		HudElementRegistry.replaceElement(VanillaHudElements.AIR_BAR, vanilla -> shifted(vanilla, RIGHT_SHIFT, 0));
		HudElementRegistry.replaceElement(VanillaHudElements.MOUNT_HEALTH, vanilla -> shifted(vanilla, RIGHT_SHIFT, 0));
		HudElementRegistry.replaceElement(VanillaHudElements.EXPERIENCE_LEVEL, vanilla -> shifted(vanilla, BAR_LEFT + BAR_WIDTH / 2, 0));
	}

	private static HudElement shifted(final HudElement vanilla, final int dx, final int dy) {
		return (graphics, deltaTracker) -> {
			if (!WideHotbarClient.enabled()) {
				vanilla.extractRenderState(graphics, deltaTracker);
				return;
			}
			graphics.pose().pushMatrix();
			graphics.pose().translate(dx, dy);
			vanilla.extractRenderState(graphics, deltaTracker);
			graphics.pose().popMatrix();
		};
	}

	private static void extractHotbar(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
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
		int top = graphics.guiHeight() - SPRITE_HEIGHT;
		int toolTop = graphics.guiHeight() - TOOL_ROW_TOP;

		// Hotbar: edge + slots 1-8, six copies of a middle slot, the last slot + edge.
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, SPRITE_WIDTH, SPRITE_HEIGHT, 0, 0, left, top, 161, SPRITE_HEIGHT);
		for (int k = 0; k < WideHotbar.EXTRA_SIZE; k++) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, SPRITE_WIDTH, SPRITE_HEIGHT, 21, 0, left + 161 + k * 20, top, 20, SPRITE_HEIGHT);
		}
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, SPRITE_WIDTH, SPRITE_HEIGHT, 161, 0, left + 161 + WideHotbar.EXTRA_SIZE * 20, top, 21, SPRITE_HEIGHT);
		// Tool row: edge + slots 1-5, then the last slot + edge.
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, SPRITE_WIDTH, SPRITE_HEIGHT, 0, 0, left, toolTop, 101, SPRITE_HEIGHT);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, SPRITE_WIDTH, SPRITE_HEIGHT, 161, 0, left + 101, toolTop, 21, SPRITE_HEIGHT);

		int selected = inventory.getSelectedSlot();
		boolean toolSelected = WideHotbar.isTool(selected);
		int selectedPosition = toolSelected ? selected - WideHotbar.FIRST_TOOL_INDEX : WideHotbar.toPosition(selected);
		int boxX = left - 1 + (int) Math.round(selectionPosition(selectedPosition, toolSelected) * 20);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SELECTION_SPRITE, boxX, (toolSelected ? toolTop : top) - 1, 24, 23);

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
		int toolItemY = toolTop + 3;
		for (int i = 0; i < WideHotbar.TOOL_SIZE; i++) {
			ItemStack stack = inventory.getItem(WideHotbar.FIRST_TOOL_INDEX + i);
			int x = left + 3 + i * 20;
			if (stack.isEmpty()) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ToolSlot.EMPTY_ICON, x, toolItemY, 16, 16);
			} else {
				hud.wide_hotbar$extractSlot(graphics, x, toolItemY, deltaTracker, player, stack, seed++);
			}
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

	// ---- Contextual bar (XP / jump / locator), narrowed to fit between the tool row and the food ----

	/** @return false = not ours to draw (let vanilla draw it) */
	public static boolean extractBarBackground(final ContextualBar bar, final GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		int x = graphics.guiWidth() / 2 + BAR_LEFT;
		int y = graphics.guiHeight() - 24 - 5;
		if (bar instanceof ExperienceBar) {
			if (player != null && player.getXpNeededForNextLevel() > 0) {
				croppedBar(graphics, EXPERIENCE_BAR_BACKGROUND_SPRITE, x, y, BAR_WIDTH);
				int progress = (int) (player.experienceProgress * (BAR_WIDTH + 1));
				croppedBar(graphics, EXPERIENCE_BAR_PROGRESS_SPRITE, x, y, Math.min(progress, BAR_WIDTH));
			}
			return true;
		}
		if (bar instanceof JumpableVehicleBar) {
			croppedBar(graphics, JUMP_BAR_BACKGROUND_SPRITE, x, y, BAR_WIDTH);
			PlayerRideableJumping vehicle = player == null ? null : player.jumpableVehicle();
			if (vehicle != null && vehicle.getJumpCooldown() > 0) {
				croppedBar(graphics, JUMP_BAR_COOLDOWN_SPRITE, x, y, BAR_WIDTH);
			} else if (player != null) {
				croppedBar(graphics, JUMP_BAR_PROGRESS_SPRITE, x, y, Mth.lerpDiscrete(player.getJumpRidingScale(), 0, BAR_WIDTH));
			}
			return true;
		}
		if (bar instanceof LocatorBar) {
			croppedBar(graphics, LOCATOR_BAR_BACKGROUND, x, y, BAR_WIDTH);
			return true;
		}
		return false;
	}

	/** Vanilla's locator dots, spread over the narrower bar. @return false = not ours to draw */
	public static boolean extractBarForeground(final ContextualBar bar, final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
		if (bar instanceof ExperienceBar || bar instanceof JumpableVehicleBar) {
			return true;
		}
		if (!(bar instanceof LocatorBar)) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Entity cameraEntity = minecraft.getCameraEntity();
		if (cameraEntity == null || minecraft.player == null) {
			return true;
		}
		int top = graphics.guiHeight() - 24 - 5;
		int dotsLeft = graphics.guiWidth() / 2 + BAR_LEFT + (BAR_WIDTH - 9) / 2;
		Level level = cameraEntity.level();
		TickRateManager tickRateManager = level.tickRateManager();
		PartialTickSupplier partialTickSupplier = entity -> deltaTracker.getGameTimeDeltaPartialTick(!tickRateManager.isEntityFrozen(entity));
		minecraft.player.connection.getWaypointManager().forEachWaypoint(cameraEntity, waypoint -> {
			if (waypoint.id().left().map(uuid -> uuid.equals(cameraEntity.getUUID())).orElse(false)) {
				return;
			}
			double angle = waypoint.yawAngleToCamera(level, minecraft.gameRenderer.mainCamera(), partialTickSupplier);
			if (angle <= -60.0 || angle > 60.0) {
				return;
			}
			Waypoint.Icon icon = waypoint.icon();
			WaypointStyle style = minecraft.gui.hud.getWaypointStyles().get(icon.style);
			float distance = Mth.sqrt((float) waypoint.distanceSquared(cameraEntity));
			Identifier sprite = style.sprite(distance);
			int color = icon.color.orElseGet(() -> waypoint.id().map(
				uuid -> ARGB.setBrightness(ARGB.color(255, uuid.hashCode()), 0.9F),
				name -> ARGB.setBrightness(ARGB.color(255, name.hashCode()), 0.9F)
			));
			int dotX = dotsLeft + Mth.floor(angle * (BAR_WIDTH - 9) / 2.0 / 60.0);
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, dotX, top - 2, 9, 9, color);
			TrackedWaypoint.PitchDirection pitchDirection = waypoint.pitchDirectionToCamera(level, minecraft.gameRenderer, partialTickSupplier);
			if (pitchDirection != TrackedWaypoint.PitchDirection.NONE) {
				boolean down = pitchDirection == TrackedWaypoint.PitchDirection.DOWN;
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, down ? LOCATOR_BAR_ARROW_DOWN : LOCATOR_BAR_ARROW_UP, dotX + 1, top + (down ? 6 : -6), 7, 5);
			}
		});
		return true;
	}

	/** The bar's left half and right end, so it keeps its pixel art (no stretching); fills {@code fill} pixels. */
	private static void croppedBar(final GuiGraphicsExtractor graphics, final Identifier sprite, final int x, final int y, final int fill) {
		int leftPart = BAR_WIDTH / 2;
		int rightPart = BAR_WIDTH - leftPart;
		int leftFill = Math.min(fill, leftPart);
		if (leftFill > 0) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, BAR_SPRITE_WIDTH, 5, 0, 0, x, y, leftFill, 5);
		}
		int rightFill = fill - leftPart;
		if (rightFill > 0) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, BAR_SPRITE_WIDTH, 5, BAR_SPRITE_WIDTH - rightPart, 0, x + leftPart, y, rightFill, 5);
		}
	}

	// ---- Selection box ----

	/**
	 * Where to draw the selection box (in slots from the row's left end). With Immersive UI (whose own sliding box
	 * only knows 9 slots) the box slides within a row like theirs does; otherwise, or when changing rows, it jumps.
	 */
	private static double selectionPosition(final int target, final boolean toolRow) {
		long now = System.nanoTime();
		double seconds = lastFrameNanos == 0 ? 0 : Math.min((now - lastFrameNanos) / 1.0e9, 0.25);
		lastFrameNanos = now;
		if (shownPosition < 0 || toolRow != shownToolRow || !ImmersiveUiConfig.animate()) {
			shownPosition = target;
			shownToolRow = toolRow;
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
