package net.season6.railworks;

import java.util.List;
import java.util.function.Function;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.enchantment.Enchantable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.season6.railworks.block.LitBodyBlock;
import net.season6.railworks.block.PaintedBodyBlock;
import net.season6.railworks.block.StationRailBlock;
import net.season6.railworks.block.TieredBodyBlock;
import net.season6.railworks.car.BoilerCarEntity;
import net.season6.railworks.car.CargoCarEntity;
import net.season6.railworks.car.LocomotiveEntity;
import net.season6.railworks.car.PassengerCarEntity;
import net.season6.railworks.car.TenderEntity;
import net.season6.railworks.train.Couplings;
import net.season6.railworks.train.Trains;

/**
 * Railworks: faster minecarts and trains.
 *  - Every cart uses vanilla's improved minecart physics (the "minecart_improvements" experiment),
 *    which keeps full speed through curves and slopes.
 *  - Speed cap ~34 blocks/s (elytra with fireworks); above 8 b/s air drag grows with speed, so a
 *    plain cart needs powered rails almost back to back to stay at the top (see {@link CartPhysics}).
 *  - Momentum I-IV (minecart enchantment): bigger kick per powered rail, much less drag, so the same
 *    top speed with far fewer powered rails.
 *  - Trains (see {@code train.Train}): locomotive + boiler cars (power, burn fuel on every powered
 *    rail) vs. the weight of all cars, tender (fuel), cargo cars (27-54 slots), passenger cars
 *    (2 seats), station rails; cars coupled with a chain.
 */
public class Railworks implements ModInitializer {
	public static final String MOD_ID = "railworks";

	/** Momentum level copied from the item when the cart is placed (put back on the item when it breaks). */
	public static final AttachmentType<Integer> MOMENTUM_LEVEL = AttachmentRegistry.create(id("momentum"), b -> b.persistent(Codec.INT));

	// Models drawn inside the cars (no items, never placed).
	public static final Block LOCOMOTIVE_BODY = block("locomotive_body", LitBodyBlock::new, body());
	public static final Block BOILER_BODY = block("boiler_body", LitBodyBlock::new, body());
	public static final Block TENDER_BODY = block("tender_body", PaintedBodyBlock::new, body());
	public static final Block CARGO_BODY = block("cargo_body", TieredBodyBlock::new, body());
	public static final Block PASSENGER_BODY = block("passenger_body", PaintedBodyBlock::new, body());

	public static final Block STATION_RAIL = block("station_rail", StationRailBlock::new,
			BlockBehaviour.Properties.of().noCollision().strength(0.7F).sound(SoundType.METAL));

	public static final EntityType<LocomotiveEntity> LOCOMOTIVE = cart("locomotive", LocomotiveEntity::new);
	public static final EntityType<BoilerCarEntity> BOILER_CAR = cart("boiler_car", BoilerCarEntity::new);
	public static final EntityType<TenderEntity> TENDER = cart("tender", TenderEntity::new);
	public static final EntityType<CargoCarEntity> CARGO_CAR = cart("cargo_car", CargoCarEntity::new);
	public static final EntityType<PassengerCarEntity> PASSENGER_CAR = cart("passenger_car", PassengerCarEntity::new);

	public static final SoundEvent LOCOMOTIVE_HORN = Registry.register(BuiltInRegistries.SOUND_EVENT, id("locomotive.horn"),
			SoundEvent.createVariableRangeEvent(id("locomotive.horn")));

	public static final Item LOCOMOTIVE_ITEM = cartItem("locomotive", LOCOMOTIVE);
	public static final Item BOILER_CAR_ITEM = cartItem("boiler_car", BOILER_CAR);
	public static final Item TENDER_ITEM = cartItem("tender", TENDER);
	public static final Item CARGO_CAR_ITEM = cartItem("cargo_car", CARGO_CAR);
	public static final Item PASSENGER_CAR_ITEM = cartItem("passenger_car", PASSENGER_CAR);
	public static final Item STATION_RAIL_ITEM = item("station_rail", key -> new BlockItem(STATION_RAIL, new Item.Properties().setId(key).useBlockDescriptionPrefix()));

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	private static BlockBehaviour.Properties body() {
		return BlockBehaviour.Properties.of().noOcclusion().noLootTable();
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	private static <T extends AbstractMinecart> EntityType<T> cart(String name, EntityType.EntityFactory<T> factory) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(factory, MobCategory.MISC)
				.noLootTable().sized(0.98F, 0.7F).passengerAttachments(0.1875F).clientTrackingRange(8).build(key));
	}

	private static Item item(String name, Function<ResourceKey<Item>, Item> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(key));
	}

	private static Item cartItem(String name, EntityType<? extends AbstractMinecart> type) {
		return item(name, key -> new MinecartItem(type, new Item.Properties().setId(key).stacksTo(1)));
	}

	@Override
	public void onInitialize() {
		// Minecarts can be enchanted (enchanting table, books, anvil); vanilla items aren't enchantable.
		DefaultItemComponentEvents.MODIFY.register(context -> context.modify(
				List.of(Items.MINECART, Items.CHEST_MINECART, Items.HOPPER_MINECART, Items.FURNACE_MINECART),
				(builder, item) -> builder.set(DataComponents.ENCHANTABLE, new Enchantable(10))));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> out.insertAfter(Items.TNT_MINECART,
				LOCOMOTIVE_ITEM, BOILER_CAR_ITEM, TENDER_ITEM, CARGO_CAR_ITEM, PASSENGER_CAR_ITEM, STATION_RAIL_ITEM));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(out -> out.insertAfter(Items.ACTIVATOR_RAIL, STATION_RAIL_ITEM));

		Trains.init();
		net.season6.railworks.car.Paint.init();
		Couplings.register();
		ServerEntityEvents.ENTITY_UNLOAD.register((Entity entity, ServerLevel level) -> {
			if (!(entity instanceof AbstractMinecart cart)) return;
			Entity.RemovalReason reason = cart.getRemovalReason();
			if (reason != null && reason.shouldDestroy()) Trains.onRemoved(level, cart, reason == Entity.RemovalReason.KILLED);
			else Trains.forget(cart);
		});
	}
}
