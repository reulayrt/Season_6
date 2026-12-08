package net.season6.lumen.client;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.season6.lumen.Lumen;
import net.season6.lumen.item.LightRemoteItem;
import net.season6.lumen.light.LightColor;
import net.season6.lumen.light.LightSettings;
import net.season6.lumen.light.Motion;
import net.season6.lumen.light.Pattern;

/**
 * Light Remote settings: two colours (dye swatches, hue / saturation / brightness, hex), pattern,
 * speed, brightness, stage motion + angle, target (light / touching / group), the group it sets, and a
 * live preview. Saved to the remote on close.
 */
public class RemoteScreen extends Screen {
	private static final int W = 300, H = 236;
	private final InteractionHand hand;
	private int colorA, colorB;
	private Pattern pattern;
	private float speed, brightness, spread;
	private Motion motion;
	private int target, group;
	private boolean groupOnly;
	private int editing; // 0 = colour 1, 1 = colour 2
	private float hue, sat, val;
	private int left, top;

	private Slider hueSlider, satSlider, valSlider;
	private EditBox hexBox;
	private Button colorTab1, colorTab2, patternButton, motionButton, modeButton, groupOnlyButton;
	private boolean updating;

	public RemoteScreen(InteractionHand hand) {
		super(Component.translatable("item.lumen.light_remote"));
		this.hand = hand;
		ItemStack stack = Minecraft.getInstance().player.getItemInHand(hand);
		LightSettings s = LightRemoteItem.settings(stack);
		colorA = s.colorA();
		colorB = s.colorB();
		pattern = s.pattern();
		speed = s.speed();
		brightness = s.brightness();
		motion = s.motion();
		spread = s.spread();
		target = LightRemoteItem.target(stack);
		group = LightRemoteItem.group(stack);
		groupOnly = LightRemoteItem.groupOnly(stack);
		loadHsv();
	}

	private int current() {
		return editing == 0 ? colorA : colorB;
	}

	private void setCurrent(int rgb) {
		if (editing == 0) colorA = rgb;
		else colorB = rgb;
	}

	private void loadHsv() {
		int c = current();
		float[] hsv = LightColor.toHsv(c);
		hue = hsv[0];
		sat = hsv[1];
		val = hsv[2];
	}

