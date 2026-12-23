package net.season6.dragons;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.season6.dragons.arena.Fight;
import net.season6.dragons.arena.Fights;
import net.season6.dragons.arena.PlayerState;
import net.season6.dragons.block.DragonFireBlock;
import net.season6.dragons.block.FogGateBlock;
import net.season6.dragons.boss.DragonBoss;
import net.season6.dragons.boss.Ender;
import net.season6.dragons.boss.Glacius;
import net.season6.dragons.boss.Mythrax;
import net.season6.dragons.boss.Vorgrath;
import net.season6.dragons.net.BoltPayload;
import net.season6.dragons.net.FireRingPayload;
import net.season6.dragons.net.OrbPayload;
import net.season6.dragons.net.ChannelPayload;
import net.season6.dragons.net.ShotPayload;
import net.season6.dragons.net.VoidPayload;
import net.season6.dragons.pet.PetKind;
import net.season6.dragons.pet.Pets;
import net.season6.dragons.net.MusicPayload;
import net.season6.dragons.world.EnderGate;
import net.season6.dragons.world.LairMaps;
import net.season6.dragons.world.LairRegistry;

/**
 * Dragon boss fights. Each dragon has a lair in the world (a ruin with a golden mist gate, {@code dragons:<id>_lair})
 * found with a map a Master librarian sometimes sells (15%, 999 emeralds as 56 + 55 emerald blocks: a cost slot holds at most one stack); the mist
 * takes the group into the dragon's arena in its own dimension. See {@link Fight} for the fight rules.
 */
public class Dragons implements ModInitializer {
	public static final String MOD_ID = "dragons";
	public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

	/** Added to a librarian's offers when it reaches Master: {@code amount} is binomial(1, 0.15). */
	public static final ResourceKey<TradeSet> LIBRARIAN_DRAGON_MAPS = ResourceKey.create(Registries.TRADE_SET, id("librarian_dragon_maps"));

	public static EntityType<Glacius> GLACIUS;
	public static EntityType<Vorgrath> VORGRATH;
	public static EntityType<Mythrax> MYTHRAX;
	public static EntityType<Ender> ENDER;
	public static EntityType<net.season6.dragons.boss.VoidCrystal> VOID_CRYSTAL;

	/**
	 * Vorgrath's fire. {@code dragon_fire} is in {@code #minecraft:is_fire}; Fire Resistance halves it ({@code arena.ArenaFire}).
	 * {@code dragon_fire_resisted} (not fire) was the halved share up to 1.5.0; no longer dealt, kept registered.
	 */
	public static final ResourceKey<DamageType> DRAGON_FIRE = ResourceKey.create(Registries.DAMAGE_TYPE, id("dragon_fire")),
			DRAGON_FIRE_RESISTED = ResourceKey.create(Registries.DAMAGE_TYPE, id("dragon_fire_resisted"));
	/** Mythrax's lightning (breath, strikes, arcs, orbs): armor and Protection count, nothing else special. */
	public static final ResourceKey<DamageType> DRAGON_LIGHTNING = ResourceKey.create(Registries.DAMAGE_TYPE, id("dragon_lightning"));
	/** 1.17.0, the Ender Dragon Ascendant: its breath, stars, singularities, the void tears. Armor counts, nothing resists it. */
	public static final ResourceKey<DamageType> DRAGON_VOID = ResourceKey.create(Registries.DAMAGE_TYPE, id("dragon_void"));

