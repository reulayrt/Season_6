package net.season6.lumen;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.Vec3;
import net.season6.lumen.beat.BeatPattern;
import net.season6.lumen.block.BeatMachineBlock;
import net.season6.lumen.block.BeatMachineBlockEntity;
import net.season6.lumen.block.ConsoleBlock;
import net.season6.lumen.block.ConsoleBlockEntity;
import net.season6.lumen.block.FogMachineBlock;
import net.season6.lumen.block.LightBlock;
import net.season6.lumen.block.LightBlockEntity;
import net.season6.lumen.block.LightKind;
import net.season6.lumen.block.StripBlock;
import net.season6.lumen.compat.Music;
import net.season6.lumen.item.LightRemoteItem;
import net.season6.lumen.item.StringLightsItem;
import net.season6.lumen.light.LightSettings;
import net.season6.lumen.net.BeatActionPayload;
import net.season6.lumen.net.BeatConfigPayload;
import net.season6.lumen.net.BeatEditPayload;
import net.season6.lumen.net.ConsoleActionPayload;
import net.season6.lumen.net.ConsoleConfigPayload;
import net.season6.lumen.net.ConsoleEditPayload;
import net.season6.lumen.net.ConsoleShowPayload;
import net.season6.lumen.net.ConsoleTempoPayload;
import net.season6.lumen.net.PadPayload;
import net.season6.lumen.net.RemoteUpdatePayload;
import net.season6.lumen.net.StringTargetPayload;
import net.season6.lumen.show.Show;

/**
 * Lumen: programmable lights. LED panels / strips, Nanoleaf-style tiles, bulbs, string lights (between
 * light hooks), moving heads, lasers, strobes, fog machines. Any colour, synced animated patterns
 * ({@link net.season6.lumen.light.Pattern}), stage motion ({@link net.season6.lumen.light.Motion}),
 * set with the Light Remote; light shows programmed on the Light Console (cues per group on a beat grid).
 */
public class Lumen implements ModInitializer {
	public static final String MOD_ID = "lumen";

