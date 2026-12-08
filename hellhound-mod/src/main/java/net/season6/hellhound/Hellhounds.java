package net.season6.hellhound;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Hellhounds: fire-immune Nether wolves found in packs in the Nether wastes, crimson and warped forests
 * ({@code #hellhound:spawns_in}, placed by {@link HellhoundSpawner}). Neutral like wolves (they attack a player who
 * hurts one of them, the pack joins in); wild ones hunt baby piglins and hoglins; every bite sets the target on fire
 * (Fire Aspect I); they howl, echoing (a pack howls together). Tamed with blaze rods, bred with raw porkchops, and they wear any
 * wolf armor (vanilla, Pet Armor's tiers).
 */
public class Hellhounds implements ModInitializer {
	public static final String MOD_ID = "hellhound";
	public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

	/** Items that tame a wild hellhound (1 in 3 per item, like bones for wolves). */
	public static final TagKey<Item> TAMING_ITEMS = TagKey.create(Registries.ITEM, id("taming_items"));
	/** Breeding and healing food. */
	public static final TagKey<Item> FOOD = TagKey.create(Registries.ITEM, id("food"));
	/** Hunted by wild hellhounds at any age. */
	public static final TagKey<EntityType<?>> PREY = TagKey.create(Registries.ENTITY_TYPE, id("prey"));
	/** Hunted by wild hellhounds only as babies. */
	public static final TagKey<EntityType<?>> BABY_PREY = TagKey.create(Registries.ENTITY_TYPE, id("baby_prey"));
	public static final TagKey<Biome> SPAWNS_IN = TagKey.create(Registries.BIOME, id("spawns_in"));

	/** Pack size ({@link HellhoundSpawner}). */
	public static final int PACK_MIN = 3, PACK_MAX = 5;

	/** The howl carries this far (server sends it this far; sounds.json attenuates over the same distance). */
	public static final float HOWL_RANGE = 64.0F;

	public static EntityType<HellhoundEntity> HELLHOUND;
	public static SoundEvent HOWL;
	public static Item SPAWN_EGG;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id("hellhound"));
		// same size as a wolf; the SCALE attribute makes it 15% bigger. Monster category: wild ones count
		// against the monster cap and despawn like monsters (tamed ones never despawn, HellhoundEntity)
		HELLHOUND = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
				FabricEntityType.Builder.createMob(HellhoundEntity::new, MobCategory.MONSTER, mob -> mob
								.defaultAttributes(HellhoundEntity::createAttributes)
								.spawnPlacement(SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, HellhoundEntity::checkSpawnRules))
						.sized(0.6F, 0.85F).eyeHeight(0.68F).fireImmune().clientTrackingRange(10).build(key));

		Identifier howl = id("entity.hellhound.howl");
		HOWL = Registry.register(BuiltInRegistries.SOUND_EVENT, howl, SoundEvent.createFixedRangeEvent(howl, HOWL_RANGE));

		ResourceKey<Item> eggKey = ResourceKey.create(Registries.ITEM, id("hellhound_spawn_egg"));
		SPAWN_EGG = Registry.register(BuiltInRegistries.ITEM, eggKey, new SpawnEggItem(new Item.Properties().setId(eggKey).spawnEgg(HELLHOUND)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(SPAWN_EGG));

		ServerTickEvents.END_LEVEL_TICK.register(HellhoundSpawner::tick);
		LOG.info("Hellhounds: packs of {}-{} in #{}, about one try per player every {} s, one wild pack within {} blocks", PACK_MIN, PACK_MAX,
				SPAWNS_IN.location(), HellhoundSpawner.ATTEMPT_SECONDS, HellhoundSpawner.PACK_RADIUS);
	}
}
