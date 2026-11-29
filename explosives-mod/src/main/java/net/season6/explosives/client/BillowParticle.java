package net.season6.explosives.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;

/** A big puff of smoke: rises, swells, fades in then out. Lit by the world (dark at night). */
public class BillowParticle extends FxParticle {
	private float heat;

	public BillowParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, xd, yd, zd, sprites);
		this.lifetime = 60 + this.random.nextInt(40);
		this.friction = 0.93F;
		this.gravity = -0.12F;
		this.growth = 2.2F;
		this.maxAlpha = 0.8F;
		this.alpha = 0.0F;
		size(2.0F);
		this.setColor(0.32F, 0.3F, 0.29F);
	}

	/** Start glowing orange (lit from inside by the fireball) and cool down over the first ~third of life. */
	public BillowParticle hot(float heat) {
		this.heat = heat;
		return this;
	}

	@Override
	public void tick() {
		super.tick();
		float t = progress(0.0F);
		float in = Math.min(1.0F, t / 0.08F);
		float out = t < 0.55F ? 1.0F : 1.0F - (t - 0.55F) / 0.45F;
		this.alpha = maxAlpha * in * out;
		this.oRoll = this.roll;
		this.roll += 0.006F;
	}

	@Override
	public int getLightCoords(float partialTick) {
		float t = progress(partialTick);
		if (heat > 0 && t < 0.35F) return FULL_BRIGHT;
		return super.getLightCoords(partialTick);
	}

	@Override
	public void extract(net.minecraft.client.renderer.state.level.QuadParticleRenderState state, net.minecraft.client.Camera camera, float partialTick) {
		if (heat > 0) {
			float t = progress(partialTick);
			float k = Math.max(0.0F, 1.0F - t / 0.35F) * heat;
			float r = rCol, g = gCol, b = bCol;
			this.rCol = r + (1.0F - r) * k;
			this.gCol = g + (0.45F - g) * k;
			this.bCol = b + (0.12F - b) * k;
			super.extract(state, camera, partialTick);
			this.rCol = r;
			this.gCol = g;
			this.bCol = b;
		} else {
			super.extract(state, camera, partialTick);
		}
	}

	@Override
	protected Layer getLayer() {
		return FxLayers.smoke();
	}
}
