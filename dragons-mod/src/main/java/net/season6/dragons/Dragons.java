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
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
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
import net.season6.dragons.block.FogGateBlock;
import net.season6.dragons.boss.DragonBoss;
import net.season6.dragons.boss.Glacius;
import net.season6.dragons.item.DragonEggItem;
import net.season6.dragons.net.MusicPayload;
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

	public static SoundEvent GLACIUS_ROAR, GLACIUS_ROAR_DEEP, GLACIUS_ROAR_ICE, GLACIUS_GROWL, GLACIUS_HURT, GLACIUS_DEATH,
			GLACIUS_BREATH_CHARGE, GLACIUS_BREATH, GLACIUS_IMPACT, GLACIUS_WINGS, GLACIUS_SHATTER, GLACIUS_NOVA_CHARGE,
			GLACIUS_NOVA, GLACIUS_STEP, GLACIUS_BITE;

	/**
	 * Frost effects (client particles in {@code client.FrostParticles}): breath / burst puffs, ice splinters, sparkles,
	 * cold ground mist, glowing telegraph marks on the ground (cyan; locked = white, bigger).
	 */
	public static final SimpleParticleType FROST_BLAST = particle("frost_blast"), ICE_SHARD = particle("ice_shard"),
			FROST_GLINT = particle("frost_glint"), FROST_MIST = particle("frost_mist"),
			FROST_MARK = particle("frost_mark"), FROST_MARK_LOCKED = particle("frost_mark_locked");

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

		ResourceKey<EntityType<?>> glaciusKey = ResourceKey.create(Registries.ENTITY_TYPE, id("glacius"));
		GLACIUS = Registry.register(BuiltInRegistries.ENTITY_TYPE, glaciusKey,
				FabricEntityType.Builder.createMob(Glacius::new, MobCategory.MONSTER, mob -> mob.defaultAttributes(DragonBoss::bossAttributes))
						.sized(4.0F, 4.5F).eyeHeight(4.0F).clientTrackingRange(16).updateInterval(1).build(glaciusKey));
		DragonKind.GLACIUS.type = GLACIUS;
		DragonKind.GLACIUS.egg = registerEgg(DragonKind.GLACIUS);

		ResourceKey<Item> spawnKey = ResourceKey.create(Registries.ITEM, id("glacius_spawn_egg"));
		Item spawn = Registry.register(BuiltInRegistries.ITEM, spawnKey, new SpawnEggItem(new Item.Properties().setId(spawnKey).spawnEgg(GLACIUS)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(spawn));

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

		LairRegistry.init();
		PayloadTypeRegistry.clientboundPlay().register(MusicPayload.TYPE, MusicPayload.CODEC);

		ServerTickEvents.END_SERVER_TICK.register(Fights::tick);
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, src, amount) -> !(entity instanceof ServerPlayer p) || Fights.allowDeath(p));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, src, amount) ->
				!(entity instanceof Player p && PlayerState.isDowned(p)) || src.is(DamageTypes.GENERIC_KILL));
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> PlayerState.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> PlayerState.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> PlayerState.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> PlayerState.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Fights.onJoin(handler.player));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Fights.onDisconnect(handler.player));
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

	private static Item registerEgg(DragonKind kind) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(kind.id + "_egg"));
		Item egg = Registry.register(BuiltInRegistries.ITEM, key, new DragonEggItem(kind,
				new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC).fireResistant()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(egg));
		return egg;
	}

	private static SoundEvent sound(String path) {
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
