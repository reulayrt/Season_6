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
 * The dragon capes' particles, made on each client for every player it sees wearing one (the cape is synced): things
 * coming off the cape (icy mist, flames and embers, sparks and arcs, dark-matter wisps and stars), and a trail along
 * the path of the hem while the wearer runs, glides or rides fast, like a boost trail. Positions follow the cape as
 * vanilla swings it (back and up as you speed up). Trail particles stay where they are made, so the trail's length is
 * speed × their life. The particle setting thins them out (decreased 1/2, minimal 1/6).
 */
public final class CapeFx {
	private static final double RANGE = 72.0;
	/** Above this many blocks a tick it's a teleport, not a trail. */
	private static final double JUMP = 6.0;

	// frost: icy mist rolling off the cloth, glints, a trail of mist with glints and snow
	private static final Look FROST_MIST = new Look(0.10F, 0.42F, 22, 34, 0xD8F2FF, 0x9CCBFF, 0.36F, 4, 0.0012F, 0.93F, true, false, 0.02F);
	private static final Look FROST_GLINT = new Look(0.045F, 0.02F, 10, 20, 0xFFFFFF, 0xA8E6FF, 0.95F, 2, 0.0F, 0.9F, true, true, 0.1F);
	private static final Look FROST_TRAIL = new Look(0.10F, 0.36F, 18, 30, 0xE6F7FF, 0x8EC4FF, 0.42F, 2, 0.0008F, 0.9F, true, false, 0.02F);
	private static final Look FROST_TRAIL_GLINT = new Look(0.05F, 0.02F, 14, 26, 0xFFFFFF, 0x9ADCFF, 1.0F, 1, 0.0F, 0.9F, true, true, 0.1F);
	private static final Look FROST_SNOW = new Look(0.03F, 0.025F, 25, 40, 0xFFFFFF, 0xDDEEFF, 0.9F, 2, -0.0015F, 0.96F, false, false, 0.05F);
	// fire: flames licking up from the hem, embers, smoke; a trail of fire that turns to smoke
	private static final Look FIRE_FLAME = new Look(0.09F, 0.02F, 8, 14, 0xFFE27A, 0xFF4A12, 0.95F, 1, 0.004F, 0.92F, true, false, 0.05F);
	private static final Look FIRE_EMBER = new Look(0.03F, 0.015F, 20, 40, 0xFFD060, 0xFF5010, 1.0F, 1, 0.0015F, 0.96F, true, true, 0.0F);
	private static final Look FIRE_SMOKE = new Look(0.10F, 0.40F, 20, 32, 0x2A2420, 0x141210, 0.28F, 4, 0.0015F, 0.94F, false, false, 0.02F);
	private static final Look FIRE_TRAIL = new Look(0.13F, 0.03F, 10, 16, 0xFFE070, 0xFF3A0A, 0.9F, 1, 0.003F, 0.9F, true, false, 0.06F);
	private static final Look FIRE_TRAIL_SMOKE = new Look(0.12F, 0.42F, 24, 34, 0x3A2E26, 0x121010, 0.22F, 6, 0.0015F, 0.93F, false, false, 0.02F);
	// storm: sparks and arcs crawling over the cape, a yellow electric streak
	private static final Look STORM_SPARK = new Look(0.035F, 0.01F, 4, 9, 0xFFFFE0, 0xFFD23A, 1.0F, 0, -0.01F, 0.86F, true, false, 0.0F);
	private static final Look STORM_ARC = new Look(0.10F, 0.08F, 2, 4, 0xFFF6B0, 0xFFD84A, 1.0F, 0, 0.0F, 1.0F, true, false, 0.0F);
	private static final Look STORM_GLOW = new Look(0.08F, 0.25F, 6, 10, 0xFFF2A0, 0xFFC830, 0.35F, 1, 0.0F, 0.9F, true, false, 0.0F);
	private static final Look STORM_TRAIL = new Look(0.09F, 0.03F, 8, 14, 0xFFF8C8, 0xFFB800, 0.85F, 0, 0.0F, 0.9F, true, false, 0.0F);
	private static final Look STORM_TRAIL_ARC = new Look(0.13F, 0.10F, 3, 6, 0xFFFBD0, 0xFFD040, 1.0F, 0, 0.0F, 1.0F, true, false, 0.0F);
	// void: dark matter wisps (glowing violet and black), stars; a purple trail with stars
	private static final Look VOID_WISP = new Look(0.10F, 0.38F, 26, 40, 0x8A3CFF, 0x1A0630, 0.5F, 4, 0.0006F, 0.93F, true, false, 0.03F);
	private static final Look VOID_DARK = new Look(0.12F, 0.45F, 24, 36, 0x14061F, 0x05010A, 0.35F, 4, 0.0006F, 0.93F, false, false, 0.03F);
	private static final Look VOID_STAR = new Look(0.05F, 0.02F, 16, 30, 0xFFFFFF, 0xC9A2FF, 1.0F, 2, 0.0F, 0.9F, true, true, 0.06F);
	private static final Look VOID_TRAIL = new Look(0.12F, 0.40F, 20, 32, 0xB070FF, 0x2A0850, 0.5F, 2, 0.0004F, 0.9F, true, false, 0.03F);
	private static final Look VOID_TRAIL_DARK = new Look(0.13F, 0.42F, 22, 34, 0x1A0828, 0x050108, 0.32F, 3, 0.0004F, 0.9F, false, false, 0.03F);
	private static final Look VOID_TRAIL_STAR = new Look(0.06F, 0.02F, 20, 40, 0xFFFFFF, 0xB88CFF, 1.0F, 2, 0.0F, 0.92F, true, true, 0.08F);

