package net.season6.angling;

import java.util.EnumMap;
import java.util.Map;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.season6.angling.well.LiveWellEntity;
import net.season6.angling.well.LiveWells;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.season6.angling.net.FightPayload;
import net.season6.angling.net.ReelClickPayload;

/**
 * Angling: special fishing rods for groups of modded fish (Alex's Mobs, Fish of Thieves), each
 * caught with a reel fight (spam right-click to fill a bar before time runs out), plus rod
 * enchantments. The vanilla fishing rod is untouched (and doesn't catch Fish of Thieves fish).
 */
public class Angling implements ModInitializer {
	public static final String MOD_ID = "angling";

	public static final ResourceKey<Registry<FishDef>> FISH = ResourceKey.createRegistryKey(id("fish"));
	public static final Map<RodType, AnglingRodItem> RODS = new EnumMap<>(RodType.class);
	public static Block LIVE_WELL_BLOCK;
	public static Item LIVE_WELL;
	public static EntityType<LiveWellEntity> LIVE_WELL_ENTITY;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		for (RodType type : RodType.values()) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, type.itemId());
			Item.Properties props = new Item.Properties().setId(key).durability(type.durability).enchantable(1);
			if (type.lava) props = props.fireResistant();
			RODS.put(type, Registry.register(BuiltInRegistries.ITEM, key, new AnglingRodItem(type, props)));
		}
		// Live Well: the block only exists to carry the tank's model; the item puts a tank entity in a boat.
		ResourceKey<Block> wellBlockKey = ResourceKey.create(Registries.BLOCK, id("live_well"));
		LIVE_WELL_BLOCK = Registry.register(BuiltInRegistries.BLOCK, wellBlockKey,
				new Block(BlockBehaviour.Properties.of().setId(wellBlockKey).noOcclusion().strength(1.0F)));
		ResourceKey<Item> wellItemKey = ResourceKey.create(Registries.ITEM, id("live_well"));
		LIVE_WELL = Registry.register(BuiltInRegistries.ITEM, wellItemKey, new Item(new Item.Properties().setId(wellItemKey).stacksTo(16)));
		ResourceKey<EntityType<?>> wellEntityKey = ResourceKey.create(Registries.ENTITY_TYPE, id("live_well"));
		LIVE_WELL_ENTITY = Registry.register(BuiltInRegistries.ENTITY_TYPE, wellEntityKey,
				EntityType.Builder.<LiveWellEntity>of(LiveWellEntity::new, MobCategory.MISC)
						.noLootTable().fireImmune().sized(0.8F, 0.6F).clientTrackingRange(10).build(wellEntityKey));
		LiveWells.register();

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> out.insertAfter(Items.FISHING_ROD,
				RODS.get(RodType.FRESHWATER), RODS.get(RodType.REEF), RODS.get(RodType.DEEP_SEA), RODS.get(RodType.MAGMA), LIVE_WELL));

		// Fish definitions: data/<ns>/angling/fish/*.json, server side only.
		DynamicRegistries.register(FISH, FishDef.CODEC);

		PayloadTypeRegistry.clientboundPlay().register(FightPayload.TYPE, FightPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ReelClickPayload.TYPE, ReelClickPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ReelClickPayload.TYPE, (payload, context) -> Fights.click(context.player()));

		ServerTickEvents.END_SERVER_TICK.register(Fights::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(AnglingCommand::logFish);
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> AnglingCommand.register(dispatcher));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Fights.drop(handler.getPlayer()));
	}
}
