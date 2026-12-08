package net.season6.lumen.block;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.season6.lumen.Lumen;
import net.season6.lumen.light.LightSettings;

/**
 * A light's settings (synced to clients, which animate them), and for light hooks the string-light
 * spans: {@code spans} = hooks this one strings to (drawn from here), {@code incoming} = hooks that
 * string to this one. Breaking either end drops the string and clears the other end.
 */
public class LightBlockEntity extends BlockEntity {
	public static final int MAX_SPANS = 8;
	/** Groups a console or the remote addresses lights by: 0 = none, 1..{@value}. */
	public static final int GROUPS = 16;

	/** Bumped whenever a light changes group, so consoles rescan (server side). */
	private static long groupGeneration;

	private LightSettings settings;
	private int group;
	/** The console whose group this is (null: no group, or grouped before 1.4.0 = follows any console). */
	private BlockPos console;
	private final List<BlockPos> spans = new ArrayList<>();
	private final List<BlockPos> incoming = new ArrayList<>();

	public LightBlockEntity(BlockPos pos, BlockState state) {
		super(Lumen.LIGHT_BE, pos, state);
		this.settings = kind().defaults();
	}

	public LightKind kind() {
		return getBlockState().getBlock() instanceof LightBlock light ? light.kind : LightKind.LED_PANEL;
	}

	public LightSettings settings() {
		return settings;
	}

	public int group() {
		return group;
	}

	public BlockPos console() {
		return console;
	}

	/** In a group of the console at {@code consolePos} (lights grouped before consoles owned groups belong to every console). */
	public boolean belongsTo(BlockPos consolePos) {
		return group > 0 && (console == null || console.equals(consolePos));
	}

	public static long groupGeneration() {
		return groupGeneration;
	}

	public List<BlockPos> spans() {
		return spans;
	}

	/** New settings: light level follows brightness; clients get the change. Same settings: nothing sent. */
	public void apply(LightSettings settings) {
		if (settings.equals(this.settings)) return;
		this.settings = settings;
		changed();
		BlockState state = getBlockState();
		int level = settings.lightLevel(kind().maxLight);
		if (this.level != null && state.hasProperty(LightBlock.LEVEL) && state.getValue(LightBlock.LEVEL) != level) {
			this.level.setBlock(worldPosition, state.setValue(LightBlock.LEVEL, level), Block.UPDATE_ALL);
		}
	}

	/** Puts the light in {@code group} (0 = none) of the console at {@code console}. */
	public void setGroup(int group, BlockPos console) {
		group = Math.clamp(group, 0, GROUPS);
		if (group == 0) console = null;
		if (group == this.group && java.util.Objects.equals(console, this.console)) return;
		this.group = group;
		this.console = console == null ? null : console.immutable();
		groupGeneration++;
		changed();
	}

	public boolean addSpan(BlockPos to) {
		if (spans.size() >= MAX_SPANS || spans.contains(to) || to.equals(worldPosition)) return false;
		spans.add(to.immutable());
		changed();
		return true;
	}

	public void addIncoming(BlockPos from) {
		if (!incoming.contains(from)) incoming.add(from.immutable());
		changed();
	}

	private void unlink(BlockPos other) {
		boolean changed = spans.remove(other) | incoming.remove(other);
		if (changed) changed();
	}

	public boolean linkedTo(BlockPos other) {
		return spans.contains(other) || incoming.contains(other);
	}

	private void changed() {
		setChanged();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	/** Hook removed: drop one string per span and clear the other ends. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);
		if (level == null || level.isClientSide()) return;
		int strings = spans.size() + incoming.size();
		List<BlockPos> others = new ArrayList<>(spans);
		others.addAll(incoming);
		for (BlockPos other : others) {
			if (level.getBlockEntity(other) instanceof LightBlockEntity end) end.unlink(worldPosition);
		}
		if (strings > 0) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, new ItemStack(Lumen.STRING_LIGHTS, strings));
		spans.clear();
		incoming.clear();
	}

	/**
	 * Fog machine, while powered: big haze puffs pushed slowly out of the nozzle, then piling up and
	 * spreading (~10-14 blocks in front, less to the sides) ({@code HazeParticle}). Brightness = density. Client particles.
	 */
	public static void clientTick(Level level, BlockPos pos, BlockState state, LightBlockEntity light) {
		if (!state.hasProperty(FogMachineBlock.POWERED) || !state.getValue(FogMachineBlock.POWERED)) return;
		RandomSource random = level.getRandom();
		var dir = state.getValue(LightBlock.FACING);
		// Brightness = output. A slow jet (0.12-0.3 b/t, fanning out ±25°) that stops within ~10 blocks;
		// the puffs pile up, wander and grow, so the cloud builds around the machine and creeps outward.
		double density = Math.max(0.15, light.settings.brightness());
		double nx = pos.getX() + 0.5 + dir.getStepX() * 0.6, ny = pos.getY() + 0.3, nz = pos.getZ() + 0.5 + dir.getStepZ() * 0.6;
		for (int i = 0; i < 3; i++) {
			if (random.nextDouble() > density || !HazeBudget.take(level.getGameTime())) continue;
			double speed = 0.12 + random.nextDouble() * 0.18;
			double side = (random.nextDouble() - 0.5) * 0.95 * speed;
			level.addParticle(Lumen.HAZE, nx, ny + 0.05, nz, dir.getStepX() * speed - dir.getStepZ() * side, random.nextDouble() * 0.02,
					dir.getStepZ() * speed + dir.getStepX() * side);
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("settings", LightSettings.CODEC, settings);
		if (group > 0) output.putInt("group", group);
		if (group > 0 && console != null) output.store("console", BlockPos.CODEC, console);
		if (!spans.isEmpty()) output.store("spans", BlockPos.CODEC.listOf(), spans);
		if (!incoming.isEmpty()) output.store("incoming", BlockPos.CODEC.listOf(), incoming);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		settings = input.read("settings", LightSettings.CODEC).orElse(kind().defaults());
		int loaded = Math.clamp(input.getIntOr("group", 0), 0, GROUPS);
		BlockPos loadedConsole = loaded > 0 ? input.read("console", BlockPos.CODEC).orElse(null) : null;
		if (loaded != group || !java.util.Objects.equals(loadedConsole, console)) groupGeneration++;
		group = loaded;
		console = loadedConsole;
		spans.clear();
		incoming.clear();
		input.read("spans", BlockPos.CODEC.listOf()).ifPresent(spans::addAll);
		input.read("incoming", BlockPos.CODEC.listOf()).ifPresent(incoming::addAll);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveWithoutMetadata(registries);
	}
}