	public static SoundEvent GLACIUS_ROAR, GLACIUS_ROAR_DEEP, GLACIUS_ROAR_ICE, GLACIUS_GROWL, GLACIUS_HURT, GLACIUS_DEATH,
			GLACIUS_BREATH_CHARGE, GLACIUS_BREATH, GLACIUS_IMPACT, GLACIUS_WINGS, GLACIUS_SHATTER, GLACIUS_NOVA_CHARGE,
			GLACIUS_NOVA, GLACIUS_STEP, GLACIUS_BITE, GLACIUS_HISS, GLACIUS_BLIZZARD, GLACIUS_CRYSTAL;
	public static SoundEvent VORGRATH_ROAR, VORGRATH_ROAR_DEEP, VORGRATH_GROWL, VORGRATH_HURT, VORGRATH_DEATH, VORGRATH_BREATH_CHARGE,
			VORGRATH_BREATH, VORGRATH_IMPACT, VORGRATH_WINGS, VORGRATH_ERUPT, VORGRATH_BOMB, VORGRATH_STEP, VORGRATH_BITE, VORGRATH_IGNITE,
			VORGRATH_LAVA;
	public static SoundEvent MYTHRAX_ROAR, MYTHRAX_ROAR_DEEP, MYTHRAX_GROWL, MYTHRAX_HURT, MYTHRAX_DEATH, MYTHRAX_CHARGE, MYTHRAX_CRACKLE,
			MYTHRAX_BLAST, MYTHRAX_ZAP, MYTHRAX_STRIKE, MYTHRAX_THUNDER, MYTHRAX_IMPACT, MYTHRAX_WINGS, MYTHRAX_STEP, MYTHRAX_BITE, MYTHRAX_DASH,
			MYTHRAX_BLINK, MYTHRAX_HUM, MYTHRAX_ORB, MYTHRAX_MELT, MYTHRAX_RIFF_KICK, MYTHRAX_RIFF_SNARE, MYTHRAX_RIFF_CRASH;
	public static SoundEvent ENDER_ROAR, ENDER_ROAR_DEEP, ENDER_GROWL, ENDER_HURT, ENDER_DEATH, ENDER_WINGS, ENDER_STEP, ENDER_BITE, ENDER_IMPACT,
			ENDER_CHARGE, ENDER_BLAST, ENDER_BREATH, ENDER_RIFT, ENDER_SINGULARITY, ENDER_HUM, ENDER_COLLAPSE, ENDER_STAR, ENDER_CHIME, ENDER_TEAR,
			ENDER_DRONE, ENDER_SWELL, ENDER_PORTAL_OPEN, ENDER_PORTAL_ZOOM, ENDER_PORTAL_CLOSE, ENDER_GUST_WARN, ENDER_GUST, ENDER_SKY_TEAR;

	/**
	 * Frost effects (client particles in {@code client.FrostParticles}): breath / burst puffs, ice splinters, sparkles,
	 * cold ground mist, glowing telegraph marks on the ground (cyan; locked = white, bigger).
	 */
	public static final SimpleParticleType FROST_BLAST = particle("frost_blast"), ICE_SHARD = particle("ice_shard"),
			FROST_GLINT = particle("frost_glint"), FROST_MIST = particle("frost_mist"),
			FROST_MARK = particle("frost_mark"), FROST_MARK_LOCKED = particle("frost_mark_locked"),
			/** 1.7.0: the long winter's driven snow (Glacius' phase change), steered by {@code client.WinterFx}. */
			STORM_FLAKE = particle("storm_flake");

	/**
	 * Fire effects (client particles in {@code client.FireParticles}): flame tongues, low ground flames, sparks, dark
	 * smoke, magma lumps, telegraph marks (orange; locked = white-gold).
	 */
	public static final SimpleParticleType FIRE_BLAST = particle("fire_blast"), FIRE_WALL = particle("fire_wall"),
			EMBER = particle("ember"), CINDER = particle("cinder"), MAGMA_CHUNK = particle("magma_chunk"),
			FIRE_MARK = particle("fire_mark"), FIRE_MARK_LOCKED = particle("fire_mark_locked");
	/**
	 * Defined fire: {@code flame} an upright tongue of flame (ground fire, rings, her body), {@code big_flame} the same
	 * twice the size, {@code fireball} a glowing ball of fire (bombs, meteors), {@code fire_column} an emitter that
	 * builds a pillar of flame on the client from one packet.
	 */
	public static final SimpleParticleType FLAME = particle("flame"), BIG_FLAME = particle("big_flame"), FIREBALL = particle("fireball"),
			FIRE_COLUMN = particle("fire_column");

