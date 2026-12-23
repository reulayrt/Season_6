package net.season6.dragons.arena;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.CapeRewards;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.pet.PetRewards;
import net.season6.dragons.boss.DragonBoss;
import net.season6.dragons.net.MusicPayload;

/**
 * One boss fight in one arena slot. GATHERING: the first player through the gate starts {@link #GATHER_TICKS}; others
 * may follow. ACTIVE: the gate is sealed, the dragon wakes scaled for the players inside (max {@link #MAX_SCALE}); a
 * lethal hit downs a player instead of killing them, a crouching teammate revives them; when everyone is down the
 * attempt fails and all are sent back in front of the gate, healed, nothing lost. VICTORY: every player inside gets the
 * dragon's egg and the "defeated" advancement; the mist is the way out, everyone is sent back after a minute.
 * <p>
 * A player who was there when the fog sealed and leaves (logs out, is sent out) may come back through the gate while
 * the fight is still ACTIVE ({@link #rejoin}); only those inside when the dragon falls get the egg and the credit.
 */
public class Fight {
	public static final int GATHER_TICKS = 15 * 20, REVIVE_TICKS = 3 * 20, VICTORY_TICKS = 60 * 20, WIPE_TICKS = 4 * 20;
	/** Players the dragon scales for (Logan, 1.7.0: up to 5; a bigger group, say 8-10, should have a real advantage). 12 up to 1.6.0. */
	public static final int MAX_SCALE = 5;
	public static final double REVIVE_RANGE = 2.2;

	public enum State { GATHERING, ACTIVE, WIPED, VICTORY, ENDED }

