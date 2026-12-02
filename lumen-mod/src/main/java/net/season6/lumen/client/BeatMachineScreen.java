package net.season6.lumen.client;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.season6.lumen.beat.BeatPattern;
import net.season6.lumen.block.BeatMachineBlockEntity;
import net.season6.lumen.net.BeatActionPayload;
import net.season6.lumen.net.BeatConfigPayload;
import net.season6.lumen.net.BeatEditPayload;
import net.season6.lumen.show.Show;

/**
 * Beat Machine: tempo (own, or the linked console's), key, volume, play / stop, presets, the 8 × 16
 * step grid (click = on / off; bass and stab steps hold a note: right-click or scroll to change it),
 * a playhead, and the FX pads.
 */
public class BeatMachineScreen extends Screen {
	private static final int W = 372, H = 212;
	private static final int GX = 58, GY = 54, CW = 19, CH = 13;
	private static final int[] ROW_COLORS = { 0xFFE04040, 0xFFF09030, 0xFFF0D040, 0xFF40D0F0, 0xFF4070F0, 0xFFD050E0, 0xFF40D060, 0xFFA060FF };

	private final BlockPos pos;
	private final BeatPattern pattern;
	private float bpm, volume;
	private int key, preset, lastNote = 1;
	private boolean configDirty, updating;
	private int left, top, ticks;

	private EditBox bpmBox;
	private Button keyButton, playButton, presetButton, minusButton, plusButton;

	public BeatMachineScreen(BlockPos pos, BeatMachineBlockEntity machine) {
		super(Component.translatable("block.lumen.beat_machine"));
		this.pos = pos;
		this.pattern = machine.pattern().copy();
		this.bpm = machine.ownBpm();
		this.key = machine.key();
		this.volume = machine.volume();
	}

	private BeatMachineBlockEntity machine() {
		return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof BeatMachineBlockEntity m ? m : null;
	}

