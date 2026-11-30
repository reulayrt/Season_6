package net.season6.angling.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.season6.angling.net.FightPayload;

/**
 * The reel bar above the hotbar: fish name + difficulty stars, the catch bar (fill it), and the time
 * left. After the fight it shows the result for a moment.
 */
public final class FightHud {
	private static final int WIDTH = 182;

	private static FightPayload state;
	private static float shown; // smoothed bar
	private static int linger;  // ticks to keep showing the result
	private static int pulse;   // flash on click

	static void update(FightPayload payload) {
		if (state == null || state.state() != FightPayload.FIGHTING) shown = payload.progress();
		state = payload;
		if (payload.state() == FightPayload.CANCELLED) state = null;
		else if (payload.state() != FightPayload.FIGHTING) linger = 30;
	}

	static void clicked() {
		pulse = 3;
	}

	static void tick() {
		if (pulse > 0) pulse--;
		if (state != null && state.state() != FightPayload.FIGHTING && --linger <= 0) state = null;
	}

	static void clear() {
		state = null;
	}

	static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		FightPayload s = state;
		if (s == null) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.hud.isHidden()) return;
		Font font = minecraft.font;
		int sw = g.guiWidth(), sh = g.guiHeight();
		int x = (sw - WIDTH) / 2;
		int y = sh - 72;

		shown = Mth.lerp(0.35F, shown, s.progress());
		int stars = Mth.clamp(s.stars(), 1, 6);
		Component title = Component.empty().append(s.fish()).append(Component.literal("  " + "★".repeat(stars)).withColor(0xFFD24A));
		g.centeredText(font, title, sw / 2, y - 11, 0xFFFFFFFF);

		// Catch bar.
		g.fill(x - 1, y - 1, x + WIDTH + 1, y + 9, 0xC0000000);
		int fill = Math.round(WIDTH * Mth.clamp(shown, 0.0F, 1.0F));
		int color = switch (s.state()) {
			case FightPayload.CAUGHT -> 0xFF4CD964;
			case FightPayload.ESCAPED -> 0xFFE0453A;
			default -> pulse > 0 ? 0xFF9BE7FF : barColor(shown);
		};
		g.fill(x, y, x + fill, y + 8, color);

		// Time left.
		float time = s.ticksMax() <= 0 ? 0 : s.ticksLeft() / (float) s.ticksMax();
		g.fill(x - 1, y + 10, x + WIDTH + 1, y + 13, 0xA0000000);
		g.fill(x, y + 11, x + Math.round(WIDTH * time), y + 12, time < 0.25F ? 0xFFFF5040 : 0xFFE8E8E8);

		if (s.state() == FightPayload.FIGHTING) {
			g.centeredText(font, Component.translatable("angling.hud.reel"), sw / 2, y + 16, 0xFFBFE9FF);
		}
	}

	private static int barColor(float p) {
		int r = (int) Mth.lerp(p, 230, 80), gr = (int) Mth.lerp(p, 170, 220), b = (int) Mth.lerp(p, 40, 110);
		return 0xFF000000 | (r << 16) | (gr << 8) | b;
	}

	private FightHud() {}
}
