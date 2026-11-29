package net.season6.client.ash;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.util.Mth;

/**
 * One puff of a volcanic ash cloud (adapted from the explosives mod's CloudPuffParticle). It doesn't
 * move on its own: every tick VolcanoCloud places it on the cloud's current shape and sets its
 * colour, alpha and size. Lives until its cloud is gone.
 */
public class AshPuffParticle extends SingleQuadParticle {
	private static final int FULL_BRIGHT = 0xF000F0;

	VolcanoCloud cloud;
	VolcanoCloud.Role role = VolcanoCloud.Role.CANOPY;
	float u, v, w, phase, sizeFactor = 1.0F;
	float shade = 1.0F;

	public AshPuffParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.hasPhysics = false;
		this.lifetime = 20;
		this.alpha = 0.0F;
		this.roll = this.oRoll = this.random.nextFloat() * Mth.TWO_PI;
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
		return role == VolcanoCloud.Role.EMBER ? FULL_BRIGHT : 0xF00000; // sky light 15, block 0: lit like open sky
	}

	@Override
	public ParticleRenderType getGroup() {
		return AshGroups.CLOUD;
	}

	@Override
	protected Layer getLayer() {
		return role == VolcanoCloud.Role.EMBER ? AshLayers.glow() : AshLayers.smoke();
	}
}
