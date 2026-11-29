package net.season6.explosives.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;

/** Dust kicked up by the blast wave: races outward along the ground, swelling and thinning out. */
public class ShockwaveParticle extends FxParticle {
	public ShockwaveParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, xd, yd, zd, sprites);
		this.lifetime = 20;
		this.friction = 0.975F;
		this.gravity = 0.0F;
		this.growth = 3.0F;
		this.maxAlpha = 0.75F;
		size(2.0F);
		this.setColor(0.78F, 0.72F, 0.62F);
	}

	@Override
	public void tick() {
		super.tick();
		float t = progress(0.0F);
		this.alpha = maxAlpha * (1.0F - t) * Math.min(1.0F, t / 0.05F + 0.3F);
	}

	@Override
	protected Layer getLayer() {
		return FxLayers.smoke();
	}
}
