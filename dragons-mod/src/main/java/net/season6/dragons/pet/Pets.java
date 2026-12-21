package net.season6.dragons.pet;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.season6.dragons.Dragons;
import net.season6.dragons.net.PetActionPayload;
import net.season6.dragons.net.PetScreenPayload;

/**
 * The dragon pets: entity types {@code dragons:fire_drake}, {@code young_glacius}, {@code young_vorgrath},
 * {@code young_mythrax}; their egg blocks + items ({@code dragons:drake_egg}, {@code glacius_egg}, ...); the egg data
 * component; XP from kills; the skill tree screen (open, learn, reset).
 */
public final class Pets {
	public static DataComponentType<EggData> EGG_DATA;
	public static BlockEntityType<PetEggBlockEntity> EGG_BE;

	/** Heals a dragon (meat and fish). */
	public static final TagKey<Item> FOOD = TagKey.create(Registries.ITEM, Dragons.id("pet_food"));
	/** Puts two dragons in the mood (golden apples). */
	public static final TagKey<Item> BREEDING_FOOD = TagKey.create(Registries.ITEM, Dragons.id("pet_breeding_food"));
	/** What keeps an egg warm, by element. */
	public static final TagKey<Block> FIRE_HEAT = TagKey.create(Registries.BLOCK, Dragons.id("egg_heat/fire")),
			FROST_HEAT = TagKey.create(Registries.BLOCK, Dragons.id("egg_heat/frost")),
			STORM_HEAT = TagKey.create(Registries.BLOCK, Dragons.id("egg_heat/storm")),
			VOID_HEAT = TagKey.create(Registries.BLOCK, Dragons.id("egg_heat/void"));

	/** XP for a kill: the victim's max health (capped), a quarter for anything that isn't a monster. */
	private static final float XP_CAP = 600.0F, NON_MONSTER = 0.25F;
	/** Pets of the killer within this range share the kill (half). */
	private static final double SHARE_RANGE = 32.0;

	private Pets() {
	}

	public static void init() {
		EGG_DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Dragons.id("egg"),
				DataComponentType.<EggData>builder().persistent(EggData.CODEC).networkSynchronized(EggData.STREAM_CODEC).build());

