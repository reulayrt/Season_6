package net.season6.angling;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.season6.angling.net.FightPayload;

/**
 * Running reel fights, one per player, server-authoritative. A special-rod bite that is one of the
 * rod's fish starts one (FishingHookMixin.retrieve); the hook stays out and its bite is frozen. Every
 * fresh right-click adds to the bar, the fish drains it (harder fish drain faster and thrash), and the
 * bar has to be full before the timer runs out. Server thread only.
 */
public final class Fights {
	/** Share of special-rod bites that are a rod fish (rest: books/junk/treasure, no fight); +5% per Lure of the Deep. */
	private static final float FISH_CHANCE = 0.80F;

	private static final Map<UUID, Fight> FIGHTS = new HashMap<>();

	static final class Fight {
		final ServerPlayer player;
		final FishingHook hook;
		final InteractionHand hand;
		final RodType rodType;
		final FishPicker.Pick pick;
		final float perClick;
		final float drainPerTick;
		final int ticksMax;
		float progress = 0.15F;
		int ticksLeft;
		int thrash;
		int lastClickTick = -1;

		Fight(ServerPlayer player, FishingHook hook, InteractionHand hand, RodType rodType, FishPicker.Pick pick, float perClick, float drainPerTick, int ticksMax) {
			this.player = player;
			this.hook = hook;
			this.hand = hand;
			this.rodType = rodType;
			this.pick = pick;
			this.perClick = perClick;
			this.drainPerTick = drainPerTick;
			this.ticksMax = ticksMax;
			this.ticksLeft = ticksMax;
		}

		ItemStack rod() {
			return player.getItemInHand(hand);
		}
	}

	/** A special-rod bite: start a fight if one of the rod's fish took it. False = let vanilla give the extras. */
	public static boolean tryStart(ServerPlayer player, FishingHook hook, ItemStack rod, RodType type, int hookLuck) {
		ServerLevel level = (ServerLevel) hook.level();
		RandomSource random = level.getRandom();
		int lure = AnglingEnchants.level(level, rod, AnglingEnchants.LURE_OF_THE_DEEP);
		if (random.nextFloat() >= FISH_CHANCE + 0.05F * lure) return false;
		FishPicker.Pick pick = FishPicker.pick(level, hook, rod, type, hookLuck);
		if (pick == null) return false; // nothing for this rod lives here: extras only
		InteractionHand hand = player.getMainHandItem() == rod ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
		FishDef.Difficulty d = pick.def().difficulty();
		int reel = AnglingEnchants.level(level, rod, AnglingEnchants.STRONG_REEL);
		int steady = AnglingEnchants.level(level, rod, AnglingEnchants.STEADY_LINE);
		float perClick = (1.0F / Math.max(1, d.clicks())) * (1.0F + 0.2F * reel);
		float drain = d.drain() * Math.max(0.2F, 1.0F - 0.15F * steady) / 20.0F;
		int ticks = Math.round((d.seconds() + 1.5F * steady) * 20.0F);
		Fight fight = new Fight(player, hook, hand, type, pick, perClick, drain, ticks);
		FIGHTS.put(player.getUUID(), fight);
		level.playSound(null, hook.getX(), hook.getY(), hook.getZ(), SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 1.0F, 0.6F);
		player.sendOverlayMessage(Component.translatable("angling.fight.hooked", pick.name()).withStyle(ChatFormatting.AQUA));
		sync(fight, FightPayload.FIGHTING);
		return true;
	}

	public static boolean isFighting(net.minecraft.world.entity.player.Player player) {
		return FIGHTS.containsKey(player.getUUID());
	}

	public static boolean isFighting(FishingHook hook) {
		if (FIGHTS.isEmpty()) return false;
		for (Fight f : FIGHTS.values()) if (f.hook == hook) return true;
		return false;
	}

	/** One fresh right-click from the client (at most one counted per tick). */
	public static void click(ServerPlayer player) {
		Fight f = FIGHTS.get(player.getUUID());
		if (f == null) return;
		int now = player.level().getServer().getTickCount();
		if (now == f.lastClickTick) return;
		f.lastClickTick = now;
		f.progress = Math.min(1.0F, f.progress + f.perClick);
		ServerLevel level = (ServerLevel) f.hook.level();
		level.playSound(null, f.hook.getX(), f.hook.getY(), f.hook.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.NEUTRAL, 0.35F, 1.2F + f.progress * 0.6F);
		level.sendParticles(f.rodType.lava ? ParticleTypes.LAVA : ParticleTypes.SPLASH, f.hook.getX(), f.hook.getY() + 0.1, f.hook.getZ(), 6, 0.2, 0.0, 0.2, 0.1);
	}

