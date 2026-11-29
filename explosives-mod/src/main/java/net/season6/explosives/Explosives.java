package net.season6.explosives;

import com.mojang.logging.LogUtils;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.OptionalDispenseItemBehavior;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;

/**
 * The explosives mod (its own jar, mod id {@value #MOD_ID}): Super TNT, C4, Grenade, Bomb.
 * Recipes, loot tables and models are JSON under resources (data/explosives/recipe,
 * data/explosives/loot_table/blocks, assets/explosives).
 */
public class Explosives implements ModInitializer {
	public static final String MOD_ID = "explosives";
	public static final Logger LOGGER = LogUtils.getLogger();

	/** Up to season6 1.8.1 these were registered as season6:&lt;name&gt;. */
	private static final String OLD_NAMESPACE = "season6";

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		init();
	}

	/** C4: a brick of plastic explosive with a detonator on top (model: models/block/c4.json). */
	private static final VoxelShape C4_SHAPE = Shapes.or(Block.box(1, 0, 3, 15, 6, 13), Block.box(5, 6, 5, 11, 9, 10));
	/** Bomb: a finned casing lying on its side (model: models/block/bomb.json). */
	private static final VoxelShape BOMB_SHAPE = Block.box(1, 0, 0, 15, 12, 16);

	public static ExplosiveBlock SUPER_TNT;
	public static ExplosiveBlock C4;
	public static ExplosiveBlock BOMB;
	public static Item SUPER_TNT_ITEM;
	public static Item C4_ITEM;
	public static Item BOMB_ITEM;
	public static Item GRENADE;
	public static EntityType<GrenadeEntity> GRENADE_ENTITY;

	/** Hot glowing fireball puff (client: FireballParticle). */
	public static SimpleParticleType FIREBALL;
	/** Billowing smoke (client: BillowParticle). */
	public static SimpleParticleType BILLOW;
	/** Ground-hugging dust ring racing outward (client: ShockwaveParticle). */
	public static SimpleParticleType SHOCKWAVE;
	/** One puff of a Bomb's mushroom cloud (client: CloudPuffParticle, driven by MushroomCloud). */
	public static SimpleParticleType CLOUD_PUFF;

	private static void init() {
		SUPER_TNT = block("super_tnt", p -> new ExplosiveBlock(ExplosiveTier.SUPER_TNT, p),
				tntLike(MapColor.DIAMOND).sound(SoundType.GRASS));
		C4 = block("c4", p -> new ShapedExplosiveBlock(ExplosiveTier.C4, C4_SHAPE, p),
				tntLike(MapColor.SAND).sound(SoundType.WOOL).noOcclusion());
		BOMB = block("bomb", p -> new ShapedExplosiveBlock(ExplosiveTier.BOMB, BOMB_SHAPE, p),
				tntLike(MapColor.COLOR_GREEN).sound(SoundType.METAL).strength(1.0F, 0.0F).noOcclusion().pushReaction(PushReaction.NORMAL));
		SUPER_TNT_ITEM = blockItem(SUPER_TNT);
		C4_ITEM = blockItem(C4);
		BOMB_ITEM = blockItem(BOMB);

		ResourceKey<Item> grenadeKey = ResourceKey.create(Registries.ITEM, Explosives.id("grenade"));
		GRENADE = Registry.register(BuiltInRegistries.ITEM, grenadeKey, new GrenadeItem(new Item.Properties().setId(grenadeKey).stacksTo(16)));

		ResourceKey<EntityType<?>> grenadeEntityKey = ResourceKey.create(Registries.ENTITY_TYPE, Explosives.id("grenade"));
		GRENADE_ENTITY = Registry.register(BuiltInRegistries.ENTITY_TYPE, grenadeEntityKey,
				EntityType.Builder.<GrenadeEntity>of(GrenadeEntity::new, MobCategory.MISC)
						.noLootTable().sized(0.3F, 0.3F).clientTrackingRange(8).updateInterval(2)
						.build(grenadeEntityKey));

		FIREBALL = particle("fireball");
		BILLOW = particle("billow");
		SHOCKWAVE = particle("shockwave");
		CLOUD_PUFF = particle("cloud_puff");

		PayloadTypeRegistry.clientboundPlay().register(ExplosionFxPayload.TYPE, ExplosionFxPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(MushroomCloudPayload.TYPE, MushroomCloudPayload.CODEC);

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS)
				.register(out -> out.insertAfter(Items.TNT, SUPER_TNT_ITEM, C4_ITEM, BOMB_ITEM));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> {
			out.insertAfter(Items.TNT, SUPER_TNT_ITEM, C4_ITEM, BOMB_ITEM);
			out.insertAfter(Items.WIND_CHARGE, GRENADE);
		});

		for (ExplosiveBlock block : new ExplosiveBlock[] {SUPER_TNT, C4, BOMB}) {
			DispenserBlock.registerBehavior(block, dispensePrimed(block));
		}
		DispenserBlock.registerProjectileBehavior(GRENADE);

		ServerTickEvents.END_SERVER_TICK.register(BigExplosion::tickAll);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BigExplosion.clear();
			Fallout.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Fallout.syncTo(handler.getPlayer()));
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> Fallout.syncTo(player));

		// Worlds saved with season6 <= 1.8.1 still say season6:c4 etc.; load those as ours.
		for (String name : new String[] {"super_tnt", "c4", "bomb"}) {
			BuiltInRegistries.BLOCK.addAlias(oldId(name), id(name));
			BuiltInRegistries.ITEM.addAlias(oldId(name), id(name));
		}
		BuiltInRegistries.ITEM.addAlias(oldId("grenade"), id("grenade"));
		BuiltInRegistries.ENTITY_TYPE.addAlias(oldId("grenade"), id("grenade"));
	}

	private static Identifier oldId(String path) {
		return Identifier.fromNamespaceAndPath(OLD_NAMESPACE, path);
	}

	/** Vanilla TNT's block properties (instabreak, grass sound, lava ignites it, no redstone conduction). */
	private static BlockBehaviour.Properties tntLike(MapColor color) {
		return BlockBehaviour.Properties.of().mapColor(color).instabreak().ignitedByLava().isRedstoneConductor((state, level, pos) -> false);
	}

	private static ExplosiveBlock block(String name, java.util.function.Function<BlockBehaviour.Properties, ExplosiveBlock> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Explosives.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	private static Item blockItem(Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(block));
		BlockItem item = new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix());
		item.registerBlocks(Item.BY_BLOCK, item);
		return Registry.register(BuiltInRegistries.ITEM, key, item);
	}

	private static SimpleParticleType particle(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, Explosives.id(name), FabricParticleTypes.simple(true));
	}

	/** Like vanilla's TNT dispenser behaviour: a dispenser lights our explosives in front of it. */
	private static OptionalDispenseItemBehavior dispensePrimed(ExplosiveBlock block) {
		return new OptionalDispenseItemBehavior() {
			@Override
			protected ItemStack execute(BlockSource source, ItemStack dispensed) {
				ServerLevel level = source.level();
				if (!level.getGameRules().get(GameRules.TNT_EXPLODES)) {
					this.setSuccess(false);
					return dispensed;
				}
				BlockPos target = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
				PrimedTnt primed = ExplosiveBlock.createPrimed(level, target, block.defaultBlockState(), null, block.tier().fuse());
				level.addFreshEntity(primed);
				level.playSound(null, primed.getX(), primed.getY(), primed.getZ(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, 1.0F);
				level.gameEvent(null, GameEvent.ENTITY_PLACE, target);
				dispensed.shrink(1);
				return dispensed;
			}
		};
	}

}