	/**
	 * Lightning effects (client particles in {@code client.StormParticles}): sparks that jump and die in a flash, a
	 * soft yellow glow (bursts, charged players), telegraph marks on the ground (yellow; locked = white).
	 */
	public static final SimpleParticleType SPARK = particle("spark"), ARC_GLOW = particle("arc_glow"),
			STORM_MARK = particle("storm_mark"), STORM_MARK_LOCKED = particle("storm_mark_locked");

	/**
	 * 1.17.0, void effects (client particles in {@code client.VoidParticles}): a soft puff of darkness with violet edges, a
	 * twinkling star, a drifting mote of violet light (also the void arena's ambient particle), telegraph marks on the ground
	 * (violet; locked = white).
	 */
	public static final SimpleParticleType VOID_PUFF = particle("void_puff"), VOID_STAR = particle("void_star"), VOID_MOTE = particle("void_mote"),
			VOID_MARK = particle("void_mark"), VOID_MARK_LOCKED = particle("void_mark_locked");

	/** Dragon fire on the ground (see {@link DragonFireBlock}). */
	public static Block FIRE_BLOCK;

	private static SimpleParticleType particle(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, id(name), FabricParticleTypes.simple(true));
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		PlayerState.init();
		Fight.init();

		for (DragonKind kind : DragonKind.values()) registerGate(kind);
		ResourceKey<Block> fireKey = ResourceKey.create(Registries.BLOCK, id("dragon_fire"));
		FIRE_BLOCK = Registry.register(BuiltInRegistries.BLOCK, fireKey, new DragonFireBlock(BlockBehaviour.Properties.of()
				.setId(fireKey).noCollision().noOcclusion().replaceable().instabreak().noLootTable().lightLevel(s -> 15)
				.sound(SoundType.WOOL).pushReaction(PushReaction.DESTROY).isValidSpawn((s, l, p, t) -> false)
				.isRedstoneConductor((s, l, p) -> false).isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));

		ResourceKey<EntityType<?>> glaciusKey = ResourceKey.create(Registries.ENTITY_TYPE, id("glacius"));
		GLACIUS = Registry.register(BuiltInRegistries.ENTITY_TYPE, glaciusKey,
				FabricEntityType.Builder.createMob(Glacius::new, MobCategory.MONSTER, mob -> mob.defaultAttributes(DragonBoss::bossAttributes))
						.sized(4.0F, 4.5F).eyeHeight(4.0F).clientTrackingRange(16).updateInterval(1).build(glaciusKey));
		DragonKind.GLACIUS.type = GLACIUS;
		registerSpawnEgg(DragonKind.GLACIUS, GLACIUS);

		ResourceKey<EntityType<?>> vorgrathKey = ResourceKey.create(Registries.ENTITY_TYPE, id("vorgrath"));
		VORGRATH = Registry.register(BuiltInRegistries.ENTITY_TYPE, vorgrathKey,
				FabricEntityType.Builder.createMob(Vorgrath::new, MobCategory.MONSTER, mob -> mob.defaultAttributes(DragonBoss::bossAttributes))
						.sized(4.2F, 4.5F).eyeHeight(4.0F).fireImmune().clientTrackingRange(16).updateInterval(1).build(vorgrathKey));
		DragonKind.VORGRATH.type = VORGRATH;
		registerSpawnEgg(DragonKind.VORGRATH, VORGRATH);

		ResourceKey<EntityType<?>> mythraxKey = ResourceKey.create(Registries.ENTITY_TYPE, id("mythrax"));
		MYTHRAX = Registry.register(BuiltInRegistries.ENTITY_TYPE, mythraxKey,
				FabricEntityType.Builder.createMob(Mythrax::new, MobCategory.MONSTER, mob -> mob.defaultAttributes(Mythrax::attributes))
						.sized(3.8F, 4.2F).eyeHeight(3.8F).clientTrackingRange(16).updateInterval(1).build(mythraxKey));
		DragonKind.MYTHRAX.type = MYTHRAX;
		registerSpawnEgg(DragonKind.MYTHRAX, MYTHRAX);