	@Override
	protected void init() {
		left = (width - W) / 2;
		top = (height - H) / 2;
		int y = top + 4;
		minusButton = addRenderableWidget(Button.builder(Component.literal("-"), b -> nudge(-1)).bounds(left + 104, y, 14, 16).build());
		bpmBox = addRenderableWidget(new EditBox(font, left + 120, y, 34, 16, Component.literal("bpm")));
		bpmBox.setMaxLength(5);
		bpmBox.setValue(bpmText(bpm));
		bpmBox.setResponder(text -> {
			if (updating) return;
			try {
				float v = Float.parseFloat(text);
				if (v >= Show.MIN_BPM && v <= Show.MAX_BPM) {
					bpm = v;
					configDirty = true;
				}
			} catch (NumberFormatException ignored) {
			}
		});
		plusButton = addRenderableWidget(Button.builder(Component.literal("+"), b -> nudge(1)).bounds(left + 156, y, 14, 16).build());
		keyButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			key = Math.floorMod(key + (minecraft.hasShiftDown() ? -1 : 1), 12);
			configDirty = true;
			refresh();
		}).bounds(left + 174, y, 66, 16).tooltip(Tooltip.create(Component.translatable("lumen.beat.key.tip"))).build());
		addRenderableWidget(new Slider(left + 244, y, 64, 16, v -> Component.translatable("lumen.beat.volume", Math.round(v * 100)), volume, v -> {
			volume = (float) v;
			configDirty = true;
		}));
		playButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			flush();
			BeatMachineBlockEntity m = machine();
			action(m != null && m.timing().playing() ? BeatActionPayload.STOP : BeatActionPayload.PLAY);
		}).bounds(left + 312, y, 56, 16).build());

		y = top + 24;
		presetButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			preset = (preset + 1) % BeatPattern.PRESET_KEYS.length;
			refresh();
		}).bounds(left + 6, y, 110, 14).build());
		addRenderableWidget(Button.builder(Component.translatable("lumen.beat.load"), b -> {
			BeatPattern p = BeatPattern.preset(preset);
			for (int r = 0; r < BeatPattern.ROWS; r++) for (int s = 0; s < BeatPattern.STEPS; s++) pattern.set(r, s, p.get(r, s));
			action(BeatActionPayload.PRESET + preset);
		}).bounds(left + 120, y, 36, 14).tooltip(Tooltip.create(Component.translatable("lumen.beat.load.tip"))).build());
		addRenderableWidget(Button.builder(Component.translatable("lumen.beat.clear"), b -> {
			if (!minecraft.hasShiftDown()) return;
			pattern.clear();
			action(BeatActionPayload.CLEAR);
		}).bounds(left + 160, y, 44, 14).tooltip(Tooltip.create(Component.translatable("lumen.beat.clear.tip"))).build());

		String[] pads = { "air_horn", "riser", "drop", "siren" };
		for (int i = 0; i < pads.length; i++) {
			int pad = i;
			addRenderableWidget(Button.builder(Component.translatable("lumen.beat.pad." + pads[i]), b -> action(BeatActionPayload.PAD + pad))
					.bounds(left + 6 + i * 91, top + 164, 87, 18).build());
		}
		refresh();
	}

	private static String bpmText(float bpm) {
		return bpm == Math.round(bpm) ? Integer.toString(Math.round(bpm)) : String.format("%.1f", bpm);
	}

	private void nudge(int dir) {
		bpm = Mth.clamp(bpm + dir * (minecraft.hasShiftDown() ? 10 : 1), Show.MIN_BPM, Show.MAX_BPM);
		configDirty = true;
		updating = true;
		bpmBox.setValue(bpmText(bpm));
		updating = false;
	}

	private void refresh() {
		if (keyButton == null) return;
		keyButton.setMessage(Component.translatable("lumen.beat.key", BeatPattern.NOTE_NAMES[key]));
		presetButton.setMessage(Component.translatable("lumen.beat.preset", Component.translatable("lumen.beat.preset." + BeatPattern.PRESET_KEYS[preset])));
		BeatMachineBlockEntity m = machine();
		BeatMachineBlockEntity.Timing timing = m == null ? null : m.timing();
		boolean playing = timing != null && timing.playing();
		playButton.setMessage(Component.translatable(playing ? "lumen.console.stop" : "lumen.console.play").withStyle(playing ? ChatFormatting.RED : ChatFormatting.GREEN));
		boolean linked = timing != null && timing.linked();
		// linked to a console: its tempo rules (set it there)
		minusButton.active = plusButton.active = !linked;
		bpmBox.setEditable(!linked);
		if (linked && !bpmBox.isFocused()) {
			updating = true;
			bpmBox.setValue(bpmText(timing.map().bpmAt(minecraft.level == null ? 0 : timing.map().beatAt(minecraft.level.getGameTime() - timing.startTick()))));
			updating = false;
		}
	}

	private void action(int action) {
		ClientPlayNetworking.send(new BeatActionPayload(pos, action));
	}

	private void flush() {
		if (!configDirty) return;
		ClientPlayNetworking.send(new BeatConfigPayload(pos, bpm, key, volume));
		configDirty = false;
	}

	@Override
	public void tick() {
		super.tick();
		if (++ticks % 3 == 0) flush();
		refresh();
		if (machine() == null) onClose();
	}

	private int[] cellAt(double mx, double my) {
		int col = (int) Math.floor((mx - left - GX) / CW), row = (int) Math.floor((my - top - GY) / CH);
		if (col < 0 || col >= BeatPattern.STEPS || row < 0 || row >= BeatPattern.ROWS) return null;
		return new int[] { row, col };
	}

	private void set(int row, int step, int value) {
		pattern.set(row, step, value);
		ClientPlayNetworking.send(new BeatEditPayload(pos, row, step, pattern.get(row, step)));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		int[] cell = cellAt(event.x(), event.y());
		if (cell == null) return false;
		int row = cell[0], step = cell[1], value = pattern.get(row, step);
		boolean melodic = BeatPattern.melodic(row);
		if (event.button() == 0) {
			set(row, step, value == 0 ? (melodic ? lastNote : 1) : 0);
		} else if (event.button() == 1 && melodic && value > 0) {
			lastNote = value % 8 + 1;
			set(row, step, lastNote);
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		int[] cell = cellAt(mx, my);
		if (cell != null && BeatPattern.melodic(cell[0])) {
			int value = pattern.get(cell[0], cell[1]);
			if (value > 0) {
				lastNote = Mth.clamp(value + (int) Math.signum(sy), 1, 8);
				set(cell[0], cell[1], lastNote);
			}
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		g.fill(left - 2, top - 2, left + W + 2, top + H + 2, 0xE80E0E12);
		g.outline(left - 2, top - 2, W + 4, H + 4, 0xFF505060);
		super.extractRenderState(g, mouseX, mouseY, partial);
		g.text(font, title, left + 6, top + 8, 0xFFFFFFFF);
		g.text(font, Component.translatable("lumen.console.bpm"), left + 84, top + 8, 0xFFB0B0B0);
		BeatMachineBlockEntity m = machine();
		BeatMachineBlockEntity.Timing timing = m == null ? null : m.timing();
		g.text(font, Component.translatable(timing != null && timing.linked() ? "lumen.beat.linked" : "lumen.beat.own"), left + 210, top + 27,
				timing != null && timing.linked() ? 0xFF80E080 : 0xFF909098, false);

		int playStep = -1;
		if (timing != null && timing.playing() && minecraft.level != null) {
			long step = (long) Math.floor(timing.map().beatAt(minecraft.level.getGameTime() + partial - timing.startTick()) * 4.0);
			if (step >= 0) playStep = (int) (step % BeatPattern.STEPS);
		}
		int gx = left + GX, gy = top + GY;
		for (int s = 0; s < BeatPattern.STEPS; s++) {
			int x = gx + s * CW;
			g.text(font, s % 4 == 0 ? Integer.toString(s / 4 + 1) : "·", x + 6, gy - 11, s % 4 == 0 ? 0xFFFFFFFF : 0xFF707080, false);
			if (s == playStep) g.fill(x, gy - 2, x + CW - 1, gy, 0xFFFFE040);
		}
		int[] hover = cellAt(mouseX, mouseY);
		for (int r = 0; r < BeatPattern.ROWS; r++) {
			int y = gy + r * CH;
			g.text(font, Component.translatable("lumen.beat.row." + BeatPattern.ROW_KEYS[r]), left + 6, y + 3, 0xFFE0E0E0, false);
			for (int s = 0; s < BeatPattern.STEPS; s++) {
				int x = gx + s * CW, value = pattern.get(r, s);
				int bg = s / 4 % 2 == 0 ? 0xFF24242C : 0xFF1C1C22;
				g.fill(x, y, x + CW - 1, y + CH - 1, value > 0 ? ROW_COLORS[r] : bg);
				if (value > 0 && BeatPattern.melodic(r)) g.text(font, BeatPattern.noteName(key, value), x + 3, y + 3, 0xFF000000, false);
				if (s == playStep) g.fill(x, y, x + CW - 1, y + CH - 1, 0x40FFFFFF);
				if (hover != null && hover[0] == r && hover[1] == s) g.outline(x - 1, y - 1, CW + 1, CH + 1, 0xC0FFFFFF);
			}
		}
		g.text(font, Component.translatable("lumen.beat.hint1"), left + 6, top + 188, 0xFF909098, false);
		g.text(font, Component.translatable("lumen.beat.hint2"), left + 6, top + 198, 0xFF909098, false);
	}

	@Override
	public void onClose() {
		flush();
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static final class Slider extends AbstractSliderButton {
		private final DoubleFunction<Component> label;
		private final DoubleConsumer onChange;

		Slider(int x, int y, int w, int h, DoubleFunction<Component> label, double value, DoubleConsumer onChange) {
			super(x, y, w, h, Component.empty(), Mth.clamp(value, 0, 1));
			this.label = label;
			this.onChange = onChange;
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
