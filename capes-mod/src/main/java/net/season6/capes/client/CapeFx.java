package net.season6.capes.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;
import net.season6.capes.CapeSlot;
import net.season6.capes.CapeTheme;
import net.season6.capes.CapeType;
import net.season6.capes.client.CapeParticle.Look;

/**
 * The dragon capes' particles, made on each client for every player it sees wearing one (the cape is synced): what
 * comes off the cape (icy mist rolling off the cloth and pouring from the icicles, the fire cape ablaze with flames,
 * licks, embers, a heat glow and smoke, sparks and arcs, dark-matter wisps and stars), and a trail along the path of the
 * hem while the wearer runs, glides or rides fast, like a boost trail: mist and fire as particles (they stay where they
 * are made, so the trail's length is speed × their life); lightning and open space as ribbons ({@link CapeTrails}, fed
 * from here), with a few sparks or stars. Positions follow the cape as vanilla swings it (back and up as you speed up)
 * and stay within its outline (narrower towards the collar). The particle setting thins them out (decreased 1/2,
 * minimal 1/6).
 */
public final class CapeFx {
	private static final double RANGE = 72.0;
	/** Above this many blocks a tick it's a teleport, not a trail. */
	private static final double JUMP = 6.0;

	// frost: icy mist rolling off the cloth and sinking, mist pouring from the icicles, glints; a trail of mist with glints and snow
	private static final Look FROST_MIST = new Look(0.13F, 0.55F, 28, 44, 0xD6F0FF, 0x96CCFF, 0.24F, 6, -0.0007F, 0.94F, true, false, 0.02F, false);
	private static final Look FROST_POUR = new Look(0.1F, 0.6F, 30, 46, 0xD0EDFF, 0x8CC4FF, 0.2F, 6, -0.0012F, 0.95F, true, false, 0.015F, false);
	private static final Look FROST_GLINT = new Look(0.045F, 0.02F, 10, 20, 0xFFFFFF, 0xA8E6FF, 0.95F, 2, 0.0F, 0.9F, true, true, 0.1F, false);
	private static final Look FROST_TRAIL = new Look(0.10F, 0.4F, 18, 30, 0xD2EEFF, 0x86C0FF, 0.3F, 2, 0.0008F, 0.9F, true, false, 0.02F, false);
	private static final Look FROST_TRAIL_GLINT = new Look(0.05F, 0.02F, 14, 26, 0xFFFFFF, 0x9ADCFF, 1.0F, 1, 0.0F, 0.9F, true, true, 0.1F, false);
	private static final Look FROST_SNOW = new Look(0.03F, 0.025F, 25, 40, 0xFFFFFF, 0xDDEEFF, 0.9F, 2, -0.0015F, 0.96F, false, false, 0.05F, false);
	// fire: the whole cape ablaze (flames off all of it, bigger licks off the hem's tongues), a glow of heat, embers,
	// smoke; a trail of fire that turns to smoke
	private static final Look FIRE_FLAME = new Look(0.075F, 0.025F, 8, 14, 0xFFBE48, 0xE0300A, 0.9F, 1, 0.004F, 0.92F, true, false, 0.0F, true);
	private static final Look FIRE_LICK = new Look(0.1F, 0.03F, 8, 13, 0xFFC85A, 0xE83A0A, 0.9F, 1, 0.005F, 0.9F, true, false, 0.0F, true);
	private static final Look FIRE_HEAT = new Look(0.22F, 0.42F, 10, 16, 0xFF9A3A, 0xFF4A10, 0.22F, 3, 0.002F, 0.92F, true, false, 0.02F, false);
	private static final Look FIRE_EMBER = new Look(0.03F, 0.015F, 20, 40, 0xFFD060, 0xFF5010, 1.0F, 1, 0.0015F, 0.96F, true, true, 0.0F, false);
	private static final Look FIRE_SMOKE = new Look(0.10F, 0.40F, 20, 32, 0x2A2420, 0x141210, 0.28F, 4, 0.0015F, 0.94F, false, false, 0.02F, false);
	private static final Look FIRE_TRAIL = new Look(0.1F, 0.03F, 10, 16, 0xFFC050, 0xD8300A, 0.9F, 1, 0.003F, 0.9F, true, false, 0.0F, true);
	private static final Look FIRE_TRAIL_SMOKE = new Look(0.12F, 0.42F, 24, 34, 0x3A2E26, 0x121010, 0.22F, 6, 0.0015F, 0.93F, false, false, 0.02F, false);
	// storm: sparks and arcs crawling over the cape; sparks thrown off the lightning trail
	private static final Look STORM_SPARK = new Look(0.035F, 0.01F, 4, 9, 0xFFFFE0, 0xFFD23A, 1.0F, 0, -0.01F, 0.86F, true, false, 0.0F, false);
	private static final Look STORM_ARC = new Look(0.10F, 0.08F, 2, 4, 0xFFF6B0, 0xFFD84A, 1.0F, 0, 0.0F, 1.0F, true, false, 0.0F, false);
	private static final Look STORM_GLOW = new Look(0.08F, 0.25F, 6, 10, 0xFFF2A0, 0xFFC830, 0.35F, 1, 0.0F, 0.9F, true, false, 0.0F, false);
	// void: dark matter wisps (glowing violet and black), stars; stars twinkling along the trail of open space
	private static final Look VOID_WISP = new Look(0.10F, 0.38F, 26, 40, 0x8A3CFF, 0x1A0630, 0.5F, 4, 0.0006F, 0.93F, true, false, 0.03F, false);
	private static final Look VOID_DARK = new Look(0.12F, 0.45F, 24, 36, 0x14061F, 0x05010A, 0.35F, 4, 0.0006F, 0.93F, false, false, 0.03F, false);
	private static final Look VOID_STAR = new Look(0.05F, 0.02F, 16, 30, 0xFFFFFF, 0xC9A2FF, 1.0F, 2, 0.0F, 0.9F, true, true, 0.06F, false);
	private static final Look VOID_TRAIL_STAR = new Look(0.06F, 0.02F, 20, 40, 0xFFFFFF, 0xB88CFF, 1.0F, 2, 0.0F, 0.92F, true, true, 0.08F, false);