	@Override
	protected void init() {
		left = (width - W) / 2;
		top = (height - H) / 2;
		int x = left + 10, y = top + 22;
		colorTab1 = addRenderableWidget(Button.builder(Component.translatable("lumen.screen.color1"), b -> switchColor(0)).bounds(x, y, 90, 18).build());
		colorTab2 = addRenderableWidget(Button.builder(Component.translatable("lumen.screen.color2"), b -> switchColor(1)).bounds(x + 96, y, 90, 18).build());
		// dye swatches: 2 rows of 8, drawn over invisible-label buttons
		for (int i = 0; i < 16; i++) {
			DyeColor dye = DyeColor.byId(i);
			int sx = x + (i % 8) * 23, sy = y + 24 + (i / 8) * 18;
			addRenderableWidget(Button.builder(Component.empty(), b -> pick(LightColor.ofDye(dye))).bounds(sx, sy, 21, 16).build());
		}
		int sy = y + 62;
		hueSlider = addRenderableWidget(new Slider(x, sy, 185, 16, v -> Component.translatable("lumen.screen.hue", Math.round(v * 360)), hue, v -> {
			hue = (float) v;
			fromHsv();
		}));
		satSlider = addRenderableWidget(new Slider(x, sy + 19, 185, 16, v -> Component.translatable("lumen.screen.saturation", Math.round(v * 100)), sat, v -> {
			sat = (float) v;
			fromHsv();
		}));
		valSlider = addRenderableWidget(new Slider(x, sy + 38, 185, 16, v -> Component.translatable("lumen.screen.value", Math.round(v * 100)), val, v -> {
			val = (float) v;
			fromHsv();
		}));
		hexBox = addRenderableWidget(new EditBox(font, x + 196, y + 24, 84, 16, Component.literal("hex")));
		hexBox.setMaxLength(7);
		hexBox.setValue(LightColor.hex(current()));
		hexBox.setResponder(text -> {
			if (updating) return;
			String t = text.startsWith("#") ? text.substring(1) : text;
			if (t.length() == 6) {
				try {
					setCurrent(Integer.parseInt(t, 16));
					loadHsv();
					refreshSliders(false);
				} catch (NumberFormatException ignored) {
				}
			}
		});
		int py = sy + 62;
		patternButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			pattern = pattern.next();
			refreshLabels();
		}).bounds(x, py, 136, 18).build());
		addRenderableWidget(new Slider(x + 142, py, 138, 18, v -> Component.translatable("lumen.screen.speed", String.format("%.2f", speedOf(v))), speedSlider(speed), v -> speed = speedOf(v)));
		addRenderableWidget(new Slider(x, py + 22, 136, 18, v -> Component.translatable("lumen.screen.brightness", Math.round(v * 100)), brightness, v -> brightness = (float) v));
		modeButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			target = (target + 1) % 3;
			refreshLabels();
		}).bounds(x + 142, py + 22, 138, 18).build());
		motionButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			motion = motion.next();
			refreshLabels();
		}).bounds(x, py + 44, 136, 18).build());
		addRenderableWidget(new Slider(x + 142, py + 44, 138, 18, v -> Component.translatable("lumen.screen.angle", Math.round(5 + v * 85)), (spread - 5) / 85.0, v -> spread = (float) (5 + v * 85)));
		addRenderableWidget(new Slider(x, py + 66, 136, 18, v -> groupLabel((int) Math.round(v * 17) - 1), (group + 1) / 17.0, v -> {
			group = (int) Math.round(v * 17) - 1;
			refreshLabels();
		}));
		groupOnlyButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			groupOnly = !groupOnly;
			refreshLabels();
		}).bounds(x + 142, py + 66, 66, 18).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(x + 212, py + 66, 68, 18).build());
		refreshLabels();
	}

	private static double speedSlider(float speed) {
		return (Math.log(speed / 0.25) / Math.log(16.0));
	}

	private static float speedOf(double v) {
		return (float) (0.25 * Math.pow(16.0, v));
	}

	private void switchColor(int which) {
		editing = which;
		loadHsv();
		refreshSliders(true);
		refreshLabels();
	}

	private void pick(int rgb) {
		setCurrent(rgb);
		loadHsv();
		refreshSliders(true);
	}

	private void fromHsv() {
		if (updating) return;
		setCurrent(LightColor.hsv(hue, sat, val));
		updating = true;
		hexBox.setValue(LightColor.hex(current()));
		updating = false;
	}

	private void refreshSliders(boolean hex) {
		updating = true;
		hueSlider.set(hue);
		satSlider.set(sat);
		valSlider.set(val);
		if (hex) hexBox.setValue(LightColor.hex(current()));
		updating = false;
	}

	private void refreshLabels() {
		patternButton.setMessage(Component.translatable("lumen.screen.pattern", Component.translatable("lumen.pattern." + pattern.getSerializedName())));
		motionButton.setMessage(Component.translatable("lumen.screen.motion", Component.translatable("lumen.motion." + motion.getSerializedName())));
		modeButton.setMessage(Component.translatable("lumen.screen.target." + target));
		groupOnlyButton.active = group >= 0;
		groupOnlyButton.setMessage(Component.translatable(groupOnly && group >= 0 ? "lumen.screen.group_only.on" : "lumen.screen.group_only.off"));
		colorTab1.setMessage(Component.translatable("lumen.screen.color1").copy().withStyle(s -> s.withUnderlined(editing == 0)));
		colorTab2.setMessage(Component.translatable("lumen.screen.color2").copy().withStyle(s -> s.withUnderlined(editing == 1)));
	}

	private static Component groupLabel(int group) {
		return group < 0 ? Component.translatable("lumen.screen.group.keep") : Component.translatable("lumen.screen.group", LightRemoteItem.groupName(group));
	}

	private LightSettings settings() {
		return new LightSettings(colorA, colorB, pattern, speed, brightness, motion, spread);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		g.fill(left - 2, top - 2, left + W + 2, top + H + 2, 0xE0101014);
		g.outline(left - 2, top - 2, W + 4, H + 4, 0xFF505060);
		super.extractRenderState(g, mouseX, mouseY, partial);
		g.text(font, title, left + 10, top + 7, 0xFFFFFFFF, false);
		int x = left + 10, y = top + 22;
		for (int i = 0; i < 16; i++) {
			int sx = x + (i % 8) * 23, sy = y + 24 + (i / 8) * 18;
			g.fill(sx + 2, sy + 2, sx + 19, sy + 14, 0xFF000000 | LightColor.ofDye(DyeColor.byId(i)));
		}
		// current colours
		g.fill(x + 196, y + 44, x + 236, y + 60, 0xFF000000 | colorA);
		g.fill(x + 240, y + 44, x + 280, y + 60, 0xFF000000 | colorB);
		g.outline(editing == 0 ? x + 195 : x + 239, y + 43, 42, 18, 0xFFFFFFFF);
		// live preview: 20 cells, like 20 lights in a row
		double seconds = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime() / 20.0 + partial / 20.0;
		LightSettings s = settings();
		int py = y + 66, cell = 9;
		g.text(font, Component.translatable("lumen.screen.preview"), x + 196, py, 0xFFB0B0B0);
		for (int i = 0; i < 8; i++) {
			int c = s.pattern().color(s, seconds, i, i * 31L);
			g.fill(x + 196 + i * (cell + 1), py + 12, x + 196 + i * (cell + 1) + cell, py + 26, 0xFF000000 | c);
		}
		// which console's groups this remote sets (title row, right)
		Minecraft mc = Minecraft.getInstance();
		BlockPos linked = mc.player == null || mc.level == null ? null : LightRemoteItem.console(mc.player.getItemInHand(hand), mc.level);
		Component link = linked != null ? Component.translatable("lumen.screen.linked", linked.getX(), linked.getY(), linked.getZ())
				: Component.translatable("lumen.screen.unlinked");
		g.text(font, link, left + W - 10 - font.width(link), top + 7, linked != null ? 0xFF80C0FF : 0xFFFFB040, false);
	}

	@Override
	public void onClose() {
		LightSettings s = settings();
		boolean main = hand == InteractionHand.MAIN_HAND;
		ItemStack stack = Minecraft.getInstance().player.getItemInHand(hand);
		if (stack.getItem() instanceof LightRemoteItem) {
			stack.set(Lumen.REMOTE_SETTINGS, s);
			stack.set(Lumen.REMOTE_TARGET, target);
			stack.set(Lumen.REMOTE_GROUP, group);
			stack.set(Lumen.REMOTE_GROUP_ONLY, groupOnly);
			ClientPlayNetworking.send(new net.season6.lumen.net.RemoteUpdatePayload(s, target, group, groupOnly, main));
		}
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Slider 0-1 with a label function and a change callback. */
	private static final class Slider extends AbstractSliderButton {
		private final DoubleFunction<Component> label;
		private final DoubleConsumer onChange;

		Slider(int x, int y, int w, int h, DoubleFunction<Component> label, double value, DoubleConsumer onChange) {
			super(x, y, w, h, Component.empty(), Mth.clamp(value, 0, 1));
			this.label = label;
			this.onChange = onChange;
			updateMessage();
		}

		void set(double v) {
			value = Mth.clamp(v, 0, 1);
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(label.apply(value));
		}

		@Override
		protected void applyValue() {
			onChange.accept(value);
		}
	}
}
