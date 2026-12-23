package net.season6.capes.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.season6.capes.Capes;

public final class CapesClient implements ClientModInitializer {
	/** The particle sprites, filled in when the particle atlas loads ({@link CapeFx} makes the particles itself). */
	public static SpriteSet PUFF, GLINT, FLAME, DOT, ARC;

	private static final CapeParticle.Look PLAIN = new CapeParticle.Look(0.1F, 0.1F, 20, 20, 0xFFFFFF, 0xFFFFFF, 1.0F, 0, 0.0F, 0.95F, true, false, 0.0F, false);

	@Override
	public void onInitializeClient() {
		SoftLayer.init();
		ParticleProviderRegistry reg = ParticleProviderRegistry.getInstance();
		reg.register(Capes.PUFF, sprites -> provider(PUFF = sprites));
		reg.register(Capes.GLINT, sprites -> provider(GLINT = sprites));
		reg.register(Capes.FLAME, sprites -> provider(FLAME = sprites));
		reg.register(Capes.DOT, sprites -> provider(DOT = sprites));
		reg.register(Capes.ARC, sprites -> provider(ARC = sprites));
		ClientTickEvents.END_CLIENT_TICK.register(CapeFx::tick);
	}

	/** For /particle: a plain glowing particle with that sprite. */
	private static net.minecraft.client.particle.ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, xd, yd, zd, random) -> new CapeParticle(level, x, y, z, xd, yd, zd, sprites.get(random), PLAIN);
	}
}