	public static final DataComponentType<LightSettings> REMOTE_SETTINGS = component("remote_settings",
			DataComponentType.<LightSettings>builder().persistent(LightSettings.CODEC).networkSynchronized(LightSettings.STREAM_CODEC));
	/** lumen 1.0.0's apply mode, replaced by {@link #REMOTE_TARGET}; still registered so old remotes load. */
	public static final DataComponentType<Boolean> REMOTE_CONNECTED = component("remote_connected",
			DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
	/** 0 = the clicked light, 1 = touching lights of its kind, 2 = its group. */
	public static final DataComponentType<Integer> REMOTE_TARGET = component("remote_target",
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
	/** Group the remote puts lights into: -1 = leave it, 0 = none, 1-16. */
	public static final DataComponentType<Integer> REMOTE_GROUP = component("remote_group",
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
	public static final DataComponentType<Boolean> REMOTE_GROUP_ONLY = component("remote_group_only",
			DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
	/** The Light Console the remote is linked to: the groups it sets are that console's (1.4.0). */
	public static final DataComponentType<GlobalPos> REMOTE_CONSOLE = component("remote_console",
			DataComponentType.<GlobalPos>builder().persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC));
	public static final DataComponentType<BlockPos> HOOK_START = component("hook_start",
			DataComponentType.<BlockPos>builder().persistent(BlockPos.CODEC).networkSynchronized(BlockPos.STREAM_CODEC));

	/** Fog-machine haze (client particle). */
	public static final SimpleParticleType HAZE = Registry.register(BuiltInRegistries.PARTICLE_TYPE, id("haze"), FabricParticleTypes.simple(true));

	public static final List<LightBlock> LIGHTS = new ArrayList<>();
	public static final LightBlock LED_PANEL = light(LightKind.LED_PANEL, p -> new LightBlock(LightKind.LED_PANEL, p), SoundType.GLASS);
	public static final LightBlock LED_STRIP = light(LightKind.LED_STRIP, StripBlock::new, SoundType.GLASS);
	public static final LightBlock HEX_TILE = light(LightKind.HEX_TILE, p -> new LightBlock(LightKind.HEX_TILE, p), SoundType.GLASS);
	public static final LightBlock TRIANGLE_TILE = light(LightKind.TRIANGLE_TILE, p -> new LightBlock(LightKind.TRIANGLE_TILE, p), SoundType.GLASS);
	public static final LightBlock SQUARE_TILE = light(LightKind.SQUARE_TILE, p -> new LightBlock(LightKind.SQUARE_TILE, p), SoundType.GLASS);
	public static final LightBlock BULB = light(LightKind.BULB, p -> new LightBlock(LightKind.BULB, p), SoundType.GLASS);
	public static final LightBlock HOOK = light(LightKind.HOOK, p -> new LightBlock(LightKind.HOOK, p), SoundType.CHAIN);
	public static final LightBlock MOVING_HEAD = light(LightKind.MOVING_HEAD, p -> new LightBlock(LightKind.MOVING_HEAD, p), SoundType.METAL);
	public static final LightBlock LASER = light(LightKind.LASER, p -> new LightBlock(LightKind.LASER, p), SoundType.METAL);
	public static final LightBlock STROBE = light(LightKind.STROBE, p -> new LightBlock(LightKind.STROBE, p), SoundType.METAL);
	public static final LightBlock FOG_MACHINE = light(LightKind.FOG_MACHINE, FogMachineBlock::new, SoundType.METAL);

	/** Model-only blocks the moving head is drawn from (never placed, no items). */
	public static final Block MOVING_HEAD_YOKE = block("moving_head_yoke", Block::new, BlockBehaviour.Properties.of().noOcclusion().noLootTable());
	public static final Block MOVING_HEAD_HEAD = block("moving_head_head", Block::new, BlockBehaviour.Properties.of().noOcclusion().noLootTable());

	public static final BlockEntityType<LightBlockEntity> LIGHT_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("light"),
			new BlockEntityType<>(LightBlockEntity::new, Set.copyOf(new LinkedHashSet<Block>(LIGHTS))));

	public static final ConsoleBlock LIGHT_CONSOLE = (ConsoleBlock) block("light_console", ConsoleBlock::new,
			BlockBehaviour.Properties.of().noOcclusion().strength(1.5F).sound(SoundType.METAL));
	public static final BlockEntityType<ConsoleBlockEntity> CONSOLE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("console"),
			new BlockEntityType<>(ConsoleBlockEntity::new, Set.of(LIGHT_CONSOLE)));
	public static final BeatMachineBlock BEAT_MACHINE = (BeatMachineBlock) block("beat_machine", BeatMachineBlock::new,
			BlockBehaviour.Properties.of().noOcclusion().strength(1.5F).sound(SoundType.METAL));
	public static final BlockEntityType<BeatMachineBlockEntity> BEAT_MACHINE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("beat_machine"),
			new BlockEntityType<>(BeatMachineBlockEntity::new, Set.of(BEAT_MACHINE)));

	public static final List<Item> LIGHT_ITEMS = new ArrayList<>();
	public static final Item LIGHT_REMOTE = item("light_remote", key -> new LightRemoteItem(new Item.Properties().setId(key).stacksTo(1)
			.component(REMOTE_SETTINGS, LightSettings.DEFAULT).component(REMOTE_TARGET, LightRemoteItem.TARGET_THIS).component(REMOTE_GROUP, -1)
			.component(REMOTE_GROUP_ONLY, false)));
	public static final Item STRING_LIGHTS = item("string_lights", key -> new StringLightsItem(new Item.Properties().setId(key)));
	public static final Item LIGHT_CONSOLE_ITEM = item("light_console", key -> new BlockItem(LIGHT_CONSOLE, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	public static final Item BEAT_MACHINE_ITEM = item("beat_machine", key -> new BlockItem(BEAT_MACHINE, new Item.Properties().setId(key).useBlockDescriptionPrefix()));

	static {
		for (LightBlock light : LIGHTS) {
			LIGHT_ITEMS.add(item(light.kind.id, key -> new BlockItem(light, new Item.Properties().setId(key).useBlockDescriptionPrefix())));
		}
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	private static <T> DataComponentType<T> component(String name, DataComponentType.Builder<T> builder) {
		return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id(name), builder.build());
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	private static LightBlock light(LightKind kind, Function<BlockBehaviour.Properties, LightBlock> factory, SoundType sound) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(kind.id));
		LightBlock block = Registry.register(BuiltInRegistries.BLOCK, key,
				factory.apply(BlockBehaviour.Properties.of().setId(key).noOcclusion().strength(0.3F).sound(sound)));
		LIGHTS.add(block);
		return block;
	}

	private static Item item(String name, Function<ResourceKey<Item>, Item> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(key));
	}

