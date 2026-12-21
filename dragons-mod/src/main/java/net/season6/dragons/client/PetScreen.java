package net.season6.dragons.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.season6.dragons.net.PetActionPayload;
import net.season6.dragons.net.PetScreenPayload;
import net.season6.dragons.pet.DragonPet;
import net.season6.dragons.pet.Genes;
import net.season6.dragons.pet.PetKind;
import net.season6.dragons.pet.PetSkills;

/**
 * A dragon's skill tree (sneak + right-click your dragon): its level, XP, stats and genes on the left, the four
 * branches on the right (Body, Fang and Wing, its element, Breath), five rows each, unlocked by level and by the node
 * above (Breath's first row by the element's breath).
 * Clicking a node learns one rank (the server checks and sends the dragon back); Reset gives every point back for a
 * Nether Star (click twice).
 */
public class PetScreen extends Screen {
	private static final int W = 412, H = 222, TREE_X = 132, COL_W = 62, ROW_H = 36, NODE = 22, TREE_Y = 46;
	private static final int[] BRANCH_COLOR = { 0xFFE05A5A, 0xFFE0C060, 0, 0 };

	private PetScreenPayload data;
	private int left, top;
	private Button reset;
	private long confirmUntil;

	public PetScreen(PetScreenPayload data) {
		super(Component.translatable("dragons.pet.screen.title"));
		this.data = data;
	}

	public int entityId() {
		return data.entityId();
	}

	/** New data from the server (after learning a rank or a reset): keep the screen open, show it. */
	public void update(PetScreenPayload d) {
		this.data = d;
		confirmUntil = 0;
		refreshReset();
	}

