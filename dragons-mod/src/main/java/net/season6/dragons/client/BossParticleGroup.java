package net.season6.dragons.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.particle.ParticleRenderType;

/**
 * The bosses' fire and frost particles in their own particle group. Vanilla keeps every quad particle in one group
 * capped at 16,384 and refuses new ones at random above 12,288; Vorgrath's phase change (channel, burst, fire blocks,
 * lava) went past that, so telegraph marks could be dropped, and it starved vanilla's own particles. A separate group
 * has its own cap. ParticleEngine only renders the groups in RENDER_ORDER, so {@code mixin.client.ParticleEngineMixin}
 * adds this one (season6 adds its ash groups the same way; the two chain).
 */
public final class BossParticleGroup {
	public static final ParticleRenderType GROUP = new ParticleRenderType("dragons:boss_fx", "dragon fire and frost");

	private static List<ParticleRenderType> cachedFrom, cached;

	private BossParticleGroup() {}

	/** The render order with our group right after the normal quad particles (same list each time for the same input). */
	public static List<ParticleRenderType> renderOrder(List<ParticleRenderType> order) {
		if (order != cachedFrom) {
			List<ParticleRenderType> out = new ArrayList<>(order);
			if (!out.contains(GROUP)) out.add(Math.min(out.size(), Math.max(0, out.indexOf(ParticleRenderType.SINGLE_QUADS)) + 1), GROUP);
			cached = List.copyOf(out);
			cachedFrom = order;
		}
		return cached;
	}
}
