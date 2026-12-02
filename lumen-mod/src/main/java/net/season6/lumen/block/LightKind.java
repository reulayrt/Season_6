package net.season6.lumen.block;

import net.season6.lumen.light.LightSettings;
import net.season6.lumen.light.Motion;
import net.season6.lumen.light.Pattern;

/**
 * Every light block. Shapes are in model space with the light facing UP (pixels, 0-16); blocks
 * pointing elsewhere rotate them like their blockstate models do ({@link Facings}).
 */
public enum LightKind {
	LED_PANEL("led_panel", 12, 0, 0, 0, 16, 1, 16),
	LED_STRIP("led_strip", 9, 6.5, 0, 0, 9.5, 1, 16),
	HEX_TILE("hex_tile", 10, 1, 0, 1, 15, 1.5, 15),
	TRIANGLE_TILE("triangle_tile", 10, 1, 0, 1, 15, 1.5, 15),
	SQUARE_TILE("square_tile", 10, 1, 0, 1, 15, 1.5, 15),
	BULB("light_bulb", 14, 5, 0, 5, 11, 8, 11),
	HOOK("light_hook", 0, 6, 0, 6, 10, 3, 10),
	MOVING_HEAD("moving_head", 6, 2, 0, 2, 14, 14, 14),
	LASER("laser", 3, 3, 0, 3, 13, 6, 13),
	STROBE("strobe", 8, 2, 0, 2, 14, 3, 14),
	FOG_MACHINE("fog_machine", 0, 1, 0, 1, 15, 10, 15);

	public final String id;
	public final int maxLight;
	/** Box in pixels, facing UP. */
	public final double[] box;

	LightKind(String id, int maxLight, double... box) {
		this.id = id;
		this.maxLight = maxLight;
		this.box = box;
	}

	public boolean isStage() {
		return this == MOVING_HEAD || this == LASER;
	}

	/** Settings a freshly placed light starts with. */
	public LightSettings defaults() {
		return switch (this) {
			case STROBE -> new LightSettings(0xFFFFFF, 0x000000, Pattern.STROBE, 1.0F, 1.0F, Motion.STILL, 30.0F);
			case MOVING_HEAD -> new LightSettings(0x40C8FF, 0xFF00FF, Pattern.SOLID, 1.0F, 1.0F, Motion.SWEEP, 35.0F);
			case LASER -> new LightSettings(0x10FF10, 0xFF1010, Pattern.SOLID, 1.0F, 1.0F, Motion.SWEEP, 25.0F);
			case HOOK -> new LightSettings(0xFFC060, 0xFF4020, Pattern.SOLID, 1.0F, 1.0F, Motion.STILL, 30.0F);
			case BULB -> new LightSettings(0xFFD080, 0xFF8040, Pattern.SOLID, 1.0F, 1.0F, Motion.STILL, 30.0F);
			default -> LightSettings.DEFAULT;
		};
	}
}
