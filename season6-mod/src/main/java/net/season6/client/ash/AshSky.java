package net.season6.client.ash;

import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;

/**
 * Positional environment-attribute layers on the client level (added by ClientLevelMixin), adapted
 * from the explosives mod's FalloutSky: under a volcanic ash canopy the sky, fog and clouds go
 * ash-grey and dark, sky light drops to zero (lit like night), and an ash haze closes the fog in.
 */
public final class AshSky {
	private static final int ASH_SKY = 0x1E1B18;
	private static final int ASH_FOG = 0x3A3430;
	private static final int ASH_CLOUD = 0x2E2A27;
	private static final int DIM_SKY_LIGHT = 0x8E7C6C;
	/** Fog end under full ash: visibility drops to this many blocks. */
	private static final float ASH_FOG_END = 120.0F;

	public static void addLayers(EnvironmentAttributeSystem.Builder builder) {
		builder.addPositionalLayer(EnvironmentAttributes.SKY_COLOR, (v, pos, i) -> mixRgb(v, ASH_SKY, dark(pos)));
		builder.addPositionalLayer(EnvironmentAttributes.FOG_COLOR, (v, pos, i) -> mixRgb(v, ASH_FOG, dark(pos)));
		builder.addPositionalLayer(EnvironmentAttributes.CLOUD_COLOR, (v, pos, i) -> mixRgb(v, ASH_CLOUD, dark(pos)));
		builder.addPositionalLayer(EnvironmentAttributes.SKY_LIGHT_COLOR, (v, pos, i) -> mixRgb(v, DIM_SKY_LIGHT, dark(pos) * 0.6F));
		builder.addPositionalLayer(EnvironmentAttributes.SKY_LIGHT_FACTOR, (v, pos, i) -> v * (1.0F - dark(pos)));
		builder.addPositionalLayer(EnvironmentAttributes.STAR_BRIGHTNESS, (v, pos, i) -> v * (1.0F - dark(pos)));
		builder.addPositionalLayer(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, (v, pos, i) -> {
			float d = dark(pos);
			return d <= 0 ? v : ARGB.color((int) (ARGB.alpha(v) * (1.0F - d)), v & 0xFFFFFF);
		});
		builder.addPositionalLayer(EnvironmentAttributes.FOG_END_DISTANCE, (v, pos, i) -> {
			float d = dark(pos);
			return d <= 0 || v <= ASH_FOG_END ? v : Mth.lerp(d, v, ASH_FOG_END);
		});
	}

	private static float dark(Vec3 pos) {
		return VolcanoCloud.darknessAt(pos);
	}

	/** Lerp the RGB channels toward target, keeping the original alpha. */
	private static int mixRgb(int color, int target, float t) {
		if (t <= 0) return color;
		int r = (int) Mth.lerp(t, ARGB.red(color), ARGB.red(target));
		int g = (int) Mth.lerp(t, ARGB.green(color), ARGB.green(target));
		int b = (int) Mth.lerp(t, ARGB.blue(color), ARGB.blue(target));
		return ARGB.color(ARGB.alpha(color), r, g, b);
	}

	private AshSky() {}
}
