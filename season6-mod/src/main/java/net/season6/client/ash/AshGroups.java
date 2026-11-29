package net.season6.client.ash;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.particle.ParticleRenderType;

/**
 * Our own particle groups. Vanilla keeps every quad particle in one group capped at 16,384 (new ones
 * are randomly refused above 12,288), and an eruption (Disasterpiece's smoke, lava, lahars, quake
 * dust) fills it: the ash snow couldn't spawn and late cloud puffs were dropped. Separate groups have
 * their own cap. ParticleEngine only renders the groups in its RENDER_ORDER list, so
 * ParticleEngineMixin appends these.
 */
public final class AshGroups {
	/** Cloud puffs (a few thousand per cloud, long-lived). */
	public static final ParticleRenderType CLOUD = new ParticleRenderType("season6:ash_cloud", "ash cloud");
	/** Falling ash flakes around the player. */
	public static final ParticleRenderType FALL = new ParticleRenderType("season6:ash_fall", "ash fall");

	private static List<ParticleRenderType> cachedFrom;
	private static List<ParticleRenderType> cached;

	/** Vanilla's render order with our groups added after the normal quad particles. */
	public static List<ParticleRenderType> renderOrder(List<ParticleRenderType> vanilla) {
		if (vanilla != cachedFrom) {
			List<ParticleRenderType> order = new ArrayList<>(vanilla);
			int at = Math.max(0, order.indexOf(ParticleRenderType.SINGLE_QUADS)) + 1;
			order.add(Math.min(at, order.size()), FALL);
			order.add(Math.min(at, order.size()), CLOUD);
			cached = List.copyOf(order);
			cachedFrom = vanilla;
		}
		return cached;
	}

	private AshGroups() {}
}
