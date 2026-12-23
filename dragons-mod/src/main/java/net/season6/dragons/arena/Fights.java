package net.season6.dragons.arena;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.block.FogGateBlock;

/** All running fights, keyed by the gate they were started from and by player. Not saved: a restart ends every fight. */
public final class Fights {
	static final Map<GlobalPos, Fight> BY_GATE = new HashMap<>();
	static final Map<UUID, Fight> BY_PLAYER = new HashMap<>();
	private static final Map<DragonKind, BitSet> SLOTS = new EnumMap<>(DragonKind.class);
	/** Last tick a player was told the gate is sealed (no chat spam while standing in it). */
	private static final Map<UUID, Long> TOLD = new HashMap<>();
	/** Logged in inside an arena with no fight there: sent out on the next tick ({@link #onJoin}). */
	private static final Set<UUID> SEND_OUT = new HashSet<>();

	public static Fight of(ServerPlayer p) {
		return BY_PLAYER.get(p.getUUID());
	}

	public static Iterable<Fight> all() {
		return new ArrayList<>(BY_GATE.values());
	}

	static int allocateSlot(DragonKind kind) {
		BitSet b = SLOTS.computeIfAbsent(kind, k -> new BitSet());
		int s = b.nextClearBit(0);
		b.set(s);
		return s;
	}

	static void freeSlot(DragonKind kind, int slot) {
		BitSet b = SLOTS.get(kind);
		if (b != null) b.clear(slot);
	}

	/** A player walked into a gate block. */
	public static void touchGate(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
		if (player.isSpectator()) return;
		DragonKind kind = ((FogGateBlock) state.getBlock()).kind;
		if (DragonKind.isArena(level)) {
			exitGate(player, state);
			return;
		}
		if (PlayerState.isDowned(player) || BY_PLAYER.containsKey(player.getUUID())) return;

		Gate gate = Gate.of(level, pos, state);
		GlobalPos key = GlobalPos.of(level.dimension(), gate.anchor);
		if (!enter(player, kind, key, gate.outside(), gate.outsideYaw())) pushOut(player, gate);
	}

	/** Joins (or starts) the fight of gate {@code key}. False if it is sealed or the arena is missing. */
	public static boolean enter(ServerPlayer player, DragonKind kind, GlobalPos key, Vec3 outside, float outsideYaw) {
		if (BY_PLAYER.containsKey(player.getUUID())) return false;
		Fight f = BY_GATE.get(key);
		if (f == null) {
			// the Ender Dragon Ascendant: only someone who has beaten the three elemental dragons can open its gate (anyone may follow)
			if (kind == DragonKind.ENDER && !player.isCreative() && !net.season6.dragons.pet.PetRewards.beatAll(player)) {
				tell(player, Component.translatable("dragons.gate.ender_unworthy"));
				return false;
			}
			f = Fight.create(player.level().getServer(), kind, key, outside, outsideYaw);
			if (f == null) {
				tell(player, Component.translatable("dragons.gate.no_arena"));
				return false;
			}
			BY_GATE.put(key, f);
		}
		if (f.state() != Fight.State.GATHERING) {
			if (f.canRejoin(player)) {
				// left the running fight (logged out, sent out): back in while it lasts
				f.rejoin(player);
				BY_PLAYER.put(player.getUUID(), f);
				return true;
			}
			// sealed while the battle goes on; after the kill or a wipe (until the arena closes) it's over
			tell(player, Component.translatable(f.state() == Fight.State.ACTIVE ? "dragons.gate.sealed" : "dragons.gate.over"));
			return false;
		}
		f.join(player);
		BY_PLAYER.put(player.getUUID(), f);
		return true;
	}

	/** The mist inside an arena: the way out once the dragon is dead. */
	private static void exitGate(ServerPlayer player, BlockState state) {
		Fight f = BY_PLAYER.get(player.getUUID());
		if (f == null) {
			sendBack(player);
			return;
		}
		if (f.state() == Fight.State.VICTORY) {
			f.leave(player);
			return;
		}
		tell(player, Component.translatable("dragons.gate.locked_in"));
		Direction out = state.getValue(FogGateBlock.FACING);
		player.setDeltaMovement(-out.getStepX() * 0.6, 0.2, -out.getStepZ() * 0.6);
		player.hurtMarked = true;
	}

	private static void tell(ServerPlayer p, Component msg) {
		long now = p.level().getGameTime();
		Long last = TOLD.get(p.getUUID());
		if (last != null && now - last < 40) return;
		TOLD.put(p.getUUID(), now);
		p.sendOverlayMessage(msg);
	}

	private static void pushOut(ServerPlayer p, Gate g) {
		p.setDeltaMovement(g.facing.getStepX() * 0.7, 0.25, g.facing.getStepZ() * 0.7);
		p.hurtMarked = true;
	}

