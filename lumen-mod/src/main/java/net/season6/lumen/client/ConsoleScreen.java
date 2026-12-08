package net.season6.lumen.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.season6.lumen.block.ConsoleBlockEntity;
import net.season6.lumen.block.LightBlockEntity;
import net.season6.lumen.block.LightScan;
import net.season6.lumen.item.LightRemoteItem;
import net.season6.lumen.light.LightColor;
import net.season6.lumen.light.LightSettings;
import net.season6.lumen.light.Motion;
import net.season6.lumen.light.Pattern;
import net.season6.lumen.net.ConsoleActionPayload;
import net.season6.lumen.net.ConsoleConfigPayload;
import net.season6.lumen.net.ConsoleEditPayload;
import net.season6.lumen.net.ConsoleTempoPayload;
import net.season6.lumen.show.Cue;
import net.season6.lumen.show.Show;

/**
 * Light Console editor. Top: base tempo (BPM box, -/+, tap), length in bars (up to 750), loop, play / stop,
 * blackout. Bar numbers: click = tempo change from that bar (a box; Tap fills it), right-click = remove.
 * Middle: the cue grid, groups (rows, 8 at a time) × beats (columns, 4 bars a page); a cue shows its
 * colours and pattern, and the cells after it are tinted with the look that group keeps. Bottom: the
 * brush (colours, pattern, beat sync or speed, brightness, motion, angle). Click an empty cell to place
 * the brush there, click a cue to select it and edit it with the brush controls, shift-click to
 * overwrite, right-click to delete. Edits go to the server as they happen (a playing show picks them up).
 */
public class ConsoleScreen extends Screen {
	private static final int W = 420, H = 240;
	private static final int GX = 44, GY = 54, CW = 23, CH = 12, COLS = 16, ROWS = 8;
	private static final int SWATCH_X = 6, SWATCH_Y = 173, SWATCH_W = 14, SWATCH_H = 12;

	private final BlockPos pos;
	private final Show show;
	private int left, top;
	private int page, groupPage;
	private int selGroup = -1, selBeat = -1;

	// brush
	private int colorA = 0xFF0000, colorB = 0x0040FF, editing;
	private Pattern pattern = Pattern.SOLID;
	private float speed = 1.0F, brightness = 1.0F, spread = 30.0F;
	private Motion motion = Motion.STILL;
	private int syncIndex = 3;

	private final Map<Integer, Optional<Cue>> pending = new LinkedHashMap<>();
	private boolean configDirty;
	private final int[] groupCounts = new int[Show.GROUPS + 1];
	private int ticks;
	private final List<Long> taps = new ArrayList<>();
	private boolean updating;

	private EditBox bpmBox, barsBox, markerBox, hexBox;
	private int markerBar = -1, lastPaged = -1000;
	private static final int OK = 0xFFE0E0E0, BAD = 0xFFFF5050;
	private Button loopButton, playButton, musicButton, downbeatButton, groupsButton, colorTab1, colorTab2, patternButton, syncButton, motionButton, deleteButton;
	private Slider speedSlider, brightnessSlider, angleSlider;

	/** {@code show}: the console's whole show, sent by the server when the player opened it. */
	public ConsoleScreen(BlockPos pos, Show show) {
		super(Component.translatable("block.lumen.light_console"));
		this.pos = pos;
		this.show = show;
	}

	private ConsoleBlockEntity console() {
		return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof ConsoleBlockEntity c ? c : null;
	}

	private int pages() {
		return Math.max(1, (show.totalBeats() + COLS - 1) / COLS);
	}