	@Override
	public void onInitialize() {
		// Phonon's speaker recipe with diamonds: a built-in pack, always on, so it overrides Phonon's own recipe
		if (Music.PHONON) ResourceLoader.registerBuiltinPack(id("phonon_recipes"), FabricLoader.getInstance().getModContainer(MOD_ID).orElseThrow(), PackActivationType.ALWAYS_ENABLED);
		PayloadTypeRegistry.serverboundPlay().register(RemoteUpdatePayload.TYPE, RemoteUpdatePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(RemoteUpdatePayload.TYPE, (payload, context) -> {
			ItemStack stack = context.player().getItemInHand(payload.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
			if (!(stack.getItem() instanceof LightRemoteItem)) return;
			stack.set(REMOTE_SETTINGS, payload.settings());
			stack.set(REMOTE_TARGET, Math.clamp(payload.target(), LightRemoteItem.TARGET_THIS, LightRemoteItem.TARGET_GROUP));
			stack.set(REMOTE_GROUP, Math.clamp(payload.group(), -1, LightBlockEntity.GROUPS));
			stack.set(REMOTE_GROUP_ONLY, payload.groupOnly());
		});
		PayloadTypeRegistry.serverboundPlay().register(StringTargetPayload.TYPE, StringTargetPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(StringTargetPayload.TYPE, (payload, context) -> {
			var player = context.player();
			ItemStack stack = player.getItemInHand(payload.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
			if (!(stack.getItem() instanceof LightRemoteItem)) return;
			if (player.distanceToSqr(Vec3.atCenterOf(payload.hook())) > 40 * 40) return;
			if (!(player.level().getBlockEntity(payload.hook()) instanceof LightBlockEntity hook) || hook.kind() != LightKind.HOOK) return;
			LightRemoteItem.interact(player.level(), player, stack, hook, payload.copy(), "lumen.remote.applied_string");
		});
		PayloadTypeRegistry.serverboundPlay().register(ConsoleEditPayload.TYPE, ConsoleEditPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ConsoleEditPayload.TYPE, (payload, context) -> {
			ConsoleBlockEntity console = console(context.player(), payload.pos());
			if (console == null || payload.group() < 1 || payload.group() > Show.GROUPS || payload.beat() < 0
					|| payload.beat() >= Show.MAX_BARS * Show.BEATS_PER_BAR) return;
			payload.cue().ifPresentOrElse(cue -> console.setCue(cue.at(payload.group(), payload.beat())),
					() -> console.removeCue(payload.group(), payload.beat()));
		});
		PayloadTypeRegistry.clientboundPlay().register(ConsoleShowPayload.TYPE, ConsoleShowPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ConsoleTempoPayload.TYPE, ConsoleTempoPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ConsoleTempoPayload.TYPE, (payload, context) -> {
			ConsoleBlockEntity console = console(context.player(), payload.pos());
			if (console != null && Float.isFinite(payload.bpm()) && payload.bar() >= 0 && payload.bar() < Show.MAX_BARS) console.setTempo(payload.bar(), payload.bpm());
		});
		PayloadTypeRegistry.serverboundPlay().register(ConsoleConfigPayload.TYPE, ConsoleConfigPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ConsoleConfigPayload.TYPE, (payload, context) -> {
			ConsoleBlockEntity console = console(context.player(), payload.pos());
			if (console != null && Float.isFinite(payload.bpm())) console.setConfig(payload.bpm(), payload.bars(), payload.loop(), payload.music());
		});
		PayloadTypeRegistry.serverboundPlay().register(ConsoleActionPayload.TYPE, ConsoleActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ConsoleActionPayload.TYPE, (payload, context) -> {
			ConsoleBlockEntity console = console(context.player(), payload.pos());
			if (console == null) return;
			switch (payload.action()) {
				case ConsoleActionPayload.PLAY -> console.play();
				case ConsoleActionPayload.STOP -> console.stop();
				case ConsoleActionPayload.BLACKOUT -> console.blackout();
				case ConsoleActionPayload.CLEAR -> console.clearCues();
				case ConsoleActionPayload.DOWNBEAT -> console.downbeat();
				default -> {}
			}
		});
		PayloadTypeRegistry.clientboundPlay().register(PadPayload.TYPE, PadPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(BeatEditPayload.TYPE, BeatEditPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(BeatEditPayload.TYPE, (payload, context) -> {
			BeatMachineBlockEntity machine = machine(context.player(), payload.pos());
			if (machine != null) machine.setStep(payload.row(), payload.step(), payload.value());
		});
		PayloadTypeRegistry.serverboundPlay().register(BeatConfigPayload.TYPE, BeatConfigPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(BeatConfigPayload.TYPE, (payload, context) -> {
			BeatMachineBlockEntity machine = machine(context.player(), payload.pos());
			if (machine != null && Float.isFinite(payload.bpm()) && Float.isFinite(payload.volume())) machine.setConfig(payload.bpm(), payload.key(), payload.volume());
		});
		PayloadTypeRegistry.serverboundPlay().register(BeatActionPayload.TYPE, BeatActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(BeatActionPayload.TYPE, (payload, context) -> {
			BeatMachineBlockEntity machine = machine(context.player(), payload.pos());
			if (machine == null) return;
			int a = payload.action();
			if (a == BeatActionPayload.PLAY) machine.play();
			else if (a == BeatActionPayload.STOP) machine.stop();
			else if (a == BeatActionPayload.CLEAR) machine.clearPattern();
			else if (a >= BeatActionPayload.PRESET && a < BeatActionPayload.PRESET + BeatPattern.PRESET_KEYS.length) machine.loadPreset(a - BeatActionPayload.PRESET);
			else if (a >= BeatActionPayload.PAD && a < BeatActionPayload.PAD + PadPayload.PADS) {
				// FX pad: everyone within 96 blocks hears it
				PadPayload pad = new PadPayload(payload.pos(), a - BeatActionPayload.PAD);
				for (ServerPlayer p : context.player().level().players()) {
					if (p.distanceToSqr(Vec3.atCenterOf(payload.pos())) <= 96 * 96) ServerPlayNetworking.send(p, pad);
				}
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(out -> {
			for (Item item : LIGHT_ITEMS) out.accept(item);
			out.accept(STRING_LIGHTS);
			out.accept(LIGHT_CONSOLE_ITEM);
			out.accept(BEAT_MACHINE_ITEM);
			out.accept(LIGHT_REMOTE);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> out.accept(LIGHT_REMOTE));
	}

	/** The beat machine at {@code pos} if the player is close enough to be using it. */
	private static BeatMachineBlockEntity machine(ServerPlayer player, BlockPos pos) {
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 12 * 12) return null;
		return player.level().getBlockEntity(pos) instanceof BeatMachineBlockEntity machine ? machine : null;
	}

	/** The console at {@code pos} if the player is close enough to be using it. */
	private static ConsoleBlockEntity console(ServerPlayer player, BlockPos pos) {
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 12 * 12) return null;
		return player.level().getBlockEntity(pos) instanceof ConsoleBlockEntity console ? console : null;
	}
}
