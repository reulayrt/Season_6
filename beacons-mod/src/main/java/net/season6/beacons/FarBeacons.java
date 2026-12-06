package net.season6.beacons;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.season6.beacons.mixin.BeaconAccessor;

/**
 * Beacons whose range reaches past the area where their own chunk keeps ticking. A beacon only ticks
 * (and applies its effects) while a player is within simulation distance (16 chunks), so a 500-block
 * range would otherwise do nothing for players 300 blocks away. Every beacon with a big range is
 * remembered per dimension (saved with the world) and, every 4 s, applied from that record whenever its
 * own chunk isn't ticking. Records are dropped when the beacon is gone, unpowered or its beam blocked
 * (checked whenever its chunk is loaded) and refreshed by the beacon's own tick.
 */
public final class FarBeacons {
	/** Below this range the beacon's own tick covers everyone in range. */
	public static final int FAR_RANGE = 96;

	public record Far(BlockPos pos, int range, int levels, Holder<MobEffect> primary, Optional<Holder<MobEffect>> secondary) {
		public static final Codec<Far> CODEC = RecordCodecBuilder.create(i -> i.group(
				BlockPos.CODEC.fieldOf("pos").forGetter(Far::pos),
				Codec.INT.fieldOf("range").forGetter(Far::range),
				Codec.INT.fieldOf("levels").forGetter(Far::levels),
				BuiltInRegistries.MOB_EFFECT.holderByNameCodec().fieldOf("primary").forGetter(Far::primary),
				BuiltInRegistries.MOB_EFFECT.holderByNameCodec().optionalFieldOf("secondary").forGetter(Far::secondary)
		).apply(i, Far::new));
	}

	public static final AttachmentType<List<Far>> FAR = AttachmentRegistry.create(Beacons.id("far_beacons"),
			b -> b.persistent(Far.CODEC.listOf()).initializer(List::of));

	static void init() {}

	private static List<Far> list(ServerLevel level) {
		List<Far> l = level.getAttached(FAR);
		return l == null ? List.of() : l;
	}

	/** From a beacon's own effect tick: remember (or forget) it. */
	public static void record(ServerLevel level, BlockPos pos, int levels, Holder<MobEffect> primary, Holder<MobEffect> secondary, int range) {
		List<Far> old = list(level);
		List<Far> out = new ArrayList<>(old.size() + 1);
		for (Far f : old) if (!f.pos().equals(pos)) out.add(f);
		if (range >= FAR_RANGE && primary != null && levels > 0) {
			out.add(new Far(pos.immutable(), range, levels, primary, Optional.ofNullable(secondary)));
		} else if (out.size() == old.size()) {
			return; // nothing to forget
		}
		level.setAttached(FAR, List.copyOf(out));
	}

	/** Every 4 s (offset from the beacons' own 4 s tick): apply far beacons whose chunk isn't ticking. */
	public static void tick(ServerLevel level) {
		if (level.getGameTime() % 80 != 40) return;
		List<Far> list = list(level);
		if (list.isEmpty()) return;
		List<Far> keep = new ArrayList<>(list.size());
		for (Far f : list) {
			if (level.isLoaded(f.pos())) {
				if (!(level.getBlockEntity(f.pos()) instanceof BeaconBlockEntity beacon) || ((BeaconAccessor) beacon).beacons$levels() <= 0
						|| beacon.getBeamSections().isEmpty()) continue; // gone, unpowered or blocked
				keep.add(f);
				if (level.shouldTickBlocksAt(f.pos())) continue; // its own tick applies the effects
			} else {
				keep.add(f);
			}
			BeaconPower.apply(level, f.pos(), f.levels(), f.primary(), f.secondary().orElse(null), f.range());
		}
		if (keep.size() != list.size()) level.setAttached(FAR, List.copyOf(keep));
	}

	private FarBeacons() {}
}
