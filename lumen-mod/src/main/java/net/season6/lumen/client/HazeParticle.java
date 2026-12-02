package net.season6.lumen.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Fog-machine haze: a thick, soft puff. Leaves the nozzle slowly, drifts to a stop within ~10 blocks,
 * wanders (random walk) and rises a little while it grows to 2-3.5 blocks across, then fades after
 * 25-35 s. The puffs pile up around the machine first, so the cloud builds outward and is densest near
 * it; inside it you can't see far. Collides with blocks. Only puffs right at the camera fade.
 */
public class HazeParticle extends SingleQuadParticle {
	private final float maxSize;
	private final float maxAlpha;

	public HazeParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		this.hasPhysics = true;
		this.friction = 0.975F;
		this.gravity = -0.0015F;
		this.lifetime = 480 + random.nextInt(240);
		this.maxSize = 1.0F + random.nextFloat() * 0.7F;
		this.maxAlpha = 0.26F + random.nextFloat() * 0.1F;
		this.quadSize = 0.35F;
		this.alpha = 0.0F;
		float shade = 0.82F + random.nextFloat() * 0.1F;
		setColor(shade, shade, shade + 0.02F);
		this.roll = this.oRoll = random.nextFloat() * Mth.TWO_PI;
	}

	@Override
	public void tick() {
		super.tick();
		if (removed) return;
		// random walk: the cloud keeps creeping outward slowly instead of flying off
		xd += (random.nextFloat() - 0.5F) * 0.008F;
		zd += (random.nextFloat() - 0.5F) * 0.008F;
		yd += (random.nextFloat() - 0.5F) * 0.002F;
		float life = (float) age / lifetime;
		quadSize = 0.35F + (maxSize - 0.35F) * Math.min(1.0F, life * 3.5F);
		float fadeIn = Math.min(1.0F, age / 30.0F), fadeOut = Math.min(1.0F, (lifetime - age) / 120.0F);
		Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
		double distance = Math.sqrt(camera.distanceToSqr(x, y, z));
		float near = (float) Mth.clamp((distance - 0.4) / 1.0, 0.0, 1.0);
		alpha = maxAlpha * fadeIn * fadeOut * near;
		oRoll = roll;
		roll += 0.003F;
	}

	@Override
	protected Layer getLayer() {
		return Layer.TRANSLUCENT;
	}
}