	public static void tick(MinecraftServer server) {
		if (!SEND_OUT.isEmpty()) {
			for (UUID id : SEND_OUT) {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				if (p != null && DragonKind.isArena(p.level()) && !BY_PLAYER.containsKey(id)) sendBack(p);
			}
			SEND_OUT.clear();
		}
		for (Fight f : all()) {
			f.tick();
			if (f.state() == Fight.State.ENDED) remove(f);
		}
		if (server.getTickCount() % 10 == 0) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) buildRights(p);
		}
	}

	/**
	 * Survival players build in arenas since 1.5.0 (where: {@link ArenaRules}). Up to 1.4.0 arenas took their build
	 * right away like adventure mode; this gives it back to anyone still saved without it.
	 */
	private static void buildRights(ServerPlayer p) {
		if (p.gameMode.getGameModeForPlayer() != net.minecraft.world.level.GameType.SURVIVAL || p.getAbilities().mayBuild) return;
		p.getAbilities().mayBuild = true;
		p.onUpdateAbilities();
	}

	static void remove(Fight f) {
		BY_GATE.remove(f.gate());
		BY_PLAYER.values().removeIf(x -> x == f);
		freeSlot(f.kind(), f.slot());
	}

	static void forget(ServerPlayer p) {
		BY_PLAYER.remove(p.getUUID());
	}

	/** Lethal damage: in a fight the player is downed instead. Returns whether vanilla death may go ahead. */
	public static boolean allowDeath(ServerPlayer p) {
		Fight f = BY_PLAYER.get(p.getUUID());
		if (f == null || f.state() == Fight.State.ENDED) return true;
		f.down(p);
		return false;
	}

	public static void onJoin(ServerPlayer p) {
		p.setAttached(PlayerState.DOWNED, null);
		// Fabric's JOIN comes in the middle of PlayerList.placeNewPlayer, before vanilla adds the player to the level
		// they logged in to: teleporting them out right here left a stale copy of them in the overworld (up to 1.5.0;
		// their client stopped getting teleports once they went through a gate and out again). Out on the next tick.
		if (DragonKind.isArena(p.level()) && !BY_PLAYER.containsKey(p.getUUID())) SEND_OUT.add(p.getUUID());
		for (Fight f : BY_GATE.values())
			if (f.awaits(p.getUUID())) p.sendSystemMessage(Component.translatable("dragons.left.self", f.kind().bossName()).withStyle(net.minecraft.ChatFormatting.GOLD));
	}

	public static void onDisconnect(ServerPlayer p) {
		Fight f = BY_PLAYER.remove(p.getUUID());
		if (f != null) f.drop(p.getUUID());
		clearDowned(p);
	}

	/**
	 * Takes the downed state off (attachment, glow, slowness) when a player leaves a fight downed: wipe, logout, sent
	 * out. Glowing is a neutral effect, so {@link #restore} alone left wiped players glowing outside.
	 */
	static void clearDowned(ServerPlayer p) {
		boolean was = PlayerState.isDowned(p);
		p.setAttached(PlayerState.DOWNED, null);
		if (!was) return;
		p.removeEffect(MobEffects.GLOWING);
		p.removeEffect(MobEffects.SLOWNESS);
	}

	public static void shutdown() {
		for (Fight f : all()) f.end(true);
		BY_GATE.clear();
		BY_PLAYER.clear();
		SLOTS.clear();
	}

	/** Back to where the player entered (in front of the gate), healed, nothing lost. */
	public static void sendBack(ServerPlayer p) {
		PlayerState.Return r = p.getAttached(PlayerState.RETURN);
		MinecraftServer server = p.level().getServer();
		ServerLevel level = r == null ? null : server.getLevel(r.dim());
		clearDowned(p);
		p.setAttached(PlayerState.RETURN, null);
		restore(p);
		if (level == null) {
			p.teleport(TeleportTransition.createDefault(p, TeleportTransition.DO_NOTHING));
			return;
		}
		p.stopRiding();
		p.teleport(new TeleportTransition(level, r.pos(), Vec3.ZERO, r.yaw(), 0.0F, TeleportTransition.DO_NOTHING));
	}

	/** Full health, no fire / freezing / harmful effects. */
	static void restore(ServerPlayer p) {
		p.setHealth(p.getMaxHealth());
		p.clearFire();
		p.setTicksFrozen(0);
		p.fallDistance = 0;
		for (MobEffectInstance e : new ArrayList<>(p.getActiveEffects()))
			if (e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) p.removeEffect(e.getEffect());
	}

	/** A gate = the connected golden mist blocks around the touched one. */
	record Gate(BlockPos anchor, BlockPos min, BlockPos max, Direction facing) {
		static Gate of(ServerLevel level, BlockPos start, BlockState state) {
			Set<BlockPos> seen = new HashSet<>();
			ArrayDeque<BlockPos> todo = new ArrayDeque<>();
			todo.add(start);
			seen.add(start);
			int x0 = start.getX(), y0 = start.getY(), z0 = start.getZ(), x1 = x0, y1 = y0, z1 = z0;
			BlockPos anchor = start;
			while (!todo.isEmpty() && seen.size() < 96) {
				BlockPos p = todo.poll();
				x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
				x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
				if (p.getY() < anchor.getY() || p.getY() == anchor.getY() && (p.getX() < anchor.getX() || p.getX() == anchor.getX() && p.getZ() < anchor.getZ()))
					anchor = p;
				for (Direction d : Direction.values()) {
					BlockPos n = p.relative(d);
					if (!seen.contains(n) && level.getBlockState(n).is(state.getBlock())) {
						seen.add(n);
						todo.add(n);
					}
				}
			}
			return new Gate(anchor, new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1), state.getValue(FogGateBlock.FACING));
		}

		Vec3 outside() {
			double cx = (min.getX() + max.getX() + 1) / 2.0, cz = (min.getZ() + max.getZ() + 1) / 2.0;
			return new Vec3(cx + facing.getStepX() * 2.5, min.getY(), cz + facing.getStepZ() * 2.5);
		}

		float outsideYaw() {
			return facing.getOpposite().toYRot();
		}
	}

	private Fights() {}
}