		for (PetKind kind : PetKind.values()) {
			ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Dragons.id(kind.id));
			EntityType.Builder<DragonPet> b = FabricEntityType.Builder.<DragonPet>createMob((t, l) -> new DragonPet(t, l, kind),
					MobCategory.CREATURE, mob -> mob.defaultAttributes(DragonPet::attributes));
			b = b.sized(1.1F, 1.25F).eyeHeight(1.05F).clientTrackingRange(10).updateInterval(1);
			if (kind.element == PetKind.Element.FIRE) b = b.fireImmune();
			kind.type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, b.build(key));

			ResourceKey<Block> bkey = ResourceKey.create(Registries.BLOCK, Dragons.id(kind.eggId));
			kind.eggBlock = Registry.register(BuiltInRegistries.BLOCK, bkey, new PetEggBlock(kind, BlockBehaviour.Properties.of().setId(bkey)
					.mapColor(MapColor.COLOR_BLACK).strength(1.5F, 1200.0F).sound(SoundType.DECORATED_POT).noOcclusion()
					.pushReaction(PushReaction.BLOCK).lightLevel(s -> kind.legendary() ? 4 : 0).isValidSpawn((s, l, p, t) -> false)
					.isRedstoneConductor((s, l, p) -> false).isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));
			ResourceKey<Item> ikey = ResourceKey.create(Registries.ITEM, Dragons.id(kind.eggId));
			Item egg = Registry.register(BuiltInRegistries.ITEM, ikey, new PetEggItem(kind.eggBlock, kind, new Item.Properties().setId(ikey)
					.stacksTo(1).rarity(kind.legendary() ? Rarity.EPIC : Rarity.RARE).fireResistant()));
			kind.egg = egg;
			CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(egg));

			ResourceKey<Item> skey = ResourceKey.create(Registries.ITEM, Dragons.id(kind.id + "_spawn_egg"));
			Item spawn = Registry.register(BuiltInRegistries.ITEM, skey, new SpawnEggItem(new Item.Properties().setId(skey).spawnEgg(kind.type)));
			CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(spawn));
		}
		Block[] eggs = new Block[PetKind.values().length];
		for (PetKind k : PetKind.values()) eggs[k.ordinal()] = k.eggBlock;
		EGG_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, Dragons.id("dragon_egg"),
				new BlockEntityType<>(PetEggBlockEntity::new, java.util.Set.of(eggs)));

		PetSounds.init();
		PetRewards.init();

		PayloadTypeRegistry.clientboundPlay().register(PetScreenPayload.TYPE, PetScreenPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PetActionPayload.TYPE, PetActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(PetActionPayload.TYPE, (payload, context) -> action(context.player(), payload));

		ServerLivingEntityEvents.AFTER_DEATH.register(Pets::onDeath);
	}

	// ---- XP --------------------------------------------------------------------------------------------------------

	/** A kill by a dragon or its owner: the dragon that killed it gets the XP, the owner's other dragons nearby half. */
	private static void onDeath(LivingEntity victim, net.minecraft.world.damagesource.DamageSource src) {
		if (!(victim.level() instanceof ServerLevel level) || victim instanceof DragonPet d && d.isTame()) return;
		float xp = Math.min(XP_CAP, victim.getMaxHealth()) * (victim instanceof Enemy ? 1.0F : NON_MONSTER);
		if (victim.isBaby()) xp *= 0.25F;
		int amount = Math.max(1, Math.round(xp));
		DragonPet killer = src.getEntity() instanceof DragonPet p && p.isTame() ? p : null;
		ServerPlayer owner = killer != null ? (killer.getOwner() instanceof ServerPlayer sp ? sp : null)
				: src.getEntity() instanceof ServerPlayer sp ? sp : null;
		if (killer != null) killer.addXp(amount);
		if (owner == null) return;
		AABB box = victim.getBoundingBox().inflate(SHARE_RANGE);
		for (DragonPet p : level.getEntitiesOfClass(DragonPet.class, box, p -> p != killer && p.isTame() && p.isOwnedBy(owner) && p.isAlive()))
			p.addXp(Math.max(1, amount / 2));
	}

	// ---- the skill tree screen ---------------------------------------------------------------------------------

	public static void openScreen(ServerPlayer player, DragonPet pet) {
		send(player, pet, false);
	}

	private static void send(ServerPlayer player, DragonPet pet, boolean refresh) {
		if (!ServerPlayNetworking.canSend(player, PetScreenPayload.TYPE)) return;
		ServerPlayNetworking.send(player, new PetScreenPayload(pet.getId(), pet.kind, pet.genes(), pet.petLevel(), pet.xp(),
				new java.util.HashMap<>(pet.skills()), pet.getHealth(), pet.getMaxHealth(), (float) pet.attack(),
				(float) pet.getAttributeValue(Attributes.ARMOR), (float) pet.getAttributeValue(Attributes.MOVEMENT_SPEED),
				(float) pet.getAttributeValue(Attributes.FLYING_SPEED), player.isCreative() || stars(player) > 0, refresh));
	}

	private static int stars(ServerPlayer p) {
		Inventory inv = p.getInventory();
		int n = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(Items.NETHER_STAR)) n += inv.getItem(i).getCount();
		return n;
	}

	private static void action(ServerPlayer player, PetActionPayload a) {
		if (!(player.level().getEntity(a.entityId()) instanceof DragonPet pet) || !pet.isOwnedBy(player) || pet.distanceToSqr(player) > 12 * 12)
			return;
		if (a.action() == PetActionPayload.LEARN) {
			if (pet.learn(a.node())) {
				player.level().playSound(null, pet.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 0.5F, 1.6F);
				Dragons.LOG.info("Dragons: {}'s {} learned {} (rank {})", player.getName().getString(), pet.kind.id, a.node(), pet.rank(a.node()));
			}
		} else if (a.action() == PetActionPayload.RESET) {
			if (pet.skills().isEmpty()) return;
			if (!player.isCreative()) {
				Inventory inv = player.getInventory();
				int slot = -1;
				for (int i = 0; i < inv.getContainerSize() && slot < 0; i++) if (inv.getItem(i).is(Items.NETHER_STAR)) slot = i;
				if (slot < 0) {
					player.sendOverlayMessage(Component.translatable("dragons.pet.reset_cost").withStyle(ChatFormatting.RED));
					return;
				}
				inv.removeItem(slot, 1);
			}
			pet.resetSkills();
			player.level().playSound(null, pet.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.NEUTRAL, 0.8F, 1.4F);
			player.sendSystemMessage(Component.translatable("dragons.pet.reset", pet.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE));
			Dragons.LOG.info("Dragons: {} reset their {}'s skill tree", player.getName().getString(), pet.kind.id);
		}
		send(player, pet, true);
	}
}
