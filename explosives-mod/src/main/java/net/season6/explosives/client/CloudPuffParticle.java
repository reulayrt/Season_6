package net.season6.explosives.client;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;

/**
 * One puff of a Bomb's mushroom cloud. It doesn't move on its own: every tick MushroomCloud places it
 * on the cloud's current shape and sets its colour, alpha and size.
 */
public class CloudPuffParticle extends FxParticle {
	MushroomCloud cloud;
	MushroomCloud.Role role = MushroomCloud.Role.CAP;
	float u, v, w, phase, sizeFactor = 1.0F;
	float shade = 1.0F;

	public CloudPuffParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, 0.0, 0.0, 0.0, sprites);
		this.lifetime = 20;
		this.alpha = 0.0F;
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		this.oRoll = this.roll;
		if (cloud == null || this.age++ >= this.lifetime || cloud.isGone()) {
			this.remove();
			return;
		}
		cloud.place(this);
		this.roll += 0.0015F * (phase - 0.5F);
	}

	void moveTo(double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
	}

	/** No interpolation from the spawn point on the first frame. */
	void snap() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
	}

	void look(float r, float g, float b, float alpha, float size) {
		this.setColor(r, g, b);
		this.alpha = alpha;
		this.quadSize = size;
		this.baseSize = size;
	}

	@Override
	public float getQuadSize(float partialTick) {
		return quadSize;
	}

	@Override
	public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
		if (this.alpha > 0.004F) super.extract(state, camera, partialTick);
	}

	@Override
	public int getLightCoords(float partialTick) {
		return role == MushroomCloud.Role.EMBER ? FULL_BRIGHT : 0xF00000; // sky light 15, block 0: lit like open sky
	}

	@Override
	protected Layer getLayer() {
		return role == MushroomCloud.Role.EMBER ? FxLayers.glow() : FxLayers.smoke();
	}
}
