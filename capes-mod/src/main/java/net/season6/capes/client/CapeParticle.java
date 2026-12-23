package net.season6.capes.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * One particle of a dragon cape (mist, flames, sparks, stars, trail puffs). Created on the client only, by
 * {@link CapeFx}, from a {@link Look}: size, colour and alpha over its life, drift, glow. Lives in its own particle
 * group ({@link #GROUP}), so a big effect elsewhere can't crowd it out, and draws through {@link SoftLayer}.
 */
public class CapeParticle extends SingleQuadParticle {
	public static final ParticleRenderType GROUP = new ParticleRenderType("capes:cape_fx", "cape effects");
	private static final int FULL_BRIGHT = 0xF000F0;

	private static List<ParticleRenderType> orderFrom, order;

	/** The render order with our group right after vanilla's quad particles (same list for the same input). */
	public static List<ParticleRenderType> renderOrder(List<ParticleRenderType> in) {
		if (in != orderFrom) {
			List<ParticleRenderType> out = new ArrayList<>(in);
			if (!out.contains(GROUP)) out.add(Math.min(out.size(), Math.max(0, out.indexOf(ParticleRenderType.SINGLE_QUADS)) + 1), GROUP);
			order = List.copyOf(out);
			orderFrom = in;
		}
		return order;
	}

	/**
	 * How a particle looks and moves.
	 *
	 * @param size0 size at birth (half-width, like vanilla's quadSize)
	 * @param size1 size at death
	 * @param life0 shortest life, ticks
	 * @param life1 longest life
	 * @param rgb0 colour at birth
	 * @param rgb1 colour at death
	 * @param alpha peak alpha
	 * @param fadeIn ticks to fade in
	 * @param rise upward acceleration per tick (negative = falls)
	 * @param friction velocity kept per tick
	 * @param glow full-bright (reads in the dark)
	 * @param twinkle flickers
	 * @param spin roll per tick (random sign, up to this)
	 */
	public record Look(float size0, float size1, int life0, int life1, int rgb0, int rgb1, float alpha, float fadeIn, float rise, float friction,
			boolean glow, boolean twinkle, float spin, boolean upright) {
	}

	private final Look look;
	private final float spin, sizeJitter;

	public CapeParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, TextureAtlasSprite sprite, Look look) {
		super(level, x, y, z, sprite);
		this.look = look;
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		this.hasPhysics = false;
		this.gravity = 0.0F;
		this.friction = look.friction();
		this.lifetime = look.life0() + (look.life1() > look.life0() ? random.nextInt(look.life1() - look.life0() + 1) : 0);
		this.sizeJitter = 0.8F + random.nextFloat() * 0.4F;
		this.spin = (random.nextFloat() * 2.0F - 1.0F) * look.spin();
		this.roll = this.oRoll = look.upright() ? 0.0F : random.nextFloat() * Mth.TWO_PI;
		update();
	}

	public static CapeParticle spawn(SpriteSet sprites, Vec3 at, Vec3 velocity, Look look) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || sprites == null) return null;
		CapeParticle p = new CapeParticle(mc.level, at.x, at.y, at.z, velocity.x, velocity.y, velocity.z, sprites.get(mc.level.getRandom()), look);
		mc.particleEngine.add(p);
		return p;
	}

	@Override
	public void tick() {
		oRoll = roll;
		xo = x;
		yo = y;
		zo = z;
		if (age++ >= lifetime) {
			remove();
			return;
		}
		yd += look.rise();
		move(xd, yd, zd);
		xd *= friction;
		yd *= friction;
		zd *= friction;
		roll += spin;
		update();
	}

	private void update() {
		float k = Math.min(1.0F, (float) age / Math.max(1, lifetime));
		quadSize = Mth.lerp(k, look.size0(), look.size1()) * sizeJitter;
		float a = look.alpha() * Math.min(1.0F, (age + 1) / Math.max(1.0F, look.fadeIn())) * (1.0F - k * k);
		if (look.twinkle()) a *= 0.45F + 0.55F * Math.abs(Mth.sin((age + sizeJitter * 17.0F) * 0.9F));
		alpha = a * cameraFade();
		int c0 = look.rgb0(), c1 = look.rgb1();
		setColor(Mth.lerp(k, (c0 >> 16 & 255) / 255.0F, (c1 >> 16 & 255) / 255.0F), Mth.lerp(k, (c0 >> 8 & 255) / 255.0F, (c1 >> 8 & 255) / 255.0F),
				Mth.lerp(k, (c0 & 255) / 255.0F, (c1 & 255) / 255.0F));
	}

	/** 0 at the camera, 1 from about two blocks past the particle's size: a trail rushing at a chase camera (F5) fades away
	 * before it fills the screen. */
	private float cameraFade() {
		Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
		double d = Math.sqrt(camera.distanceToSqr(x, y, z)) / (1.4 + quadSize * 3.0);
		return d >= 1.0 ? 1.0F : (float) (d * d);
	}

	@Override
	public int getLightCoords(float partialTick) {
		return look.glow() ? FULL_BRIGHT : super.getLightCoords(partialTick);
	}

	@Override
	protected Layer getLayer() {
		return SoftLayer.get();
	}

	@Override
	public ParticleRenderType getGroup() {
		return GROUP;
	}
}
