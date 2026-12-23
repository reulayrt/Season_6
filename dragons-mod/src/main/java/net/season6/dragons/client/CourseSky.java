package net.season6.dragons.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;

/**
 * The Ascendant's trial courses (1.22.0) lie 205 blocks north of its island, out in the void. The arena's fog (24 to 160
 * blocks, dimension type) hid most of the Leap, the drifting rock round it and the tear the dragon rips in the sky, so out
 * there the fog is pushed back (start 60, end 340), easing in over 50 blocks as you leave the island's side. Positional
 * environment layers on the client level ({@code mixin.client.ClientLevelMixin}); only in the Ascendant's arena.
 */
public final class CourseSky {
	/** Distance north of a slot's middle where the clear air begins, and where it is full. */
	private static final double FROM = 130, FULL = 180;
	private static final float START = 60.0F, END = 340.0F;

	public static void addLayers(ClientLevel level, EnvironmentAttributeSystem.Builder builder) {
		if (!level.dimension().equals(DragonKind.ENDER.arena())) return;
		builder.addPositionalLayer(EnvironmentAttributes.FOG_START_DISTANCE, (v, pos, i) -> {
			float k = clear(pos);
			return k <= 0 ? v : Mth.lerp(k, v, Math.max(v, START));
		});
		builder.addPositionalLayer(EnvironmentAttributes.FOG_END_DISTANCE, (v, pos, i) -> {
			float k = clear(pos);
			return k <= 0 ? v : Mth.lerp(k, v, Math.max(v, END));
		});
		builder.addPositionalLayer(EnvironmentAttributes.SKY_FOG_END_DISTANCE, (v, pos, i) -> {
			float k = clear(pos);
			return k <= 0 ? v : Mth.lerp(k, v, Math.max(v, END));
		});
	}

	/** 0 on the island, 1 out over the courses. */
	private static float clear(Vec3 pos) {
		double north = -pos.z; // every slot's middle is at z 0
		double side = Math.abs(pos.x - Math.round(pos.x / 4096.0) * 4096.0);
		if (side > 400) return 0.0F;
		return (float) Mth.clamp((north - FROM) / (FULL - FROM), 0.0, 1.0);
	}

	private CourseSky() {}
}
