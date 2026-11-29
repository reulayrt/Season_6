package net.season6.explosives.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;

/** A glowing ball of fire: additive, full-bright, white-hot → yellow → orange → deep red → gone. */
public class FireballParticle extends FxParticle {
	public FireballParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, xd, yd, zd, sprites);
		this.lifetime = 20 + this.random.nextInt(15);
		this.friction = 0.86F;
		this.gravity = -0.25F;
		this.growth = 1.6F;
		size(1.5F);
	}

	@Override
	public void tick() {
		super.tick();
		float t = progress(0.0F);
		float r, g, b;
		if (t < 0.15F) {
			float k = t / 0.15F;
			r = 1.0F; g = Mth.lerp(k, 1.0F, 0.85F); b = Mth.lerp(k, 0.9F, 0.35F);
		} else if (t < 0.5F) {
			float k = (t - 0.15F) / 0.35F;
			r = 1.0F; g = Mth.lerp(k, 0.85F, 0.42F); b = Mth.lerp(k, 0.35F, 0.07F);
		} else {
			float k = (t - 0.5F) / 0.5F;
			r = Mth.lerp(k, 1.0F, 0.35F); g = Mth.lerp(k, 0.42F, 0.05F); b = Mth.lerp(k, 0.07F, 0.01F);
		}
		this.setColor(r, g, b);
		this.alpha = maxAlpha * (t < 0.55F ? 1.0F : 1.0F - (t - 0.55F) / 0.45F);
		this.oRoll = this.roll;
		this.roll += 0.02F;
	}

	@Override
	public int getLightCoords(float partialTick) {
		return FULL_BRIGHT;
	}

	@Override
	protected Layer getLayer() {
		return FxLayers.glow();
	}
}
