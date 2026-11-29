package net.season6.client.ash;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;

/**
 * One flake of the ash snow under a volcanic ash cloud (VolcanoCloud.ashfall). Bigger and denser
 * than vanilla white_ash so it reads as heavy ashfall; drifts and sways down, settles on the ground
 * and fades. Faintly self-lit so it stays visible when the ash makes it night.
 */
public class AshFlakeParticle extends SingleQuadParticle {
	/** Block light 6 (sky light kept): ash catching a little glow from the eruption. */
	private static final int MIN_BLOCK_LIGHT = 6 << 4;
	private static final int FADE = 12;

	private final float phase;
	private final float sway;
	private final float baseAlpha;

	public AshFlakeParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.hasPhysics = true;
		this.gravity = 0.0F;
		this.friction = 1.0F;
		this.lifetime = 110 + this.random.nextInt(60);
		this.quadSize = 0.07F + this.random.nextFloat() * 0.09F;
		this.phase = this.random.nextFloat() * Mth.TWO_PI;
		this.sway = 0.012F + this.random.nextFloat() * 0.018F;
		this.xd = 0.012 + this.random.nextGaussian() * 0.006; // light, steady drift
		this.zd = 0.006 + this.random.nextGaussian() * 0.006;
		this.yd = -(0.045 + this.random.nextFloat() * 0.05);
		float grey = 0.55F + this.random.nextFloat() * 0.3F;
		this.setColor(grey * 1.03F, grey, grey * 0.95F);
		this.baseAlpha = 0.75F + this.random.nextFloat() * 0.25F;
		this.alpha = 0.0F;
		this.roll = this.oRoll = this.random.nextFloat() * Mth.TWO_PI;
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		this.oRoll = this.roll;
		if (this.age++ >= this.lifetime) {
			this.remove();
			return;
		}
		if (this.onGround && this.age < this.lifetime - FADE) this.age = this.lifetime - FADE; // settle, fade
		double s = Math.sin(this.age * 0.09 + this.phase) * this.sway;
		this.move(this.xd + s, this.onGround ? 0.0 : this.yd, this.zd + s * 0.6);
		this.roll += s * 2.0F;
		float in = Mth.clamp(this.age / (float) FADE, 0.0F, 1.0F);
		float out = Mth.clamp((this.lifetime - this.age) / (float) FADE, 0.0F, 1.0F);
		this.alpha = this.baseAlpha * Math.min(in, out);
	}

	@Override
	public int getLightCoords(float partialTick) {
		int packed = super.getLightCoords(partialTick);
		return (packed & 0xFFFF0000) | Math.max(packed & 0xFFFF, MIN_BLOCK_LIGHT);
	}

	@Override
	public ParticleRenderType getGroup() {
		return AshGroups.FALL;
	}

	@Override
	protected Layer getLayer() {
		return Layer.TRANSLUCENT;
	}
}
