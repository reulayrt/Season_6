package net.season6.explosives.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;

/**
 * Base for the explosion particles: big, camera-facing, no block collision, with size/colour/alpha
 * curves over their life. Spawned through ExplosionEffects, which tunes size/life/colour after
 * creation (providers only get a position and velocity).
 */
public abstract class FxParticle extends SingleQuadParticle {
	protected static final int FULL_BRIGHT = 0xF000F0;
	protected float baseSize = 1.0F;
	protected float maxAlpha = 1.0F;
	protected float growth = 1.0F;

	protected FxParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		this.hasPhysics = false;
		this.roll = this.oRoll = this.random.nextFloat() * Mth.TWO_PI;
	}

	public FxParticle size(float size) {
		this.baseSize = size;
		this.quadSize = size;
		return this;
	}

	public FxParticle life(int ticks) {
		this.lifetime = Math.max(1, ticks);
		return this;
	}

	public FxParticle tint(float r, float g, float b) {
		this.setColor(r, g, b);
		return this;
	}

	public FxParticle alpha(float alpha) {
		this.maxAlpha = alpha;
		this.alpha = alpha;
		return this;
	}

	/** Size multiplier reached at the end of life. */
	public FxParticle grow(float factor) {
		this.growth = factor;
		return this;
	}

	public FxParticle drag(float friction) {
		this.friction = friction;
		return this;
	}

	/** Negative = rises. Vanilla units (yd -= 0.04 * gravity per tick). */
	public FxParticle buoyancy(float gravity) {
		this.gravity = gravity;
		return this;
	}

	protected float progress(float partialTick) {
		return Mth.clamp((this.age + partialTick) / (float) this.lifetime, 0.0F, 1.0F);
	}

	@Override
	public float getQuadSize(float partialTick) {
		return baseSize * Mth.lerp(progress(partialTick), 1.0F, growth);
	}
}
