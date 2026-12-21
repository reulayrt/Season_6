package net.season6.dragons.pet;

import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.season6.dragons.Dragons;

/**
 * A placed egg: its genes ({@link EggData}), who placed it (the hatchling's owner) and how much warmth it has had.
 * Every second it checks for warmth within 2 blocks ({@link #warm}); 20 minutes of it hatch the egg. Warmth isn't lost
 * when the heat goes out, so an egg can be warmed in several goes.
 */
public class PetEggBlockEntity extends BlockEntity {
	/** Warm ticks to hatch: 20 minutes. */
	public static final int HATCH_TICKS = 24000;
	private static final int CHECK = 20;

	private EggData data;
	private UUID owner;
	private int warmth;
	private boolean warm;
	/** Client: when it was last updated, for the wobble. */
	public long clientSeen;

	public PetEggBlockEntity(BlockPos pos, BlockState state) {
		super(Pets.EGG_BE, pos, state);
	}

	public PetKind kind() {
		return getBlockState().getBlock() instanceof PetEggBlock b ? b.kind : PetKind.DRAKE;
	}

	/** Its genes (made up the first time they're needed for an egg from the creative tab or a command). */
	public EggData data() {
		if (data == null || data.kind() != kind()) data = EggData.fresh(kind(), null, level != null ? level.getRandom() : net.minecraft.util.RandomSource.create());
		return data;
	}

	public boolean isWarm() {
		return warm;
	}

	/** Ops: sets how far along it is ({@code /dragons pet warm}). */
	public void setProgress(float f) {
		warmth = (int) (Math.max(0.0F, Math.min(1.0F, f)) * HATCH_TICKS);
		setChanged();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
	}

	public float progress() {
		return Math.min(1.0F, warmth / (float) HATCH_TICKS);
	}

	void placedBy(LivingEntity placer) {
		if (placer instanceof Player p) {
			owner = p.getUUID();
			setChanged();
		}
	}

	public Component status() {
		int pct = (int) (progress() * 100);
		Component name = data().kind().displayName();
		if (warm) return Component.translatable("dragons.egg.status.warm", name, pct).withStyle(ChatFormatting.GOLD);
		return Component.translatable("dragons.egg.status.cold", name, pct, PetEggBlock.warmthHint(kind())).withStyle(ChatFormatting.AQUA);
	}

	void serverTick(ServerLevel level) {
		if (level.getGameTime() % CHECK != Math.floorMod(worldPosition.hashCode(), CHECK)) return;
		boolean now = warm(level, worldPosition, kind());
		if (now) {
			warmth += CHECK;
			setChanged();
		}
		int step = (int) (progress() * 10);
		if (now != warm || now && (int) ((warmth - CHECK) / (float) HATCH_TICKS * 10) != step) {
			warm = now;
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}
		if (now && warmth >= HATCH_TICKS - 600 && level.getRandom().nextInt(4) == 0)
			level.playSound(null, worldPosition, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 0.7F, 0.8F + level.getRandom().nextFloat() * 0.3F);
		if (warmth >= HATCH_TICKS) hatch(level);
	}

	/** Breaks open: the dragon comes out, bonded to whoever placed the egg. */
	public void hatch(ServerLevel level) {
		BlockPos pos = worldPosition;
		EggData d = data();
		UUID who = owner;
		level.removeBlock(pos, false);
		level.playSound(null, pos, SoundEvents.TURTLE_EGG_HATCH, SoundSource.BLOCKS, 1.0F, 0.7F);
		level.sendParticles(ParticleTypes.ITEM_SNOWBALL, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 20, 0.25, 0.25, 0.25, 0.1);
		level.sendParticles(ParticleTypes.POOF, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 8, 0.2, 0.2, 0.2, 0.02);
		DragonPet pet = DragonPet.hatch(level, pos, d, who);
		if (pet == null) return;
		pet.playSound(PetSounds.roar(d.kind()), 1.0F, 1.2F);
		Dragons.LOG.info("Dragons: a {} hatched at {} (owner {})", d.kind().id, pos.toShortString(), who);
		if (who != null && level.getServer().getPlayerList().getPlayer(who) instanceof ServerPlayer p)
			p.sendSystemMessage(Component.translatable("dragons.egg.hatched", d.kind().displayName(), Genes.grade(d.genes().overall()))
					.withStyle(d.kind().legendary() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GOLD));
	}

	/**
	 * Whether something within 2 blocks (one up or down) keeps an egg of this kind warm: fire, lava, magma or a lit
	 * campfire for fire eggs ({@code #dragons:egg_heat/fire}), ice or snow for Glacius ({@code #dragons:egg_heat/frost}),
	 * a lightning rod for Mythrax ({@code #dragons:egg_heat/storm}), crying obsidian, an end rod or an end portal frame for
	 * the young Ender Dragon ({@code #dragons:egg_heat/void}).
	 */
	public static boolean warm(ServerLevel level, BlockPos pos, PetKind kind) {
		var tag = switch (kind.element) {
			case FROST -> Pets.FROST_HEAT;
			case STORM -> Pets.STORM_HEAT;
			case VOID -> Pets.VOID_HEAT;
			default -> Pets.FIRE_HEAT;
		};
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dy = -1; dy <= 1; dy++)
			for (int dx = -2; dx <= 2; dx++)
				for (int dz = -2; dz <= 2; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					BlockState s = level.getBlockState(m.setWithOffset(pos, dx, dy, dz));
					if (!s.is(tag)) continue;
					if (s.hasProperty(BlockStateProperties.LIT) && !s.getValue(BlockStateProperties.LIT)) continue;
					return true;
				}
		return false;
	}

	// ---- saving + sync -----------------------------------------------------------------------------------------

	@Override
	protected void saveAdditional(ValueOutput out) {
		super.saveAdditional(out);
		if (data != null) out.store("egg", EggData.CODEC, data);
		if (owner != null) out.store("owner", UUIDUtil.CODEC, owner);
		out.putInt("warmth", warmth);
		out.putBoolean("warm", warm);
	}

	@Override
	protected void loadAdditional(ValueInput in) {
		super.loadAdditional(in);
		data = in.read("egg", EggData.CODEC).orElse(data);
		owner = in.read("owner", UUIDUtil.CODEC).orElse(null);
		warmth = in.getIntOr("warmth", 0);
		boolean was = warm;
		warm = in.getBooleanOr("warm", false);
		if (level != null && level.isClientSide() && was != warm) clientSeen = level.getGameTime();
	}

	@Override
	protected void applyImplicitComponents(DataComponentGetter components) {
		super.applyImplicitComponents(components);
		EggData d = components.get(Pets.EGG_DATA);
		if (d != null) data = d;
	}

	@Override
	protected void collectImplicitComponents(DataComponentMap.Builder components) {
		super.collectImplicitComponents(components);
		components.set(Pets.EGG_DATA, data());
		components.set(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA, PetEggItem.colors(data()));
	}

	@Override
	public void removeComponentsFromTag(ValueOutput out) {
		out.discard("egg");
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
