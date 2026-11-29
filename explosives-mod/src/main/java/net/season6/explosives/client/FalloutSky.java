package net.season6.explosives.client;

import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;

/**
 * Positional environment-attribute layers on the client level (added by ClientLevelMixin): under a
 * mushroom cloud the sky, fog and clouds go smoky-dark and sky light drops to zero, so the ground in
 * its shadow is lit like night; the detonation flash briefly does the opposite. Same mechanism the
 * volcanic ash biomes use, but driven by the camera's distance from the cloud.
 */
public final class FalloutSky {
	private static final int DARK_SKY = 0x1A1612;
	private static final int DARK_FOG = 0x2B241F;
	private static final int DARK_CLOUD = 0x2A2622;
	private static final int DIM_SKY_LIGHT = 0x9A7A62;
	private static final int FLASH_SKY = 0xFFF0D8;
	private static final int FLASH_FOG = 0xFFD9A8;

	public static void addLayers(EnvironmentAttributeSystem.Builder builder) {
		builder.addPositionalLayer(EnvironmentAttributes.SKY_COLOR, (v, pos, i) -> flash(mixRgb(v, DARK_SKY, dark(pos)), FLASH_SKY, flash(pos) * 0.85F));
		builder.addPositionalLayer(EnvironmentAttributes.FOG_COLOR, (v, pos, i) -> flash(mixRgb(v, DARK_FOG, dark(pos)), FLASH_FOG, flash(pos) * 0.8F));
		builder.addPositionalLayer(EnvironmentAttributes.CLOUD_COLOR, (v, pos, i) -> mixRgb(v, DARK_CLOUD, dark(pos)));
		builder.addPositionalLayer(EnvironmentAttributes.SKY_LIGHT_COLOR, (v, pos, i) -> mixRgb(v, DIM_SKY_LIGHT, dark(pos) * 0.6F));
		builder.addPositionalLayer(EnvironmentAttributes.SKY_LIGHT_FACTOR, (v, pos, i) -> Math.max(v * (1.0F - dark(pos)), flash(pos)));
		builder.addPositionalLayer(EnvironmentAttributes.STAR_BRIGHTNESS, (v, pos, i) -> v * (1.0F - dark(pos)));
		builder.addPositionalLayer(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, (v, pos, i) -> {
			float d = dark(pos);
			return d <= 0 ? v : ARGB.color((int) (ARGB.alpha(v) * (1.0F - d)), v & 0xFFFFFF);
		});
		builder.addPositionalLayer(EnvironmentAttributes.FOG_END_DISTANCE, (v, pos, i) -> {
			float d = dark(pos);
			return d <= 0 || v <= 240.0F ? v : Mth.lerp(d, v, 240.0F);
		});
	}

	private static float dark(Vec3 pos) {
		return MushroomCloud.darknessAt(pos);
	}

	private static float flash(Vec3 pos) {
		return MushroomCloud.flashAt(pos);
	}

	private static int flash(int color, int target, float amount) {
		return amount <= 0 ? color : mixRgb(color, target, amount);
	}

	/** Lerp the RGB channels toward target, keeping the original alpha. */
	private static int mixRgb(int color, int target, float t) {
		if (t <= 0) return color;
		int r = (int) Mth.lerp(t, ARGB.red(color), ARGB.red(target));
		int g = (int) Mth.lerp(t, ARGB.green(color), ARGB.green(target));
		int b = (int) Mth.lerp(t, ARGB.blue(color), ARGB.blue(target));
		return ARGB.color(ARGB.alpha(color), r, g, b);
	}

	private FalloutSky() {}
}