	/** Arena slots built, slot -> layout version (missing = must be built before the next fight). */
	private static final AttachmentType<Map<String, Integer>> BUILT = AttachmentRegistry.create(Dragons.id("built_arenas"),
			b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).initializer(Map::of));

	private final MinecraftServer server;
	private final DragonKind kind;
	private final ServerLevel arena;
	private final int slot;
	private final BlockPos origin;
	private final GlobalPos gate;
	private final Vec3 outside;
	private final float outsideYaw;
	private final Set<UUID> players = new LinkedHashSet<>();
	private final Set<UUID> downed = new LinkedHashSet<>();
	/** Everyone inside when the fog sealed: they may come back through the gate while the fight lasts. */
	private final Set<UUID> members = new LinkedHashSet<>();
	/** Members who left while downed: they come back downed (leaving isn't a free revive). */
	private final Set<UUID> leftDowned = new LinkedHashSet<>();
	/** Player names, for messages about players who have logged out. */
	private final Map<UUID, String> names = new HashMap<>();
	private final Map<UUID, Integer> revive = new HashMap<>();
	private State state = State.GATHERING;
	private int timer = GATHER_TICKS;
	private int scale = 1;
	private DragonBoss boss;
	private ServerBossEvent bar;

	private Fight(MinecraftServer server, DragonKind kind, ServerLevel arena, int slot, GlobalPos gate, Vec3 outside, float outsideYaw) {
		this.server = server;
		this.kind = kind;
		this.arena = arena;
		this.slot = slot;
		this.origin = kind.layout().origin(slot);
		this.gate = gate;
		this.outside = outside;
		this.outsideYaw = outsideYaw;
	}

	/** Builds (if needed) a free arena slot and puts the sleeping dragon in it. Null if the arena dimension is missing. */
	static Fight create(MinecraftServer server, DragonKind kind, GlobalPos gate, Vec3 outside, float outsideYaw) {
		ServerLevel arena = server.getLevel(kind.arena());
		if (arena == null) {
			Dragons.LOG.error("Dragons: arena dimension {} is missing", kind.arena().identifier());
			return null;
		}
		int slot = Fights.allocateSlot(kind);
		Fight f = new Fight(server, kind, arena, slot, gate, outside, outsideYaw);
		f.prepare();
		return f;
	}

	private void prepare() {
		ArenaLayout layout = kind.layout();
		forceChunks(true);
		Map<String, Integer> built = arena.getAttachedOrElse(BUILT, Map.of());
		String key = Integer.toString(slot);
		if (!Integer.valueOf(layout.version()).equals(built.get(key))) {
			long t = System.nanoTime();
			layout.build(arena, origin);
			Map<String, Integer> next = new HashMap<>(built);
			next.put(key, layout.version());
			arena.setAttached(BUILT, next);
			Dragons.LOG.info("Dragons: built {} arena slot {} at {} in {} ms", kind.id, slot, origin.toShortString(), (System.nanoTime() - t) / 1_000_000);
		}
		for (Entity e : arena.getEntitiesOfClass(Entity.class, layout.bounds(origin), e -> !(e instanceof Player))) e.discard();

		boss = kind.type().create(arena, EntitySpawnReason.EVENT);
		if (boss == null) return;
		Vec3 at = layout.bossSpawn(origin);
		boss.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		boss.bind(this);
		arena.addFreshEntity(boss);
		Dragons.LOG.info("Dragons: {} fight in slot {} from gate {}", kind.id, slot, gate);
	}

	private void forceChunks(boolean on) {
		int r = kind.layout().chunkRadius();
		int cx = origin.getX() >> 4, cz = origin.getZ() >> 4;
		for (int x = cx - r; x <= cx + r; x++)
			for (int z = cz - r; z <= cz + r; z++)
				arena.setChunkForced(x, z, on);
	}

	public DragonKind kind() { return kind; }
	public int slot() { return slot; }
	public GlobalPos gate() { return gate; }
	public State state() { return state; }
	public BlockPos origin() { return origin; }
	public ServerLevel arena() { return arena; }
	public int scale() { return scale; }
	public DragonBoss boss() { return boss; }

	/** Players still standing (targets for the dragon). */
	public List<ServerPlayer> standing() {
		List<ServerPlayer> out = new ArrayList<>();
		for (UUID id : players) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null && p.level() == arena && !downed.contains(id) && !p.isSpectator()) out.add(p);
		}
		return out;
	}

	public List<ServerPlayer> online() {
		List<ServerPlayer> out = new ArrayList<>();
		for (UUID id : players) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null) out.add(p);
		}
		return out;
	}

	void join(ServerPlayer p) {
		players.add(p.getUUID());
		names.put(p.getUUID(), p.getScoreboardName());
		if (p.getAttached(PlayerState.RETURN) == null)
			p.setAttached(PlayerState.RETURN, new PlayerState.Return(gate.dimension(), outside, outsideYaw));
		p.stopRiding();
		Vec3 at = kind.layout().entry(origin);
		p.teleport(new TeleportTransition(arena, at, Vec3.ZERO, kind.layout().entryYaw(), 0.0F, TeleportTransition.PLAY_PORTAL_SOUND));
		p.sendSystemMessage(Component.translatable("dragons.gate.entered", kind.bossName(), timer / 20).withStyle(ChatFormatting.GOLD));
		if (bar != null) bar.addPlayer(p);
	}

	/** Leaves through the mist (only before the seal or after a victory). */
	void leave(ServerPlayer p) {
		players.remove(p.getUUID());
		downed.remove(p.getUUID());
		Fights.forget(p);
		if (bar != null) bar.removePlayer(p);
		MusicPayload.stop(p);
		Fights.sendBack(p);
	}

	/** Gone (logged out or left the arena some other way). A member of a running fight may come back through the gate. */
	void drop(UUID id) {
		if (!players.remove(id)) return;
		boolean wasDown = downed.remove(id);
		revive.remove(id);
		if (state != State.ACTIVE || !members.contains(id)) return;
		if (wasDown) leftDowned.add(id);
		else leftDowned.remove(id);
		String name = names.getOrDefault(id, "?");
		Component msg = Component.translatable("dragons.left.other", name).withStyle(ChatFormatting.GRAY);
		for (ServerPlayer o : online()) o.sendSystemMessage(msg);
		Dragons.LOG.info("Dragons: {} left the {} fight in slot {} (may rejoin)", name, kind.id, slot);
	}

	/** May come back through the gate: was inside when the fog sealed, isn't inside now, and the dragon still fights. */
	boolean canRejoin(ServerPlayer p) {
		return state == State.ACTIVE && members.contains(p.getUUID()) && !players.contains(p.getUUID());
	}

	/** Back in through the gate during the fight: same entry, boss bar and music; downed again if they left downed. */
	void rejoin(ServerPlayer p) {
		players.add(p.getUUID());
		if (p.getAttached(PlayerState.RETURN) == null)
			p.setAttached(PlayerState.RETURN, new PlayerState.Return(gate.dimension(), outside, outsideYaw));
		p.stopRiding();
		Vec3 at = kind.layout().entry(origin);
		p.teleport(new TeleportTransition(arena, at, Vec3.ZERO, kind.layout().entryYaw(), 0.0F, TeleportTransition.PLAY_PORTAL_SOUND));
		if (bar != null) bar.addPlayer(p);
		MusicPayload.start(p, kind, boss == null ? 1 : Math.max(1, boss.phase()));
		p.sendSystemMessage(Component.translatable("dragons.gate.rejoined", kind.bossName()).withStyle(ChatFormatting.GOLD));
		Component msg = Component.translatable("dragons.rejoined.other", p.getDisplayName()).withStyle(ChatFormatting.GOLD);
		for (ServerPlayer o : online()) if (o != p) o.sendSystemMessage(msg);
		if (leftDowned.remove(p.getUUID())) down(p);
		Dragons.LOG.info("Dragons: {} rejoined the {} fight in slot {}", p.getScoreboardName(), kind.id, slot);
	}

	/** A member of this running fight, now outside: told the way back in. */
	boolean awaits(UUID id) {
		return state == State.ACTIVE && members.contains(id) && !players.contains(id);
	}

	void tick() {
		// players who left the arena (teleported, logged out) are out of the fight
		List<ServerPlayer> left = new ArrayList<>();
		for (UUID id : new ArrayList<>(players)) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p == null || p.level() != arena) {
				drop(id);
				Fights.BY_PLAYER.remove(id);
				if (p != null) {
					p.setAttached(PlayerState.RETURN, null);
					Fights.clearDowned(p);
					if (bar != null) bar.removePlayer(p);
					MusicPayload.stop(p);
					left.add(p);
				}
				continue;
			}
			if (p.getY() < origin.getY() - 12) {
				Vec3 at = kind.layout().entry(origin);
				p.teleport(new TeleportTransition(arena, at, Vec3.ZERO, kind.layout().entryYaw(), 0.0F, TeleportTransition.DO_NOTHING));
				p.fallDistance = 0;
			}
		}
		// the way back in, while someone is still fighting (the last one out ends the fight below)
		if (!players.isEmpty())
			for (ServerPlayer p : left)
				if (awaits(p.getUUID())) p.sendSystemMessage(Component.translatable("dragons.left.self", kind.bossName()).withStyle(ChatFormatting.GOLD));

		switch (state) {
			case GATHERING -> {
				if (players.isEmpty()) {
					end(false);
					return;
				}
				if (timer % 20 == 0 && timer > 0) {
					Component msg = Component.translatable("dragons.gate.sealing", timer / 20).withStyle(ChatFormatting.GOLD);
					for (ServerPlayer p : online()) p.sendOverlayMessage(msg);
				}
				if (--timer <= 0) seal();
			}
			case ACTIVE -> {
				if (boss == null || boss.isRemoved() && !boss.isDeadOrDying()) {
					Dragons.LOG.warn("Dragons: {} fight in slot {} lost its dragon", kind.id, slot);
					wipe();
					return;
				}
				if (boss.isDeadOrDying()) {
					victory();
					return;
				}
				if (players.isEmpty()) {
					end(false);
					return;
				}
				if (downed.containsAll(players)) {
					wipe();
					return;
				}
				tickRevives();
				bar.setProgress(Math.max(0.0F, boss.getHealth() / boss.getMaxHealth()));
			}
			case WIPED -> {
				if (--timer <= 0) {
					for (ServerPlayer p : online()) {
						Fights.forget(p);
						if (p.level() == arena) Fights.sendBack(p);
					}
					players.clear();
					end(false);
				}
			}
			case VICTORY -> {
				if (players.isEmpty() || --timer <= 0) {
					for (ServerPlayer p : online()) {
						Fights.forget(p);
						if (p.level() == arena) Fights.sendBack(p);
					}
					players.clear();
					end(false);
				}
			}
			case ENDED -> {}
		}
	}

	private void seal() {
		state = State.ACTIVE;
		scale = Math.max(1, Math.min(MAX_SCALE, players.size()));
		members.addAll(players);
		bar = new ServerBossEvent(UUID.randomUUID(), kind.fullName(), kind.barColor, BossEvent.BossBarOverlay.PROGRESS);
		for (ServerPlayer p : online()) {
			bar.addPlayer(p);
			title(p, kind.bossName().copy().withColor(kind.color), kind.epithet().copy().withStyle(ChatFormatting.GRAY), 10, 70, 20);
			MusicPayload.start(p, kind, 1);
		}
		if (boss != null) boss.wake(scale);
		Dragons.LOG.info("Dragons: {} fight sealed with {} player(s), scale {}", kind.id, players.size(), scale);
	}

	/** Called by the boss when it enters a new phase. */
	public void onPhase(int phase) {
		for (ServerPlayer p : online()) MusicPayload.start(p, kind, phase);
		if (bar != null && phase >= 2) bar.setDarkenScreen(true);
	}

	void down(ServerPlayer p) {
		if (!players.contains(p.getUUID()) || state != State.ACTIVE) {
			p.setHealth(1.0F);
			return;
		}
		downed.add(p.getUUID());
		revive.remove(p.getUUID());
		p.setHealth(1.0F);
		p.clearFire();
		p.setTicksFrozen(0);
		p.setSprinting(false);
		p.stopUsingItem();
		p.setAttached(PlayerState.DOWNED, true);
		p.addEffect(new MobEffectInstance(MobEffects.GLOWING, -1, 0, false, false));
		p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, -1, 1, false, false));
		title(p, Component.translatable("dragons.downed.title").withStyle(ChatFormatting.DARK_RED),
				Component.translatable("dragons.downed.subtitle").withStyle(ChatFormatting.GRAY), 5, 50, 15);
		Component msg = Component.translatable("dragons.downed.other", p.getDisplayName()).withStyle(ChatFormatting.RED);
		for (ServerPlayer o : online()) if (o != p) o.sendSystemMessage(msg);
		arena.playSound(null, p.blockPosition(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	private void tickRevives() {
		for (UUID id : new ArrayList<>(downed)) {
			ServerPlayer d = server.getPlayerList().getPlayer(id);
			if (d == null) continue;
			ServerPlayer helper = null;
			for (ServerPlayer p : standing()) {
				if (p.isShiftKeyDown() && p.distanceTo(d) <= REVIVE_RANGE) {
					helper = p;
					break;
				}
			}
			int t = helper == null ? Math.max(0, revive.getOrDefault(id, 0) - 2) : revive.getOrDefault(id, 0) + 1;
			if (t <= 0) {
				revive.remove(id);
				if (arena.getGameTime() % 20 == 0) d.sendOverlayMessage(Component.translatable("dragons.downed.waiting").withStyle(ChatFormatting.RED));
				continue;
			}
			revive.put(id, t);
			Component bar = progress(t);
			d.sendOverlayMessage(Component.translatable("dragons.revive.being", bar));
			if (helper != null) helper.sendOverlayMessage(Component.translatable("dragons.revive.helping", d.getDisplayName(), bar));
			if (t >= REVIVE_TICKS) revive(d);
		}
	}

	private static Component progress(int t) {
		int n = Math.min(10, t * 10 / REVIVE_TICKS);
		return Component.literal("|".repeat(n)).withStyle(ChatFormatting.GREEN).append(Component.literal("|".repeat(10 - n)).withStyle(ChatFormatting.DARK_GRAY));
	}

	private void revive(ServerPlayer p) {
		downed.remove(p.getUUID());
		revive.remove(p.getUUID());
		p.setAttached(PlayerState.DOWNED, null);
		p.removeEffect(MobEffects.GLOWING);
		p.removeEffect(MobEffects.SLOWNESS);
		p.setHealth(p.getMaxHealth() * 0.3F);
		p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 40, 4, false, false));
		p.sendOverlayMessage(Component.translatable("dragons.revive.done").withStyle(ChatFormatting.GREEN));
		arena.playSound(null, p.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.5F, 1.4F);
	}

	private void wipe() {
		state = State.WIPED;
		timer = WIPE_TICKS;
		for (ServerPlayer p : online()) {
			title(p, Component.translatable("dragons.wipe.title").withStyle(ChatFormatting.DARK_RED),
					Component.translatable("dragons.wipe.subtitle").withStyle(ChatFormatting.GRAY), 10, 60, 10);
			MusicPayload.stop(p);
		}
		if (bar != null) bar.removeAllPlayers();
		if (boss != null && !boss.isRemoved()) boss.discard();
		Dragons.LOG.info("Dragons: {} fight in slot {} failed", kind.id, slot);
	}

	private void victory() {
		state = State.VICTORY;
		timer = VICTORY_TICKS;
		if (bar != null) bar.removeAllPlayers();
		AdvancementHolder adv = server.getAdvancements().get(kind.defeatAdvancement());
		for (ServerPlayer p : online()) {
			if (downed.contains(p.getUUID())) revive(p);
			MusicPayload.stop(p);
			title(p, Component.translatable("dragons.victory.title").withStyle(ChatFormatting.GOLD),
					Component.translatable("dragons.victory.subtitle", kind.bossName()).withStyle(ChatFormatting.YELLOW), 10, 80, 30);
			if (adv != null) {
				AdvancementProgress pr = p.getAdvancements().getOrStartProgress(adv);
				for (String c : pr.getRemainingCriteria()) p.getAdvancements().award(adv, c);
			}
			// an egg each (a drake, or by luck the boss's legendary), plus the guaranteed legendary once every boss is beaten
			PetRewards.bossKill(p, kind);
			// and the boss's cape (capes mod)
			CapeRewards.bossKill(p, kind);
			arena.playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
		downed.clear();
		Dragons.LOG.info("Dragons: {} defeated in slot {} by {} player(s)", kind.id, slot, players.size());
	}

	/** Ends the fight: dragon removed, chunks released, the arena marked for a rebuild. With sendPlayers, everyone left inside goes back out. */
	public void end(boolean sendPlayers) {
		if (state == State.ENDED) return;
		state = State.ENDED;
		if (sendPlayers) {
			for (ServerPlayer p : online()) {
				Fights.forget(p);
				MusicPayload.stop(p);
				if (p.level() == arena) Fights.sendBack(p);
			}
			players.clear();
		}
		if (bar != null) bar.removeAllPlayers();
		if (boss != null && !boss.isRemoved()) boss.discard();
		forceChunks(false);
		Map<String, Integer> built = new HashMap<>(arena.getAttachedOrElse(BUILT, Map.of()));
		built.remove(Integer.toString(slot));
		arena.setAttached(BUILT, built);
	}

	static void title(ServerPlayer p, Component title, Component sub, int in, int stay, int out) {
		p.connection.send(new ClientboundSetTitlesAnimationPacket(in, stay, out));
		p.connection.send(new ClientboundSetSubtitleTextPacket(net.season6.dragons.Banner.mark(sub)));
		p.connection.send(new ClientboundSetTitleTextPacket(net.season6.dragons.Banner.mark(title)));
	}

	public static void init() {
		// loads the attachment type
	}
}