		ResourceKey<EntityType<?>> enderKey = ResourceKey.create(Registries.ENTITY_TYPE, id("ender"));
		ENDER = Registry.register(BuiltInRegistries.ENTITY_TYPE, enderKey,
				FabricEntityType.Builder.createMob(Ender::new, MobCategory.MONSTER, mob -> mob.defaultAttributes(Ender::attributes))
						.sized(4.4F, 5.0F).eyeHeight(4.4F).clientTrackingRange(16).updateInterval(1).build(enderKey));
		DragonKind.ENDER.type = ENDER;
		registerSpawnEgg(DragonKind.ENDER, ENDER);

		ResourceKey<EntityType<?>> crystalKey = ResourceKey.create(Registries.ENTITY_TYPE, id("void_crystal"));
		VOID_CRYSTAL = Registry.register(BuiltInRegistries.ENTITY_TYPE, crystalKey,
				EntityType.Builder.<net.season6.dragons.boss.VoidCrystal>of(net.season6.dragons.boss.VoidCrystal::new, MobCategory.MISC)
						.sized(2.0F, 2.0F).fireImmune().noSummon().clientTrackingRange(16).updateInterval(Integer.MAX_VALUE).build(crystalKey));

		GLACIUS_ROAR = sound("entity.glacius.roar");
		GLACIUS_ROAR_DEEP = sound("entity.glacius.roar_deep");
		GLACIUS_ROAR_ICE = sound("entity.glacius.roar_ice");
		GLACIUS_GROWL = sound("entity.glacius.growl");
		GLACIUS_HURT = sound("entity.glacius.hurt");
		GLACIUS_DEATH = sound("entity.glacius.death");
		GLACIUS_BREATH_CHARGE = sound("entity.glacius.breath_charge");
		GLACIUS_BREATH = sound("entity.glacius.breath");
		GLACIUS_IMPACT = sound("entity.glacius.impact");
		GLACIUS_WINGS = sound("entity.glacius.wings");
		GLACIUS_SHATTER = sound("entity.glacius.shatter");
		GLACIUS_NOVA_CHARGE = sound("entity.glacius.nova_charge");
		GLACIUS_NOVA = sound("entity.glacius.nova");
		GLACIUS_STEP = sound("entity.glacius.step");
		GLACIUS_BITE = sound("entity.glacius.bite");
		GLACIUS_HISS = sound("entity.glacius.breath_hiss");
		GLACIUS_BLIZZARD = sound("entity.glacius.blizzard");
		GLACIUS_CRYSTAL = sound("entity.glacius.crystal");

		VORGRATH_ROAR = sound("entity.vorgrath.roar");
		VORGRATH_ROAR_DEEP = sound("entity.vorgrath.roar_deep");
		VORGRATH_GROWL = sound("entity.vorgrath.growl");
		VORGRATH_HURT = sound("entity.vorgrath.hurt");
		VORGRATH_DEATH = sound("entity.vorgrath.death");
		VORGRATH_BREATH_CHARGE = sound("entity.vorgrath.breath_charge");
		VORGRATH_BREATH = sound("entity.vorgrath.breath");
		VORGRATH_IMPACT = sound("entity.vorgrath.impact");
		VORGRATH_WINGS = sound("entity.vorgrath.wings");
		VORGRATH_ERUPT = sound("entity.vorgrath.erupt");
		VORGRATH_BOMB = sound("entity.vorgrath.bomb");
		VORGRATH_STEP = sound("entity.vorgrath.step");
		VORGRATH_BITE = sound("entity.vorgrath.bite");
		VORGRATH_IGNITE = sound("entity.vorgrath.ignite");
		VORGRATH_LAVA = sound("entity.vorgrath.lava");