	private static final Map<Integer, Vec3> lastHem = new HashMap<>();
	private static float budget;

	private CapeFx() {
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.isPaused()) {
			if (level == null) lastHem.clear();
			return;
		}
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
			if (prev != null) trail(p, cape.theme, prev, hem, level.getRandom());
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

	/** A point on the cape: s from the top (0) to the hem (1), across from -1 to 1. */
	private static Vec3 onCape(AbstractClientPlayer p, double s, double across) {
		double a = lean(p);
		Vec3 b = back(p);
		return p.position().add(b.scale(0.19 + s * Math.sin(a))).add(right(p).scale(across * 0.31)).add(0.0, shoulder(p) - s * Math.cos(a), 0.0);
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
		CapeParticle.spawn(sprites, at, v, look);
	}

	/** What comes off the cape itself every tick. */
	private static void shed(AbstractClientPlayer p, CapeTheme theme, RandomSource r) {
		Vec3 n = normal(p);
		switch (theme) {
			case FROST -> {
				for (int i = count(r, 2.5); i > 0; i--) {
					Vec3 at = onCape(p, 0.1 + r.nextDouble() * 0.9, r.nextDouble() * 2 - 1).add(n.scale(0.06));
					emit(CapesClient.PUFF, at, n.scale(0.012).add(0, 0.006, 0).add(jitter(r, 0.012)), FROST_MIST);
				}
				for (int i = count(r, 0.6); i > 0; i--) {
					emit(CapesClient.GLINT, onCape(p, r.nextDouble(), r.nextDouble() * 2 - 1).add(n.scale(0.05)), jitter(r, 0.01), FROST_GLINT);
				}
			}
			case FIRE -> {
				for (int i = count(r, 2.0); i > 0; i--) {
					Vec3 at = onCape(p, 0.6 + r.nextDouble() * 0.4, r.nextDouble() * 2 - 1).add(n.scale(0.04));
					emit(CapesClient.FLAME, at, new Vec3(0, 0.03, 0).add(jitter(r, 0.012)), FIRE_FLAME);
				}
				for (int i = count(r, 0.8); i > 0; i--) {
					emit(CapesClient.DOT, onCape(p, 0.3 + r.nextDouble() * 0.7, r.nextDouble() * 2 - 1).add(n.scale(0.04)),
							new Vec3(0, 0.03, 0).add(jitter(r, 0.04)), FIRE_EMBER);
				}
				for (int i = count(r, 0.5); i > 0; i--) {
					emit(CapesClient.PUFF, onCape(p, 0.7 + r.nextDouble() * 0.3, r.nextDouble() * 2 - 1).add(n.scale(0.06)),
							new Vec3(0, 0.02, 0).add(jitter(r, 0.01)), FIRE_SMOKE);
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

	/** The trail: particles left along the hem's path since last tick, while running (sprinting) or going fast. */
	private static void trail(AbstractClientPlayer p, CapeTheme theme, Vec3 from, Vec3 to, RandomSource r) {
		Vec3 d = to.subtract(from);
		double moved = Math.sqrt(d.x * d.x + d.z * d.z + (p.isFallFlying() ? d.y * d.y : 0.0));
		if (moved > JUMP || moved < 0.12 || !(p.isSprinting() || p.isFallFlying() || moved >= 0.25)) return;
		Vec3 side = right(p);
		int main = Math.min(32, count(r, moved * 12.0));
		for (int i = 0; i < main; i++) {
			double k = (i + r.nextDouble()) / Math.max(1, main);
			Vec3 at = from.add(d.scale(k)).add(side.scale((r.nextDouble() - 0.5) * 0.4)).add(0, (r.nextDouble() - 0.5) * 0.15, 0);
			switch (theme) {
				case FROST -> emit(CapesClient.PUFF, at, jitter(r, 0.01), FROST_TRAIL);
				case FIRE -> emit(CapesClient.FLAME, at, new Vec3(0, 0.01, 0).add(jitter(r, 0.01)), FIRE_TRAIL);
				case STORM -> emit(CapesClient.PUFF, at, jitter(r, 0.006), STORM_TRAIL);
				case VOID -> emit(CapesClient.PUFF, at, jitter(r, 0.008), VOID_TRAIL);
				default -> {
				}
			}
		}
		int extra = Math.min(10, count(r, moved * 1.6));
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
					emit(CapesClient.ARC, at, Vec3.ZERO, STORM_TRAIL_ARC);
					emit(CapesClient.DOT, at, jitter(r, 0.2), STORM_SPARK);
				}
				case VOID -> {
					emit(CapesClient.PUFF, at, jitter(r, 0.008), VOID_TRAIL_DARK);
					emit(CapesClient.GLINT, at, jitter(r, 0.01), VOID_TRAIL_STAR);
				}
				default -> {
				}
			}
		}
	}

}