	@Override
	protected void init() {
		left = (width - W) / 2;
		top = (height - H) / 2;
		page = Mth.clamp(page, 0, pages() - 1);
		int y = top + 4;
		addRenderableWidget(Button.builder(Component.literal("-"), b -> nudgeBpm(-1)).bounds(left + 108, y, 14, 16).build());
		bpmBox = addRenderableWidget(new EditBox(font, left + 124, y, 34, 16, Component.literal("bpm")));
		bpmBox.setMaxLength(5);
		bpmBox.setTooltip(Tooltip.create(Component.translatable("lumen.console.bpm.tip", (int) Show.MIN_BPM, (int) Show.MAX_BPM)));
		bpmBox.setValue(bpmText());
		bpmBox.setResponder(text -> {
			if (updating) return;
			float bpm = parse(text);
			boolean ok = bpm >= Show.MIN_BPM && bpm <= Show.MAX_BPM;
			bpmBox.setTextColor(ok ? OK : BAD);
			if (ok) setConfig(bpm, show.bars(), show.loop());
		});
		addRenderableWidget(Button.builder(Component.literal("+"), b -> nudgeBpm(1)).bounds(left + 160, y, 14, 16).build());
		barsBox = addRenderableWidget(new EditBox(font, left + 206, y, 44, 16, Component.literal("bars")));
		barsBox.setMaxLength(3);
		barsBox.setValue(Integer.toString(show.bars()));
		barsBox.setTooltip(Tooltip.create(Component.translatable("lumen.console.bars.tip", Show.MAX_BARS)));
		barsBox.setResponder(text -> {
			if (updating) return;
			float bars = parse(text);
			boolean ok = bars >= 1 && bars <= Show.MAX_BARS && bars == Math.floor(bars);
			barsBox.setTextColor(ok ? OK : BAD);
			if (ok) setBars((int) bars);
		});
		loopButton = addRenderableWidget(Button.builder(Component.empty(), b -> setConfig(show.bpm(), show.bars(), !show.loop())).bounds(left + 256, y, 48, 16).build());
		playButton = addRenderableWidget(Button.builder(Component.empty(), b -> togglePlay()).bounds(left + 308, y, 52, 16).build());
		addRenderableWidget(Button.builder(Component.translatable("lumen.console.blackout"), b -> {
			flush();
			action(ConsoleActionPayload.BLACKOUT);
		}).bounds(left + 364, y, 52, 16).tooltip(Tooltip.create(Component.translatable("lumen.console.blackout.tip"))).build());

		y = top + 24;
		addRenderableWidget(Button.builder(Component.literal("<"), b -> turnPage(-1)).bounds(left + 6, y, 16, 14).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> turnPage(1)).bounds(left + 102, y, 16, 14).build());
		groupsButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			groupPage = 1 - groupPage;
			refreshLabels();
		}).bounds(left + 124, y, 62, 14).build());
		addRenderableWidget(Button.builder(Component.translatable("lumen.console.tap"), b -> tap()).bounds(left + 190, y, 28, 14)
				.tooltip(Tooltip.create(Component.translatable("lumen.console.tap.tip"))).build());
		addRenderableWidget(Button.builder(Component.translatable("lumen.console.copy_page"), b -> copyPage()).bounds(left + 222, y, 40, 14)
				.tooltip(Tooltip.create(Component.translatable("lumen.console.copy_page.tip"))).build());
		musicButton = addRenderableWidget(Button.builder(Component.empty(), b -> setConfig(show.bpm(), show.bars(), show.loop(), !show.music()))
				.bounds(left + 266, y, 58, 14).build());
		downbeatButton = addRenderableWidget(Button.builder(Component.translatable("lumen.console.downbeat"), b -> {
			flush();
			action(ConsoleActionPayload.DOWNBEAT);
		}).bounds(left + 326, y, 34, 14).build());
		addRenderableWidget(Button.builder(Component.translatable("lumen.console.clear"), b -> {
			if (minecraft.hasShiftDown()) {
				show.clear();
				pending.clear();
				selGroup = selBeat = -1;
				action(ConsoleActionPayload.CLEAR);
			}
		}).bounds(left + 364, y, 52, 14).tooltip(Tooltip.create(Component.translatable("lumen.console.clear.tip"))).build());

		// brush
		y = top + 156;
		colorTab1 = addRenderableWidget(Button.builder(Component.empty(), b -> switchColor(0)).bounds(left + 6, y, 56, 14).build());
		colorTab2 = addRenderableWidget(Button.builder(Component.empty(), b -> switchColor(1)).bounds(left + 64, y, 56, 14).build());
		hexBox = addRenderableWidget(new EditBox(font, left + 6, top + 201, 52, 14, Component.literal("hex")));
		hexBox.setMaxLength(7);
		hexBox.setValue(LightColor.hex(currentColor()));
		hexBox.setResponder(text -> {
			if (updating) return;
			String t = text.startsWith("#") ? text.substring(1) : text;
			if (t.length() != 6) return;
			try {
				setColor(Integer.parseInt(t, 16), false);
			} catch (NumberFormatException ignored) {
			}
		});
		int x2 = left + 126;
		patternButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			pattern = pattern.next();
			brushChanged();
		}).bounds(x2, y, 140, 16).build());
		syncButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			syncIndex = (syncIndex + 1) % Cue.SYNC_STEPS.length;
			brushChanged();
		}).bounds(x2, y + 18, 140, 16).tooltip(Tooltip.create(Component.translatable("lumen.console.sync.tip"))).build());
		speedSlider = addRenderableWidget(new Slider(x2, y + 36, 140, 16, v -> Component.translatable("lumen.screen.speed", String.format("%.2f", speedOf(v))),
				Math.log(speed / 0.25) / Math.log(64.0), v -> {
					speed = speedOf(v);
					brushChanged();
				}));
		brightnessSlider = addRenderableWidget(new Slider(x2, y + 54, 140, 16, v -> Component.translatable("lumen.screen.brightness", Math.round(v * 100)), brightness, v -> {
			brightness = (float) v;
			brushChanged();
		}));
		int x3 = left + 272;
		motionButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			motion = motion.next();
			brushChanged();
		}).bounds(x3, y, 144, 16).build());
		angleSlider = addRenderableWidget(new Slider(x3, y + 18, 144, 16, v -> Component.translatable("lumen.screen.angle", Math.round(5 + v * 85)), (spread - 5) / 85.0, v -> {
			spread = (float) (5 + v * 85);
			brushChanged();
		}));
		addRenderableWidget(Button.builder(Component.translatable("lumen.console.from_remote"), b -> fromRemote()).bounds(x3, y + 36, 70, 16)
				.tooltip(Tooltip.create(Component.translatable("lumen.console.from_remote.tip"))).build());
		deleteButton = addRenderableWidget(Button.builder(Component.translatable("lumen.console.delete"), b -> {
			if (selGroup > 0) edit(selGroup, selBeat, null);
		}).bounds(x3 + 74, y + 36, 70, 16).build());
		markerBox = addRenderableWidget(new EditBox(font, left, top, 34, 11, Component.literal("tempo")));
		markerBox.setMaxLength(5);
		markerBox.visible = false;
		markerBox.setResponder(text -> {
			if (updating || markerBar < 0) return;
			float bpm = parse(text);
			boolean ok = bpm >= Show.MIN_BPM && bpm <= Show.MAX_BPM;
			markerBox.setTextColor(ok ? OK : BAD);
			if (!ok) return;
			show.setTempo(markerBar, bpm);
			ClientPlayNetworking.send(new ConsoleTempoPayload(pos, markerBar, bpm));
			if (markerBar == 0) setText(bpmBox, bpmText());
		});
		countLights();
		refreshLabels();
	}

	// --- top bar

	private String bpmText() {
		return bpmText(show.bpm());
	}

	private static String bpmText(float bpm) {
		return bpm == Math.round(bpm) ? Integer.toString(Math.round(bpm)) : String.format("%.1f", bpm);
	}

	private static float parse(String text) {
		try {
			return Float.parseFloat(text.trim());
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private void setText(EditBox box, String text) {
		updating = true;
		box.setValue(text);
		box.setTextColor(OK);
		updating = false;
	}

	private void turnPage(int dir) {
		page = Mth.clamp(page + dir * (minecraft.hasShiftDown() ? 8 : 1), 0, pages() - 1);
		lastPaged = ticks;
	}

	private static String time(double ticks) {
		int s = (int) Math.floor(Math.max(0, ticks) / 20.0);
		return String.format("%d:%02d", s / 60, s % 60);
	}

	private void nudgeBpm(int dir) {
		setConfig(show.bpm() + dir * (minecraft.hasShiftDown() ? 10 : 1), show.bars(), show.loop());
		updating = true;
		bpmBox.setValue(bpmText());
		updating = false;
	}

	private void setBars(int bars) {
		setConfig(show.bpm(), bars, show.loop());
		page = Mth.clamp(page, 0, pages() - 1);
	}

	private void setConfig(float bpm, int bars, boolean loop) {
		setConfig(bpm, bars, loop, show.music());
	}

	private void setConfig(float bpm, int bars, boolean loop, boolean music) {
		show.setConfig(bpm, bars, loop);
		show.setMusic(music, show.offsetMs());
		configDirty = true;
		refreshLabels();
	}

	/** Tap tempo: the average gap of the last taps (a pause over 2 s starts over). */
	private void tap() {
		long now = Util.getMillis();
		if (!taps.isEmpty() && now - taps.getLast() > 2000) taps.clear();
		taps.add(now);
		if (taps.size() > 9) taps.removeFirst();
		if (taps.size() < 2) return;
		double gap = (double) (taps.getLast() - taps.getFirst()) / (taps.size() - 1);
		float bpm = Show.clampBpm((float) (60000.0 / gap));
		if (markerBox.visible) {
			markerBox.setValue(bpmText(bpm)); // applies through its responder
			return;
		}
		setConfig(bpm, show.bars(), show.loop());
		setText(bpmBox, bpmText());
	}

	private void togglePlay() {
		ConsoleBlockEntity console = console();
		flush();
		action(console != null && console.playing() ? ConsoleActionPayload.STOP : ConsoleActionPayload.PLAY);
	}

	/** Copies this page's 4 bars (all 16 groups) onto the next page, adding bars if needed. */
	private void copyPage() {
		int from = page * COLS, to = from + COLS;
		if (to >= Show.MAX_BARS * Show.BEATS_PER_BAR) return;
		int neededBars = Math.min(Show.MAX_BARS, (to + COLS) / Show.BEATS_PER_BAR);
		if (show.bars() < neededBars) setConfig(show.bpm(), neededBars, show.loop());
		for (int g = 1; g <= Show.GROUPS; g++) {
			for (int i = 0; i < COLS; i++) {
				Cue cue = show.get(g, from + i);
				Cue there = show.get(g, to + i);
				if (cue != null) edit(g, to + i, cue);
				else if (there != null) edit(g, to + i, null);
			}
		}
		page = Math.min(pages() - 1, page + 1);
	}

	private void action(int action) {
		ClientPlayNetworking.send(new ConsoleActionPayload(pos, action));
	}

	// --- brush

	private int currentColor() {
		return editing == 0 ? colorA : colorB;
	}

	private void setColor(int rgb, boolean updateHex) {
		if (editing == 0) colorA = rgb & 0xFFFFFF;
		else colorB = rgb & 0xFFFFFF;
		if (updateHex) {
			updating = true;
			hexBox.setValue(LightColor.hex(currentColor()));
			updating = false;
		}
		brushChanged();
	}

	private void switchColor(int which) {
		editing = which;
		updating = true;
		hexBox.setValue(LightColor.hex(currentColor()));
		updating = false;
		refreshLabels();
	}

	private static float speedOf(double v) {
		return (float) (0.25 * Math.pow(64.0, v));
	}

	private Cue brush(int group, int beat) {
		return new Cue(group, beat, new LightSettings(colorA, colorB, pattern, speed, brightness, motion, spread), Cue.SYNC_STEPS[syncIndex]);
	}

	private void loadBrush(Cue cue) {
		LightSettings s = cue.settings();
		colorA = s.colorA();
		colorB = s.colorB();
		pattern = s.pattern();
		speed = s.speed();
		brightness = s.brightness();
		motion = s.motion();
		spread = s.spread();
		syncIndex = 0;
		for (int i = 0; i < Cue.SYNC_STEPS.length; i++) if (Cue.SYNC_STEPS[i] == cue.sync()) syncIndex = i;
		updating = true;
		hexBox.setValue(LightColor.hex(currentColor()));
		speedSlider.set(Math.log(speed / 0.25) / Math.log(64.0));
		brightnessSlider.set(brightness);
		angleSlider.set((spread - 5) / 85.0);
		updating = false;
		refreshLabels();
	}

	/** Brush edited: the selected cue (if any) takes it. */
	private void brushChanged() {
		refreshLabels();
		if (updating) return;
		if (selGroup > 0 && show.get(selGroup, selBeat) != null) edit(selGroup, selBeat, brush(selGroup, selBeat));
	}

	private void fromRemote() {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = minecraft.player.getItemInHand(hand);
			if (stack.getItem() instanceof LightRemoteItem) {
				loadBrush(new Cue(1, 0, LightRemoteItem.settings(stack), Cue.SYNC_STEPS[syncIndex]));
				brushChanged();
				return;
			}
		}
	}

	private void refreshLabels() {
		if (loopButton == null) return;
		loopButton.setMessage(Component.translatable(show.loop() ? "lumen.console.loop.on" : "lumen.console.loop.off"));
		groupsButton.setMessage(Component.translatable("lumen.console.groups", groupPage * ROWS + 1, groupPage * ROWS + ROWS));
		colorTab1.setMessage(Component.translatable("lumen.screen.color1").copy().withStyle(s -> s.withUnderlined(editing == 0)));
		colorTab2.setMessage(Component.translatable("lumen.screen.color2").copy().withStyle(s -> s.withUnderlined(editing == 1)));
		patternButton.setMessage(Component.translatable("lumen.screen.pattern", Component.translatable("lumen.pattern." + pattern.getSerializedName())));
		syncButton.setMessage(Component.translatable("lumen.console.sync." + syncIndex));
		speedSlider.active = syncIndex == 0;
		motionButton.setMessage(Component.translatable("lumen.screen.motion", Component.translatable("lumen.motion." + motion.getSerializedName())));
		deleteButton.active = selGroup > 0 && show.get(selGroup, selBeat) != null;
		ConsoleBlockEntity console = console();
		boolean playing = console != null && console.playing();
		playButton.setMessage(Component.translatable(playing ? "lumen.console.stop" : "lumen.console.play").withStyle(playing ? ChatFormatting.RED : ChatFormatting.GREEN));
		// music mode: the speaker's song starts / stops the show
		playButton.active = !show.music();
		int status = console == null ? 0 : console.musicStatus();
		ChatFormatting musicColor = !show.music() ? ChatFormatting.WHITE : status == 3 ? ChatFormatting.GREEN : status == 2 ? ChatFormatting.YELLOW : ChatFormatting.RED;
		musicButton.setMessage(Component.translatable(show.music() ? "lumen.console.music.on" : "lumen.console.music.off").withStyle(musicColor));
		int offset = console == null ? 0 : console.show().offsetMs();
		musicButton.setTooltip(Tooltip.create(Component.translatable(!show.music() ? "lumen.console.music.tip" : "lumen.console.music.status." + Math.clamp(status, 1, 3), String.format("%d:%04.1f", offset / 60000, (offset % 60000) / 1000.0))));
		downbeatButton.active = show.music() && status == 3;
		downbeatButton.setTooltip(Tooltip.create(Component.translatable("lumen.console.downbeat.tip")));
	}

	// --- grid

	private void edit(int group, int beat, Cue cue) {
		if (cue == null) show.remove(group, beat);
		else show.put(cue.at(group, beat));
		pending.put(group * 4096 + beat, Optional.ofNullable(cue == null ? null : cue.at(group, beat)));
		refreshLabels();
	}

	private void flush() {
		if (configDirty) {
			ClientPlayNetworking.send(new ConsoleConfigPayload(pos, show.bpm(), show.bars(), show.loop(), show.music()));
			configDirty = false;
		}
		for (var e : pending.entrySet()) {
			ClientPlayNetworking.send(new ConsoleEditPayload(pos, e.getKey() / 4096, e.getKey() % 4096, e.getValue()));
		}
		pending.clear();
	}

	private void countLights() {
		java.util.Arrays.fill(groupCounts, 0);
		if (minecraft.level == null) return;
		for (LightBlockEntity light : LightScan.near(minecraft.level, pos, ConsoleBlockEntity.RANGE, -1)) {
			if (light.belongsTo(pos)) groupCounts[light.group()]++; // only this console's groups
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (++ticks % 3 == 0) flush();
		if (ticks % 40 == 0) countLights();
		if (markerBox.visible && !markerBox.isFocused()) {
			markerBox.visible = false;
			markerBar = -1;
		}
		refreshLabels();
		if (console() == null) onClose();
	}

	/** Cell under the mouse as {group, beat}, or null. */
	private int[] cellAt(double mx, double my) {
		int col = (int) Math.floor((mx - left - GX) / CW), row = (int) Math.floor((my - top - GY) / CH);
		if (col < 0 || col >= COLS || row < 0 || row >= ROWS) return null;
		int beat = page * COLS + col;
		if (beat >= show.totalBeats()) return null;
		return new int[] { groupPage * ROWS + row + 1, beat };
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		double mx = event.x(), my = event.y();
		// swatches
		int sx = (int) Math.floor((mx - left - SWATCH_X) / SWATCH_W), sy = (int) Math.floor((my - top - SWATCH_Y) / (SWATCH_H + 1));
		if (mx >= left + SWATCH_X && sx >= 0 && sx < 8 && my >= top + SWATCH_Y && sy >= 0 && sy < 2) {
			setColor(LightColor.ofDye(DyeColor.byId(sy * 8 + sx)), true);
			return true;
		}
		int gx = left + GX, gy = top + GY;
		if (my >= gy - 12 && my < gy && mx >= gx && mx < gx + COLS * CW) {
			int beat = page * COLS + (int) ((mx - gx) / CW);
			if (beat >= show.totalBeats()) return false;
			int bar = beat / Show.BEATS_PER_BAR;
			if (event.button() == 1 && bar > 0) {
				show.setTempo(bar, 0);
				ClientPlayNetworking.send(new ConsoleTempoPayload(pos, bar, 0));
				markerBox.visible = false;
			} else if (event.button() == 0) {
				markerBar = bar;
				markerBox.setX(gx + (bar * Show.BEATS_PER_BAR - page * COLS) * CW + 4 + font.width(Integer.toString(bar + 1)));
				markerBox.setY(gy - 12);
				setText(markerBox, bpmText(show.tempoMap().bpmAt(bar * Show.BEATS_PER_BAR)));
				markerBox.visible = true;
				setFocused(markerBox);
			}
			return true;
		}
		int[] cell = cellAt(mx, my);
		if (cell == null) return false;
		int group = cell[0], beat = cell[1];
		Cue there = show.get(group, beat);
		if (event.button() == 1) {
			if (there != null) edit(group, beat, null);
			if (selGroup == group && selBeat == beat) selGroup = selBeat = -1;
		} else if (event.button() == 0) {
			selGroup = group;
			selBeat = beat;
			if (there == null || event.hasShiftDown()) edit(group, beat, brush(group, beat));
			else {
				loadBrush(there);
				// stopped: re-send it, so the server shows it on its group (preview)
				ConsoleBlockEntity console = console();
				if (console != null && !console.playing()) pending.put(group * 4096 + beat, Optional.of(there));
			}
		}
		refreshLabels();
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (cellAt(mx, my) != null || (my >= top + GY - 12 && my < top + GY && mx >= left + GX)) {
			page = Mth.clamp(page - (int) Math.signum(sy), 0, pages() - 1);
			lastPaged = ticks;
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	// --- drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		g.fill(left - 2, top - 2, left + W + 2, top + H + 2, 0xE80E0E12);
		g.outline(left - 2, top - 2, W + 4, H + 4, 0xFF505060);
		g.fill(left, top + 152, left + W, top + 153, 0xFF303040);
		super.extractRenderState(g, mouseX, mouseY, partial);
		g.text(font, title, left + 6, top + 8, 0xFFFFFFFF);
		g.text(font, Component.translatable("lumen.console.bpm"), left + 88, top + 8, 0xFFB0B0B0);
		g.text(font, Component.translatable("lumen.console.bars"), left + 180, top + 8, 0xFFB0B0B0);
		int firstBar = page * COLS / Show.BEATS_PER_BAR + 1, lastBar = Math.min(show.bars(), firstBar + COLS / Show.BEATS_PER_BAR - 1);
		g.centeredText(font, Component.translatable("lumen.console.page", firstBar, lastBar, time(show.tempoMap().ticksAt(page * COLS))), left + 62, top + 27, 0xFFFFFFFF);

		ConsoleBlockEntity console = console();
		int playIndex = -1;
		if (console != null && console.playing() && minecraft.level != null) {
			long beat = (long) Math.floor(show.tempoMap().beatAt(minecraft.level.getGameTime() + partial - console.startTick()));
			playIndex = show.loop() ? (int) Math.floorMod(beat, show.totalBeats()) : (int) beat;
			// follow the playhead unless the page was turned by hand in the last 5 s
			if (ticks - lastPaged > 100 && playIndex >= 0 && playIndex < show.totalBeats() && !markerBox.visible) page = playIndex / COLS;
		}
		drawGrid(g, mouseX, mouseY, playIndex);
		// widgets are drawn before the grid: draw the tempo box again on top of the header
		if (markerBox.visible) markerBox.extractRenderState(g, mouseX, mouseY, partial);
		drawBrush(g);
	}

	private void drawGrid(GuiGraphicsExtractor g, int mouseX, int mouseY, int playIndex) {
		int gx = left + GX, gy = top + GY;
		// header: bar numbers
		for (int col = 0; col < COLS; col++) {
			int beat = page * COLS + col;
			if (beat >= show.totalBeats()) break;
			int x = gx + col * CW;
			if (beat % Show.BEATS_PER_BAR == 0) {
				int bar = beat / Show.BEATS_PER_BAR;
				g.text(font, Integer.toString(bar + 1), x + 2, gy - 11, 0xFFFFFFFF, false);
				float tempo = show.tempoAt(bar);
				if (tempo > 0 && !(markerBox.visible && markerBar == bar)) g.text(font, bpmText(tempo), x + 5 + font.width(Integer.toString(bar + 1)), gy - 11, 0xFFFFA040, false);
			}
			// a beat label gives way to the open tempo box and to a tempo change written after the bar number
			else if (!(markerBox.visible && x + 2 < markerBox.getX() + markerBox.getWidth() && x + 14 > markerBox.getX())
					&& !(beat % Show.BEATS_PER_BAR == 1 && show.tempoAt(beat / Show.BEATS_PER_BAR) > 0)) g.text(font, "·" + (beat % Show.BEATS_PER_BAR + 1), x + 2, gy - 11, 0xFF707080, false);
			if (beat == playIndex) g.fill(x, gy - 2, x + CW - 1, gy, 0xFFFFE040);
		}
		int[] hover = cellAt(mouseX, mouseY);
		for (int row = 0; row < ROWS; row++) {
			int group = groupPage * ROWS + row + 1, y = gy + row * CH;
			int count = groupCounts[group];
			g.text(font, Component.translatable("lumen.console.group_row", group), left + 6, y + 2, count > 0 ? 0xFFFFFFFF : 0xFF707070, false);
			g.text(font, Integer.toString(count), left + 30, y + 2, count > 0 ? 0xFF80E080 : 0xFF505050, false);
			// what the group shows going into this page
			Cue carried = page == 0 ? (show.loop() ? show.active(group, show.totalBeats() - 1) : null) : show.active(group, page * COLS - 1);
			for (int col = 0; col < COLS; col++) {
				int beat = page * COLS + col, x = gx + col * CW;
				if (beat >= show.totalBeats()) {
					g.fill(x, y, x + CW - 1, y + CH - 1, 0xFF0A0A0C);
					continue;
				}
				int bg = (beat / Show.BEATS_PER_BAR) % 2 == 0 ? 0xFF24242C : 0xFF1C1C22;
				g.fill(x, y, x + CW - 1, y + CH - 1, bg);
				Cue cue = show.get(group, beat);
				if (cue != null) {
					carried = cue;
					drawCue(g, cue, x, y);
				} else if (carried != null && carried.settings().pattern() != Pattern.OFF) {
					g.fill(x, y + 4, x + CW - 1, y + CH - 5, 0x50000000 | (LightColor.scale(carried.settings().colorA(), carried.settings().brightness()) & 0xFFFFFF));
				}
				if (beat == playIndex) g.fill(x, y, x + CW - 1, y + CH - 1, 0x38FFFFFF);
				if (group == selGroup && beat == selBeat) g.outline(x - 1, y - 1, CW + 1, CH + 1, 0xFFFFFFFF);
				else if (hover != null && hover[0] == group && hover[1] == beat) g.outline(x - 1, y - 1, CW + 1, CH + 1, 0x90FFFFFF);
			}
		}
		if (hover != null) {
			Cue cue = show.get(hover[0], hover[1]);
			Component pos = Component.translatable("lumen.console.cell", hover[0], hover[1] / Show.BEATS_PER_BAR + 1, hover[1] % Show.BEATS_PER_BAR + 1);
			if (cue != null) {
				g.setTooltipForNextFrame(font, List.of(pos, Component.translatable("lumen.pattern." + cue.settings().pattern().getSerializedName()).copy()
						.append(" · ").append(Component.translatable("lumen.console.sync." + syncIndexOf(cue.sync())))), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	private static int syncIndexOf(float sync) {
		for (int i = 0; i < Cue.SYNC_STEPS.length; i++) if (Cue.SYNC_STEPS[i] == sync) return i;
		return 0;
	}

	private static final String[] CODES = { "SO", "BR", "ST", "FA", "RB", "WV", "CH", "SP", "OF" };

	private void drawCue(GuiGraphicsExtractor g, Cue cue, int x, int y) {
		LightSettings s = cue.settings();
		Pattern p = s.pattern();
		int a = LightColor.scale(s.colorA(), Math.max(0.35F, s.brightness()));
		if (p == Pattern.OFF) {
			g.fill(x + 1, y + 1, x + CW - 2, y + CH - 2, 0xFF000000);
		} else if (p == Pattern.RAINBOW || p == Pattern.WAVE) {
			for (int i = 0; i < CW - 3; i++) g.fill(x + 1 + i, y + 1, x + 2 + i, y + CH - 2, 0xFF000000 | LightColor.hsv(i / (float) (CW - 3), 1, 1));
		} else {
			g.fill(x + 1, y + 1, x + CW - 2, y + CH - 2, 0xFF000000 | a);
			if (p == Pattern.FADE || p == Pattern.CHASE || p == Pattern.SPARKLE) {
				g.fill(x + CW - 8, y + 1, x + CW - 2, y + CH - 2, 0xFF000000 | LightColor.scale(s.colorB(), Math.max(0.35F, s.brightness())));
			}
		}
		int lum = ((a >> 16 & 255) * 299 + (a >> 8 & 255) * 587 + (a & 255) * 114) / 1000;
		boolean dark = p != Pattern.OFF && p != Pattern.RAINBOW && p != Pattern.WAVE && lum > 140;
		g.text(font, CODES[p.ordinal()], x + 3, y + 2, dark ? 0xFF000000 : 0xFFFFFFFF, false);
	}

	private void drawBrush(GuiGraphicsExtractor g) {
		for (int i = 0; i < 16; i++) {
			int x = left + SWATCH_X + (i % 8) * SWATCH_W, y = top + SWATCH_Y + (i / 8) * (SWATCH_H + 1);
			g.fill(x + 1, y + 1, x + SWATCH_W - 1, y + SWATCH_H, 0xFF000000 | LightColor.ofDye(DyeColor.byId(i)));
		}
		int px = left + 62, py = top + 201;
		g.fill(px, py, px + 26, py + 14, 0xFF000000 | colorA);
		g.fill(px + 30, py, px + 56, py + 14, 0xFF000000 | colorB);
		g.outline(editing == 0 ? px - 1 : px + 29, py - 1, 28, 16, 0xFFFFFFFF);
		// live preview of the brush on 8 cells, timed like the show
		double seconds = minecraft.level == null ? 0 : minecraft.level.getGameTime() / 20.0;
		LightSettings s = brush(1, 0).resolve(show.bpm(), 0L);
		for (int i = 0; i < 8; i++) {
			int c = s.pattern().color(s, seconds, i, i * 31L);
			g.fill(left + 6 + i * 14, top + 220, left + 6 + i * 14 + 12, top + 230, 0xFF000000 | c);
		}
		int hx = left + 272, hy = top + 212;
		g.text(font, Component.translatable("lumen.console.hint.place"), hx, hy, 0xFF909098, false);
		g.text(font, Component.translatable("lumen.console.hint.overwrite"), hx, hy + 9, 0xFF909098, false);
		g.text(font, Component.translatable("lumen.console.hint.delete"), hx, hy + 18, 0xFF909098, false);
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
