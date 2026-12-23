package net.season6.dragons.arena;

import net.minecraft.network.chat.Component;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The six crystal trials of the Ender Dragon Ascendant's arena (1.19.0), one per pillar, each with its own colour (the
 * crystal, the pillar's bands, the trial's boss bar). Breaking a crystal starts its trial; while it runs the dragon can't
 * be hurt and no other crystal breaks.
 * <ul>
 * <li>Mob trials ({@link Kind#MOBS}): the crystal shatters at once and the trial's mobs pour out of rifts on the island,
 * without end, until the group has slain {@link #base} of them (more for bigger groups); then the rest vanish. The fight
 * goes on round them, and the dragon's attacks hurt them too.</li>
 * <li>{@link Kind#LEAP} (parkour) and {@link Kind#ARCHER} (targets): the crystal cracks and everyone still standing is
 * taken to a course out in the void while the dragon waits; finish in time and the crystal shatters, fail and it mends
 * (and you are back on the island floor with a debuff).</li>
 * </ul>
 */
public enum Trial {
	BONES("bones", Kind.MOBS, 0xEDEDED, BossEvent.BossBarColor.WHITE, DyeColor.WHITE, 20,
			new Spawn(EntityTypes.SKELETON, 70, false), new Spawn(EntityTypes.STRAY, 20, false), new Spawn(EntityTypes.BOGGED, 10, false)),
	LEAP("leap", Kind.LEAP, 0x4FC8FF, BossEvent.BossBarColor.BLUE, DyeColor.LIGHT_BLUE, 0),
	DEAD("dead", Kind.MOBS, 0x5FE04F, BossEvent.BossBarColor.GREEN, DyeColor.LIME, 25,
			new Spawn(EntityTypes.ZOMBIE, 55, false), new Spawn(EntityTypes.HUSK, 30, false), new Spawn(EntityTypes.ZOMBIE, 15, true)),
	EMBERS("embers", Kind.MOBS, 0xFF8A2A, BossEvent.BossBarColor.YELLOW, DyeColor.ORANGE, 15,
			new Spawn(EntityTypes.BLAZE, 45, false), new Spawn(EntityTypes.WITHER_SKELETON, 55, false)),
	ARCHER("archer", Kind.ARCHER, 0xFF4FD0, BossEvent.BossBarColor.PINK, DyeColor.MAGENTA, 10),
	RAID("raid", Kind.MOBS, 0xE0303A, BossEvent.BossBarColor.RED, DyeColor.RED, 16,
			new Spawn(EntityTypes.PILLAGER, 60, false), new Spawn(EntityTypes.VINDICATOR, 40, false));

	public enum Kind { MOBS, LEAP, ARCHER }

	/** One kind of mob a trial spawns, its weight, and whether it comes as a baby. */
	public record Spawn(EntityType<?> type, int weight, boolean baby) {}

	public final String id;
	public final Kind kind;
	/** Crystal tint, name colour, the light of its shattering. */
	public final int rgb;
	public final BossEvent.BossBarColor bar;
	/** The pillar's bands: concrete of this colour. */
	public final DyeColor dye;
	/** Mob trials: kills for one player; the archer: targets for one player. */
	public final int base;
	public final Spawn[] spawns;

	Trial(String id, Kind kind, int rgb, BossEvent.BossBarColor bar, DyeColor dye, int base, Spawn... spawns) {
		this.id = id;
		this.kind = kind;
		this.rgb = rgb;
		this.bar = bar;
		this.dye = dye;
		this.base = base;
		this.spawns = spawns;
	}

	/** Away from the fight: parkour or targets. */
	public boolean isolated() {
		return kind != Kind.MOBS;
	}

	public Block band() {
		return Blocks.CONCRETE.pick(dye);
	}

	public Component title() {
		return Component.translatable("dragons.trial." + id).withColor(rgb);
	}

	public static Trial byId(String id) {
		for (Trial t : values()) if (t.id.equals(id)) return t;
		return null;
	}
}