	public static void tick(MinecraftServer server) {
		if (FIGHTS.isEmpty()) return;
		Iterator<Fight> it = FIGHTS.values().iterator();
		while (it.hasNext()) {
			Fight f = it.next();
			if (!valid(f)) {
				it.remove();
				sync(f, FightPayload.CANCELLED);
				continue;
			}
			// Full bar (from a click since last tick) wins before this tick's drain can pull it under 100%.
			if (f.progress >= 1.0F) {
				it.remove();
				win(f);
				continue;
			}
			RandomSource random = f.player.getRandom();
			int stars = f.pick.def().difficulty().stars();
			// The fish thrashes now and then (harder fish more often): the bar drains 3x for half a second.
			if (f.thrash > 0) f.thrash--;
			else if (random.nextFloat() < 0.008F * stars) f.thrash = 10;
			f.progress = Math.max(0.0F, f.progress - f.drainPerTick * (f.thrash > 0 ? 3.0F : 1.0F));
			f.ticksLeft--;
			effects(f, random);
			if (f.ticksLeft <= 0) {
				it.remove();
				lose(f);
			} else {
				sync(f, FightPayload.FIGHTING);
			}
		}
	}

	public static void drop(ServerPlayer player) {
		FIGHTS.remove(player.getUUID());
	}

	// ------------------------------------------------------------------

	private static boolean valid(Fight f) {
		return f.player.isAlive() && !f.player.isRemoved() && !f.hook.isRemoved() && f.player.fishing == f.hook
				&& f.rod().getItem() instanceof AnglingRodItem && f.player.distanceToSqr(f.hook) < 48 * 48;
	}

	private static void effects(Fight f, RandomSource random) {
		ServerLevel level = (ServerLevel) f.hook.level();
		if (f.thrash > 0 || random.nextInt(3) == 0) {
			level.sendParticles(f.rodType.lava ? ParticleTypes.FLAME : ParticleTypes.FISHING, f.hook.getX(), f.hook.getY(), f.hook.getZ(),
					f.thrash > 0 ? 4 : 1, 0.3, 0.05, 0.3, 0.05);
		}
		if (f.thrash == 10) {
			level.playSound(null, f.hook.getX(), f.hook.getY(), f.hook.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 0.6F, 0.8F + random.nextFloat() * 0.4F);
		}
		// The bobber jerks around while the fish fights.
		float jerk = f.thrash > 0 ? 0.12F : 0.04F;
		f.hook.setDeltaMovement(f.hook.getDeltaMovement().add((random.nextFloat() - 0.5F) * jerk, -0.02F * (f.thrash > 0 ? 1 : 0), (random.nextFloat() - 0.5F) * jerk));
	}

	private static void win(Fight f) {
		ServerLevel level = (ServerLevel) f.hook.level();
		Rewards.deliver(level, f.player, f.hook, f.rod(), f.pick, f.rodType);
		f.rod().hurtAndBreak(f.pick.def().live() ? 2 : 1, f.player, f.hand);
		level.playSound(null, f.player.getX(), f.player.getY(), f.player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.4F, 1.6F);
		f.player.sendOverlayMessage(Component.translatable("angling.fight.caught", f.pick.name()).withStyle(ChatFormatting.GREEN));
		f.hook.discard();
		sync(f, FightPayload.CAUGHT);
	}

	private static void lose(Fight f) {
		ServerLevel level = (ServerLevel) f.hook.level();
		level.playSound(null, f.hook.getX(), f.hook.getY(), f.hook.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 1.0F, 0.6F);
		f.rod().hurtAndBreak(3, f.player, f.hand);
		f.player.sendOverlayMessage(Component.translatable("angling.fight.escaped", f.pick.name()).withStyle(ChatFormatting.RED));
		f.hook.discard();
		sync(f, FightPayload.ESCAPED);
	}

	private static void sync(Fight f, int state) {
		if (!ServerPlayNetworking.canSend(f.player, FightPayload.TYPE)) return;
		ServerPlayNetworking.send(f.player, new FightPayload(state, f.pick.name(), f.pick.def().difficulty().stars(),
				Mth.clamp(f.progress, 0.0F, 1.0F), Math.max(0, f.ticksLeft), f.ticksMax));
	}

	private Fights() {}
}