	public static void receive(PetScreenPayload d) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() instanceof PetScreen s && s.entityId() == d.entityId()) s.update(d);
		else if (!d.refresh()) mc.gui.setScreen(new PetScreen(d));
	}

	@Override
	protected void init() {
		left = (width - W) / 2;
		top = (height - H) / 2;
		reset = addRenderableWidget(Button.builder(Component.translatable("dragons.pet.screen.reset"), b -> {
			long now = System.currentTimeMillis();
			if (now < confirmUntil) {
				ClientPlayNetworking.send(new PetActionPayload(data.entityId(), PetActionPayload.RESET, ""));
				confirmUntil = 0;
			} else {
				confirmUntil = now + 3000;
			}
			refreshReset();
		}).bounds(left + 8, top + H - 24, 116, 16).build());
		refreshReset();
	}

	private void refreshReset() {
		if (reset == null) return;
		boolean any = PetSkills.spent(data.kind(), data.skills()) > 0;
		reset.active = any && data.canReset();
		boolean confirming = System.currentTimeMillis() < confirmUntil;
		reset.setMessage(Component.translatable(confirming ? "dragons.pet.screen.reset_confirm" : "dragons.pet.screen.reset")
				.withStyle(confirming ? ChatFormatting.RED : ChatFormatting.WHITE));
		reset.setTooltip(Tooltip.create(Component.translatable(!any ? "dragons.pet.screen.reset_none"
				: data.canReset() ? "dragons.pet.screen.reset_tip" : "dragons.pet.screen.reset_star")));
	}

	@Override
	public void tick() {
		super.tick();
		if (confirmUntil != 0 && System.currentTimeMillis() >= confirmUntil) {
			confirmUntil = 0;
			refreshReset();
		}
		// the dragon is gone (died, too far, unloaded): close
		Entity e = minecraft.level == null ? null : minecraft.level.getEntity(data.entityId());
		if (!(e instanceof DragonPet) || minecraft.player == null || e.distanceToSqr(minecraft.player) > 16 * 16) onClose();
	}

	private int points() {
		return data.level() - PetSkills.spent(data.kind(), data.skills());
	}

	private Component petName() {
		Entity e = minecraft.level == null ? null : minecraft.level.getEntity(data.entityId());
		return e != null ? e.getDisplayName() : data.kind().displayName();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		g.fill(left - 2, top - 2, left + W + 2, top + H + 2, 0xEC101014);
		g.outline(left - 2, top - 2, W + 4, H + 4, 0xFF5A4A3A);
		super.extractRenderState(g, mouseX, mouseY, partial);
		PetKind kind = data.kind();
		Genes genes = data.genes();
		int x = left + 8, y = top + 8;

		// ---- name, level, XP -------------------------------------------------------------------------------
		g.text(font, petName(), x, y, 0xFFFFFFFF);
		y += 11;
		// a named dragon shows its kind under the name; otherwise how rare it is
		Entity self = minecraft.level == null ? null : minecraft.level.getEntity(data.entityId());
		Component sub = (self != null && self.hasCustomName() ? kind.displayName().copy()
				: Component.translatable(kind.legendary() ? "dragons.pet.screen.legendary" : "dragons.pet.screen.common"))
				.withStyle(kind.legendary() ? ChatFormatting.GOLD : ChatFormatting.GRAY);
		g.text(font, sub, x, y, 0xFFFFFFFF);
		y += 14;
		int lv = data.level();
		g.text(font, Component.translatable("dragons.pet.screen.level", lv, DragonPet.MAX_LEVEL), x, y, 0xFFFFE08A);
		y += 11;
		int from = DragonPet.xpFor(lv), to = DragonPet.xpFor(Math.min(DragonPet.MAX_LEVEL, lv + 1));
		float frac = lv >= DragonPet.MAX_LEVEL ? 1.0F : Mth.clamp((data.xp() - from) / (float) Math.max(1, to - from), 0.0F, 1.0F);
		g.fill(x, y, x + 116, y + 5, 0xFF2A2A30);
		g.fill(x, y, x + (int) (116 * frac), y + 5, 0xFF7CE07C);
		if (mouseX >= x && mouseX < x + 116 && mouseY >= y - 1 && mouseY < y + 6) {
			g.setTooltipForNextFrame(lv >= DragonPet.MAX_LEVEL ? Component.translatable("dragons.pet.screen.xp_max")
					: Component.translatable("dragons.pet.screen.xp", data.xp() - from, to - from), mouseX, mouseY);
		}
		y += 10;
		int pts = points();
		g.text(font, Component.translatable("dragons.pet.screen.points", pts), x, y, pts > 0 ? 0xFF7CE07C : 0xFFA0A0A0);
		y += 16;

		// ---- stats -----------------------------------------------------------------------------------------
		g.text(font, Component.translatable("dragons.pet.screen.stats").withStyle(ChatFormatting.UNDERLINE), x, y, 0xFFD0D0D0);
		y += 11;
		stat(g, x, y, "health", String.format("%.0f / %.0f", data.health(), data.maxHealth()));
		stat(g, x, y += 10, "attack", String.format("%.1f", data.attack()));
		stat(g, x, y += 10, "armor", String.format("%.0f", data.armor()));
		stat(g, x, y += 10, "speed", String.format("%.1f", DragonPet.groundPace(data.speed())));
		stat(g, x, y += 10, "fly_speed", String.format("%.1f", DragonPet.airPace(data.flySpeed())));
		y += 15;

		// ---- genes -----------------------------------------------------------------------------------------
		g.text(font, Component.translatable("dragons.pet.screen.genes").withStyle(ChatFormatting.UNDERLINE), x, y, 0xFFD0D0D0);
		y += 11;
		gene(g, x, y, "vigor", genes.vigor(), mouseX, mouseY);
		gene(g, x, y += 10, "might", genes.might(), mouseX, mouseY);
		gene(g, x, y += 10, "swiftness", genes.swiftness(), mouseX, mouseY);
		gene(g, x, y += 10, "overall", genes.overall(), mouseX, mouseY);

		// ---- the tree --------------------------------------------------------------------------------------
		int tx = left + TREE_X;
		g.fill(tx - 6, top + 6, tx - 5, top + H - 6, 0xFF3A3A44);
		for (int b = 0; b < PetSkills.BRANCHES; b++) {
			int cx = tx + b * COL_W + COL_W / 2;
			int color = b == PetSkills.ELEMENT ? 0xFF000000 | elementColor(kind) : b == PetSkills.BREATH ? 0xFF000000 | breathColor(kind) : BRANCH_COLOR[b];
			g.centeredText(font, Component.translatable(branchKey(kind, b)), cx, top + 10, color);
		}
		for (int r = 0; r < PetSkills.ROWS; r++) {
			int ry = top + TREE_Y + r * ROW_H - 18;
			boolean reached = lv >= PetSkills.ROW_LEVEL[r];
			g.text(font, "Lv " + PetSkills.ROW_LEVEL[r], tx + PetSkills.BRANCHES * COL_W - 2, ry + 7, reached ? 0xFF8A8A96 : 0xFF5A3A3A, false);
		}
		Map<String, Integer> ranks = data.skills();
		PetSkills.Node hover = null;
		for (PetSkills.Node n : PetSkills.tree(kind)) {
			int nx = nodeX(n), ny = nodeY(n);
			int rank = ranks.getOrDefault(n.id(), 0);
			String why = PetSkills.blocked(kind, n, ranks, lv, pts);
			// the line up to the node above
			if (n.row() > 0) {
				PetSkills.Node p = PetSkills.parent(kind, n);
				boolean on = p != null && ranks.getOrDefault(p.id(), 0) > 0;
				g.fill(nx + NODE / 2 - 1, ny - ROW_H + NODE + 9, nx + NODE / 2 + 1, ny - 1, on ? 0xFFB09050 : 0xFF404048);
			}
			int border = rank >= n.maxRank() ? 0xFFFFD24A : rank > 0 ? 0xFFE0A040 : why == null ? 0xFF7CE07C : 0xFF505058;
			int bg = rank > 0 ? 0xFF2E2A20 : why == null ? 0xFF1E2A1E : 0xFF18181C;
			g.fill(nx, ny, nx + NODE, ny + NODE, bg);
			g.outline(nx - 1, ny - 1, NODE + 2, NODE + 2, border);
			if (n.active()) g.outline(nx - 2, ny - 2, NODE + 4, NODE + 4, 0x60FFFFFF);
			g.item(new ItemStack(n.icon()), nx + 3, ny + 3);
			if (rank == 0 && why != null) g.fill(nx, ny, nx + NODE, ny + NODE, 0x90101014);
			String rk = rank + "/" + n.maxRank();
			g.centeredText(font, rk, nx + NODE / 2, ny + NODE + 2, rank >= n.maxRank() ? 0xFFFFD24A : rank > 0 ? 0xFFE0C080 : 0xFF8A8A96);
			if (mouseX >= nx - 1 && mouseX < nx + NODE + 1 && mouseY >= ny - 1 && mouseY < ny + NODE + 1) hover = n;
		}
		if (hover != null) g.setTooltipForNextFrame(tooltip(hover, ranks, lv, pts), mouseX, mouseY);
	}

	private void stat(GuiGraphicsExtractor g, int x, int y, String key, String value) {
		g.text(font, Component.translatable("dragons.pet.screen.stat." + key), x, y, 0xFFA0A0A8, false);
		g.text(font, value, x + 116 - font.width(value), y, 0xFFFFFFFF, false);
	}

	private void gene(GuiGraphicsExtractor g, int x, int y, String key, float v, int mx, int my) {
		g.text(font, Component.translatable("dragons.pet.screen.gene." + key), x, y, 0xFFA0A0A8, false);
		String grade = Genes.grade(v);
		g.text(font, grade, x + 116 - font.width(grade), y, Genes.gradeColor(v), false);
		int bx = x + 62;
		g.fill(bx, y + 2, bx + 40, y + 6, 0xFF2A2A30);
		g.fill(bx, y + 2, bx + (int) (40 * Mth.clamp(v, 0.0F, 1.0F)), y + 6, Genes.gradeColor(v));
		if (mx >= x && mx < x + 116 && my >= y - 1 && my < y + 9)
			g.setTooltipForNextFrame(Component.translatable("dragons.pet.screen.gene." + key + ".tip", Math.round(v * 100)), mx, my);
	}

	private List<FormattedCharSequence> tooltip(PetSkills.Node n, Map<String, Integer> ranks, int lv, int pts) {
		List<FormattedCharSequence> out = new ArrayList<>();
		int rank = ranks.getOrDefault(n.id(), 0);
		out.add(Component.translatable("dragons.skill." + n.id()).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD).getVisualOrderText());
		out.add(Component.translatable(n.active() ? "dragons.pet.screen.active" : "dragons.pet.screen.passive")
				.withStyle(n.active() ? ChatFormatting.AQUA : ChatFormatting.DARK_AQUA).getVisualOrderText());
		out.addAll(font.split(Component.translatable("dragons.skill." + n.id() + ".desc").withStyle(ChatFormatting.GRAY), 200));
		out.add(Component.translatable("dragons.pet.screen.rank", rank, n.maxRank()).withStyle(ChatFormatting.YELLOW).getVisualOrderText());
		if (rank < n.maxRank()) out.add(Component.translatable("dragons.pet.screen.cost", n.cost()).withStyle(ChatFormatting.YELLOW).getVisualOrderText());
		String why = PetSkills.blocked(data.kind(), n, ranks, lv, pts);
		if (why == null) out.add(Component.translatable("dragons.pet.screen.click").withStyle(ChatFormatting.GREEN).getVisualOrderText());
		else {
			PetSkills.Node p = PetSkills.parent(data.kind(), n);
			Component c = switch (why) {
				case "dragons.skill.level" -> Component.translatable(why, n.minLevel());
				case "dragons.skill.locked" -> Component.translatable(why, p == null ? Component.empty() : Component.translatable("dragons.skill." + p.id()));
				default -> Component.translatable(why);
			};
			out.add(c.copy().withStyle(why.equals("dragons.skill.maxed") ? ChatFormatting.GOLD : ChatFormatting.RED).getVisualOrderText());
		}
		return out;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		if (event.button() != 0) return false;
		double mx = event.x(), my = event.y();
		for (PetSkills.Node n : PetSkills.tree(data.kind())) {
			int nx = nodeX(n), ny = nodeY(n);
			if (mx >= nx - 1 && mx < nx + NODE + 1 && my >= ny - 1 && my < ny + NODE + 1) {
				if (PetSkills.blocked(data.kind(), n, data.skills(), data.level(), points()) == null) {
					ClientPlayNetworking.send(new PetActionPayload(data.entityId(), PetActionPayload.LEARN, n.id()));
					minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance
							.forUI(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1.4F, 0.35F));
				}
				return true;
			}
		}
		return false;
	}

	private int nodeX(PetSkills.Node n) {
		return left + TREE_X + n.branch() * COL_W + (COL_W - NODE) / 2;
	}

	private int nodeY(PetSkills.Node n) {
		return top + TREE_Y + n.row() * ROW_H - 18;
	}

	private static String branchKey(PetKind kind, int b) {
		if (b == PetSkills.BODY) return "dragons.pet.screen.branch.body";
		if (b == PetSkills.FANG) return "dragons.pet.screen.branch.fang";
		if (b == PetSkills.BREATH) return "dragons.pet.screen.branch.breath";
		return "dragons.pet.screen.branch." + switch (kind) {
			case GLACIUS -> "frost";
			case MYTHRAX -> "storm";
			case ENDER -> "void";
			case VORGRATH -> "ash";
			default -> "fire";
		};
	}

	private static int elementColor(PetKind kind) {
		return switch (kind) {
			case GLACIUS -> 0x9FD8FF;
			case MYTHRAX -> 0xFFE14A;
			case ENDER -> 0xB57BFF;
			case VORGRATH -> 0xFF8A3A;
			default -> 0xFF9A50;
		};
	}

	/** Breath's header: the element's colour, paler. */
	private static int breathColor(PetKind kind) {
		int c = elementColor(kind);
		int r = (c >> 16 & 0xFF) + 255 >> 1, g = (c >> 8 & 0xFF) + 255 >> 1, b = (c & 0xFF) + 255 >> 1;
		return r << 16 | g << 8 | b;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

}