		MYTHRAX_ROAR = sound("entity.mythrax.roar");
		MYTHRAX_ROAR_DEEP = sound("entity.mythrax.roar_deep");
		MYTHRAX_GROWL = sound("entity.mythrax.growl");
		MYTHRAX_HURT = sound("entity.mythrax.hurt");
		MYTHRAX_DEATH = sound("entity.mythrax.death");
		MYTHRAX_CHARGE = sound("entity.mythrax.charge");
		MYTHRAX_CRACKLE = sound("entity.mythrax.crackle");
		MYTHRAX_BLAST = sound("entity.mythrax.blast");
		MYTHRAX_ZAP = sound("entity.mythrax.zap");
		MYTHRAX_STRIKE = sound("entity.mythrax.strike");
		MYTHRAX_THUNDER = sound("entity.mythrax.thunder");
		MYTHRAX_IMPACT = sound("entity.mythrax.impact");
		MYTHRAX_WINGS = sound("entity.mythrax.wings");
		MYTHRAX_STEP = sound("entity.mythrax.step");
		MYTHRAX_BITE = sound("entity.mythrax.bite");
		MYTHRAX_DASH = sound("entity.mythrax.dash");
		MYTHRAX_BLINK = sound("entity.mythrax.blink");
		MYTHRAX_HUM = sound("entity.mythrax.hum");
		MYTHRAX_RIFF_KICK = sound("entity.mythrax.riff_kick");
		MYTHRAX_RIFF_SNARE = sound("entity.mythrax.riff_snare");
		MYTHRAX_RIFF_CRASH = sound("entity.mythrax.riff_crash");
		MYTHRAX_ORB = sound("entity.mythrax.orb");
		MYTHRAX_MELT = sound("entity.mythrax.melt");

		ENDER_ROAR = sound("entity.ender.roar");
		ENDER_ROAR_DEEP = sound("entity.ender.roar_deep");
		ENDER_GROWL = sound("entity.ender.growl");
		ENDER_HURT = sound("entity.ender.hurt");
		ENDER_DEATH = sound("entity.ender.death");
		ENDER_WINGS = sound("entity.ender.wings");
		ENDER_STEP = sound("entity.ender.step");
		ENDER_BITE = sound("entity.ender.bite");
		ENDER_IMPACT = sound("entity.ender.impact");
		ENDER_CHARGE = sound("entity.ender.charge");
		ENDER_BLAST = sound("entity.ender.blast");
		ENDER_BREATH = sound("entity.ender.breath");
		ENDER_RIFT = sound("entity.ender.rift");
		ENDER_SINGULARITY = sound("entity.ender.singularity");
		ENDER_HUM = sound("entity.ender.hum");
		ENDER_COLLAPSE = sound("entity.ender.collapse");
		ENDER_STAR = sound("entity.ender.star");
		ENDER_CHIME = sound("entity.ender.chime");
		ENDER_TEAR = sound("entity.ender.tear");
		ENDER_DRONE = sound("entity.ender.drone");
		ENDER_SWELL = sound("entity.ender.swell");
		ENDER_PORTAL_OPEN = sound("entity.ender.portal_open");
		ENDER_PORTAL_ZOOM = sound("entity.ender.portal_zoom");
		ENDER_PORTAL_CLOSE = sound("entity.ender.portal_close");
		ENDER_GUST_WARN = sound("entity.ender.gust_warn");
		ENDER_GUST = sound("entity.ender.gust");
		ENDER_SKY_TEAR = sound("entity.ender.sky_tear");

		// dragon pets: hatchlings, eggs, the skill tree; the boss eggs are their legendary eggs
		Pets.init();
		for (DragonKind k : DragonKind.values()) k.egg = PetKind.of(k).egg();