	private static final Map<Integer, Vec3> lastHem = new HashMap<>();
	private static float budget;

	private CapeFx() {
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.isPaused()) {
			if (level == null) {
				lastHem.clear();
				CapeTrails.clear();
			}
			return;
		}
		CapeTrails.tick();
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		budget = switch (mc.options.particles().get()) {
			case ALL -> 1.0F;
			case DECREASED -> 0.5F;
			case MINIMAL -> 0.16F;
		};
		Map<Integer, Vec3> seen = new HashMap<>();
		for (AbstractClientPlayer p : level.players()) {
			CapeType cape = CapeSlot.type(p);
			if (cape == null || !cape.theme.animated() || p.isSpectator() || p.isInvisible() || p.position().distanceToSqr(camera) > RANGE * RANGE) continue;
			Vec3 hem = hem(p);
			Vec3 prev = lastHem.get(p.getId());
			seen.put(p.getId(), hem);
			boolean firstPerson = p == mc.player && mc.options.getCameraType().isFirstPerson();
			// nothing off the cloth where the cape isn't drawn (an elytra on, the "Cape" skin option off); the trail stays
			boolean drawn = p.isModelPartShown(PlayerModelPart.CAPE) && !p.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER);
			if (drawn && !p.isFallFlying() && !firstPerson) shed(p, cape.theme, level.getRandom());
			boolean trailing = prev != null && trailing(p, prev, hem);
			if (CapeTrails.draws(cape.theme)) CapeTrails.record(p, cape.theme, hem, trailing);
			if (trailing) trail(p, cape.theme, prev, hem, level.getRandom());
		}
		lastHem.clear();
		lastHem.putAll(seen);
	}

	/** Speed (blocks a tick) the cape swings back by, and its angle from hanging straight down. */
	private static double lean(AbstractClientPlayer p) {
		Vec3 v = p.position().subtract(p.xo, p.yo, p.zo);
		double speed = Math.sqrt(v.x * v.x + v.z * v.z);
		return Math.toRadians(6.0 + Math.min(75.0, speed * 300.0));
	}

	private static Vec3 back(AbstractClientPlayer p) {
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		return new Vec3(Mth.sin(yaw), 0.0, -Mth.cos(yaw));
	}

	private static Vec3 right(AbstractClientPlayer p) {
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
	}

	private static double shoulder(AbstractClientPlayer p) {
		return p.isCrouching() ? 1.15 : 1.4;
	}

	/** A point on the cape: s from the top (0) to the hem (1), across from -1 to 1 of its width there (narrower at the collar). */
	private static Vec3 onCape(AbstractClientPlayer p, double s, double across) {
		double a = lean(p);
		Vec3 b = back(p);
		double len = s * CapeShapes.LENGTH;
		return p.position().add(b.scale(0.19 + len * Math.sin(a))).add(right(p).scale(across * 0.31 * CapeShapes.WIDTH * CapeShapes.width(s)))
				.add(0.0, shoulder(p) - len * Math.cos(a), 0.0);
	}

	/** The middle of the hem (where the trail comes from); a gliding player's feet. */
	private static Vec3 hem(AbstractClientPlayer p) {
		if (p.isFallFlying() || p.isSwimming()) return p.position().add(0.0, 0.25, 0.0);
		return onCape(p, 0.95, 0.0);
	}

	/** The cape's outward direction (away from the back, tipping up as it swings). */
	private static Vec3 normal(AbstractClientPlayer p) {
		double a = lean(p);
		return back(p).scale(Math.cos(a)).add(0.0, Math.sin(a), 0.0);
	}

	private static int count(RandomSource r, double rate) {
		rate *= budget;
		int n = (int) rate;
		return n + (r.nextDouble() < rate - n ? 1 : 0);
	}

	private static Vec3 jitter(RandomSource r, double amount) {
		return new Vec3((r.nextDouble() - 0.5) * amount, (r.nextDouble() - 0.5) * amount, (r.nextDouble() - 0.5) * amount);
	}

	private static void emit(SpriteSet sprites, Vec3 at, Vec3 v, Look look) {
		CapeParticle.spawn(sprites, at, v, SoftLayer.shaderPack() ? SHADER_LOOKS.getOrDefault(look, look) : look);
	}

	/**
	 * Under a shader pack (Photon) pale, faint particles are lit and graded toward grey, so the frost mist came out grey
	 * and brown: there it is a deeper ice blue and a little thicker.
	 */
	private static final Map<Look, Look> SHADER_LOOKS = Map.of(
			FROST_MIST, recolour(FROST_MIST, 0xA6D8FF, 0x5FA6FF, 0.3F),
			FROST_POUR, recolour(FROST_POUR, 0x9ED2FF, 0x5A9EFF, 0.26F),
			FROST_TRAIL, recolour(FROST_TRAIL, 0xA6D8FF, 0x5FA6FF, 0.36F));

	private static Look recolour(Look l, int rgb0, int rgb1, float alpha) {
		return new Look(l.size0(), l.size1(), l.life0(), l.life1(), rgb0, rgb1, alpha, l.fadeIn(), l.rise(), l.friction(), l.glow(), l.twinkle(), l.spin(),
				l.upright());
	}

	/** What comes off the cape itself every tick. */
	private static void shed(AbstractClientPlayer p, CapeTheme theme, RandomSource r) {
		Vec3 n = normal(p);
		switch (theme) {
			case FROST -> {
				// mist rolling off the cloth, sinking as it drifts away
				for (int i = count(r, 6.0); i > 0; i--) {
					Vec3 at = onCape(p, 0.08 + r.nextDouble() * 0.92, r.nextDouble() * 2 - 1).add(n.scale(0.06));
					emit(CapesClient.PUFF, at, n.scale(0.018).add(0, -0.004, 0).add(jitter(r, 0.012)), FROST_MIST);
				}
				// and pouring down off the icicles
				for (int i = count(r, 3.0); i > 0; i--) {
					Vec3 at = onCape(p, 0.85 + r.nextDouble() * 0.15, r.nextDouble() * 2 - 1).add(n.scale(0.03));
					emit(CapesClient.PUFF, at, new Vec3(0, -0.02, 0).add(n.scale(0.01)).add(jitter(r, 0.015)), FROST_POUR);
				}
				for (int i = count(r, 0.9); i > 0; i--) {
					emit(CapesClient.GLINT, onCape(p, r.nextDouble(), r.nextDouble() * 2 - 1).add(n.scale(0.05)), jitter(r, 0.01), FROST_GLINT);
				}
			}
			case FIRE -> {
				// flames off the whole cape, licks off the hem's tongues, a glow of heat round it
				for (int i = count(r, 4.5); i > 0; i--) {
					Vec3 at = onCape(p, 0.05 + r.nextDouble() * 0.95, r.nextDouble() * 2 - 1).add(n.scale(0.04));
					emit(CapesClient.FLAME, at, new Vec3(0, 0.035, 0).add(n.scale(0.015)).add(jitter(r, 0.012)), FIRE_FLAME);
				}
				for (int i = count(r, 2.0); i > 0; i--) {
					Vec3 at = onCape(p, 0.78 + r.nextDouble() * 0.22, r.nextDouble() * 2 - 1).add(n.scale(0.04));
					emit(CapesClient.FLAME, at, new Vec3(0, 0.03, 0).add(n.scale(0.02)).add(jitter(r, 0.015)), FIRE_LICK);
				}
				for (int i = count(r, 1.0); i > 0; i--) {
					emit(CapesClient.PUFF, onCape(p, 0.1 + r.nextDouble() * 0.9, r.nextDouble() * 2 - 1).add(n.scale(0.08)),
							new Vec3(0, 0.012, 0).add(n.scale(0.01)), FIRE_HEAT);
				}
				for (int i = count(r, 2.5); i > 0; i--) {
					emit(CapesClient.DOT, onCape(p, 0.1 + r.nextDouble() * 0.9, r.nextDouble() * 2 - 1).add(n.scale(0.04)),
							new Vec3(0, 0.035, 0).add(jitter(r, 0.05)), FIRE_EMBER);
				}
				for (int i = count(r, 1.2); i > 0; i--) {
					emit(CapesClient.PUFF, onCape(p, r.nextDouble() * 0.6, r.nextDouble() * 2 - 1).add(n.scale(0.08)).add(0, 0.15, 0),
							new Vec3(0, 0.03, 0).add(jitter(r, 0.01)), FIRE_SMOKE);
				}
			}
			case STORM -> {
				for (int i = count(r, 0.8); i > 0; i--) {
					emit(CapesClient.PUFF, onCape(p, r.nextDouble(), r.nextDouble() * 2 - 1).add(n.scale(0.05)), Vec3.ZERO, STORM_GLOW);
				}
				// a crackle now and then: a spray of sparks and an arc or two
				if (r.nextFloat() < 0.14F * Math.max(budget, 0.3F)) {
					Vec3 at = onCape(p, r.nextDouble(), r.nextDouble() * 2 - 1).add(n.scale(0.04));
					for (int i = 0; i < 6; i++) emit(CapesClient.DOT, at, n.scale(0.05).add(jitter(r, 0.25)), STORM_SPARK);
					for (int i = 1 + r.nextInt(2); i > 0; i--) emit(CapesClient.ARC, at.add(jitter(r, 0.25)), Vec3.ZERO, STORM_ARC);
				}
			}
			case VOID -> {
				for (int i = count(r, 2.0); i > 0; i--) {
					Vec3 at = onCape(p, 0.1 + r.nextDouble() * 0.9, r.nextDouble() * 2 - 1).add(n.scale(0.05));
					emit(CapesClient.PUFF, at, n.scale(0.01).add(jitter(r, 0.012)), VOID_WISP);
				}
				for (int i = count(r, 0.8); i > 0; i--) {
					emit(CapesClient.PUFF, onCape(p, 0.3 + r.nextDouble() * 0.7, r.nextDouble() * 2 - 1).add(n.scale(0.07)),
							n.scale(0.008).add(jitter(r, 0.01)), VOID_DARK);
				}
				for (int i = count(r, 0.8); i > 0; i--) {
					emit(CapesClient.GLINT, onCape(p, r.nextDouble(), r.nextDouble() * 2 - 1).add(n.scale(0.05)), jitter(r, 0.012), VOID_STAR);
				}
			}
			default -> {
			}
		}
	}

	/** How far the hem went since last tick (sideways; gliding, any way). */
	private static double moved(AbstractClientPlayer p, Vec3 from, Vec3 to) {
		Vec3 d = to.subtract(from);
		return Math.sqrt(d.x * d.x + d.z * d.z + (p.isFallFlying() ? d.y * d.y : 0.0));
	}

	/** Whether the cape leaves a trail this tick: running (sprinting), gliding, or going fast (not a teleport). */
	private static boolean trailing(AbstractClientPlayer p, Vec3 from, Vec3 to) {
		double moved = moved(p, from, to);
		return moved <= JUMP && moved >= 0.12 && (p.isSprinting() || p.isFallFlying() || moved >= 0.25);
	}

	/**
	 * The trail: particles left along the hem's path since last tick. Mist and fire are particles all the way; lightning
	 * and space are ribbons ({@link CapeTrails}), with only a few sparks or stars thrown off them here.
	 */
	private static void trail(AbstractClientPlayer p, CapeTheme theme, Vec3 from, Vec3 to, RandomSource r) {
		Vec3 d = to.subtract(from);
		double moved = moved(p, from, to);
		Vec3 side = right(p);
		int main = CapeTrails.draws(theme) ? 0 : Math.min(32, count(r, moved * 12.0));
		for (int i = 0; i < main; i++) {
			double k = (i + r.nextDouble()) / Math.max(1, main);
			Vec3 at = from.add(d.scale(k)).add(side.scale((r.nextDouble() - 0.5) * 0.4)).add(0, (r.nextDouble() - 0.5) * 0.15, 0);
			switch (theme) {
				case FROST -> emit(CapesClient.PUFF, at, jitter(r, 0.01), FROST_TRAIL);
				case FIRE -> emit(CapesClient.FLAME, at, new Vec3(0, 0.01, 0).add(jitter(r, 0.01)), FIRE_TRAIL);
				default -> {
				}
			}
		}
		int extra = Math.min(10, count(r, moved * (CapeTrails.draws(theme) ? 1.0 : 1.6)));
		for (int i = 0; i < extra; i++) {
			Vec3 at = from.add(d.scale(r.nextDouble())).add(side.scale((r.nextDouble() - 0.5) * 0.5)).add(0, (r.nextDouble() - 0.5) * 0.25, 0);
			switch (theme) {
				case FROST -> {
					emit(CapesClient.GLINT, at, jitter(r, 0.01), FROST_TRAIL_GLINT);
					if (r.nextBoolean()) emit(CapesClient.DOT, at, jitter(r, 0.02), FROST_SNOW);
				}
				case FIRE -> {
					emit(CapesClient.PUFF, at.add(0, 0.1, 0), new Vec3(0, 0.015, 0), FIRE_TRAIL_SMOKE);
					emit(CapesClient.DOT, at, new Vec3(0, 0.025, 0).add(jitter(r, 0.05)), FIRE_EMBER);
				}
				case STORM -> {
					emit(CapesClient.DOT, at, jitter(r, 0.2), STORM_SPARK);
					if (r.nextBoolean()) emit(CapesClient.DOT, at, jitter(r, 0.2), STORM_SPARK);
				}
				case VOID -> emit(CapesClient.GLINT, at, jitter(r, 0.01), VOID_TRAIL_STAR);
				default -> {
				}
			}
		}
	}

}