		LairRegistry.init();
		PayloadTypeRegistry.clientboundPlay().register(MusicPayload.TYPE, MusicPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FireRingPayload.TYPE, FireRingPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ShotPayload.TYPE, ShotPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ChannelPayload.TYPE, ChannelPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BoltPayload.TYPE, BoltPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OrbPayload.TYPE, OrbPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(VoidPayload.TYPE, VoidPayload.CODEC);

		ServerTickEvents.END_SERVER_TICK.register(Fights::tick);
		EnderGate.init();
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, src, amount) -> !(entity instanceof ServerPlayer p) || Fights.allowDeath(p));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, src, amount) ->
				!(entity instanceof Player p && PlayerState.isDowned(p)) || src.is(DamageTypes.GENERIC_KILL));
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> PlayerState.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> PlayerState.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		// out on an Ascendant trial course: no pearls, chorus fruit, rockets or wind charges
		UseItemCallback.EVENT.register((player, level, hand) -> net.season6.dragons.boss.EnderTrials.blocksItem(player, player.getItemInHand(hand)) ? InteractionResult.FAIL : InteractionResult.PASS);
		// no buckets in an arena (survival): no water on her fire, no scooping the cracks' lava, no lava walls
		UseItemCallback.EVENT.register((player, level, hand) -> !player.isCreative() && !player.isSpectator() && DragonKind.isArena(level)
				&& player.getItemInHand(hand).getItem() instanceof BucketItem ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> PlayerState.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> PlayerState.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		// an elder guardian killed by a player drops a map to the nearest Storm Isle (Mythrax)
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, src) -> {
			if (entity.getType() != EntityTypes.ELDER_GUARDIAN || !(entity.level() instanceof ServerLevel level)) return;
			if (!(src.getEntity() instanceof Player) && entity.getLastHurtByPlayer() == null) return;
			ItemStack map = LairMaps.create(level, DragonKind.MYTHRAX, entity.blockPosition());
			if (map.isEmpty()) return;
			entity.spawnAtLocation(level, map);
			LOG.info("Dragons: an elder guardian at {} dropped a Mythrax lair map", entity.blockPosition().toShortString());
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Fights.onJoin(handler.player));
		ServerLifecycleEvents.SERVER_STARTED.register(Dragons::releaseArenaChunks);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> Fights.shutdown());
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> DragonsCommand.register(dispatcher));

		LOG.info("Dragons: {} dragon(s): {}", DragonKind.values().length, java.util.Arrays.toString(DragonKind.values()));
	}

	private static void registerGate(DragonKind kind) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(kind.id + "_fog_gate"));
		kind.gate = Registry.register(BuiltInRegistries.BLOCK, key, new FogGateBlock(kind, BlockBehaviour.Properties.of()
				.setId(key).noCollision().noOcclusion().strength(-1.0F, 3_600_000.0F).noLootTable()
				.lightLevel(s -> 11).sound(SoundType.AMETHYST).pushReaction(PushReaction.BLOCK)
				.isValidSpawn((s, l, p, t) -> false).isRedstoneConductor((s, l, p) -> false)
				.isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, key.identifier());
		Item item = Registry.register(BuiltInRegistries.ITEM, itemKey,
				new BlockItem(kind.gate, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix().rarity(Rarity.EPIC)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.OP_BLOCKS).register(output -> output.accept(item));
	}

	private static void registerSpawnEgg(DragonKind kind, EntityType<? extends DragonBoss> type) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(kind.id + "_spawn_egg"));
		Item spawn = Registry.register(BuiltInRegistries.ITEM, key, new SpawnEggItem(new Item.Properties().setId(key).spawnEgg(type)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(spawn));
	}

	public static SoundEvent sound(String path) {
		Identifier id = id(path);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Forced chunks are saved: a crash mid-fight would leave arena chunks loaded forever. */
	private static void releaseArenaChunks(MinecraftServer server) {
		for (DragonKind kind : DragonKind.values()) {
			ServerLevel level = server.getLevel(kind.arena());
			if (level == null) {
				LOG.warn("Dragons: arena dimension {} missing (datapack not loaded?)", kind.arena().identifier());
				continue;
			}
			for (long c : level.getForceLoadedChunks().toLongArray()) level.setChunkForced(ChunkPos.getX(c), ChunkPos.getZ(c), false);
		}
	}
}
