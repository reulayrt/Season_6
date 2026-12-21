package net.season6.dragons;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.season6.dragons.arena.ArenaLayout;
import net.season6.dragons.arena.AshArena;
import net.season6.dragons.arena.FrostArena;
import net.season6.dragons.arena.StormArena;
import net.season6.dragons.arena.VoidArena;
import net.season6.dragons.boss.DragonBoss;

/**
 * The dragon bosses. Each one has its own arena dimension ({@code dragons:<id>_arena}, datapack JSON), arena layout,
 * boss entity, egg and "defeated" advancement ({@code dragons:defeated/<id>}). Display names are in the lang file
 * ({@code entity.dragons.<id>} and {@code boss.dragons.<id>.epithet}).
 */
public enum DragonKind implements StringRepresentable {
	GLACIUS("glacius", 0x9FD8FF, BossEvent.BossBarColor.BLUE, FrostArena::new),
	VORGRATH("vorgrath", 0xFF7A2E, BossEvent.BossBarColor.RED, AshArena::new),
	MYTHRAX("mythrax", 0xFFE14A, BossEvent.BossBarColor.YELLOW, StormArena::new),
	/**
	 * 1.17.0: the Ender Dragon's super form. Its gate stands on the End's main island once the vanilla dragon has died, and
	 * only a player who has beaten the three others ({@link #ELEMENTAL}) can open it. No lair, no map.
	 */
	ENDER("ender", 0xB57BFF, BossEvent.BossBarColor.PURPLE, VoidArena::new);

	/** The three elemental dragons: beating all of them opens the Ender Dragon's gate and earns the guaranteed legendary. */
	public static final java.util.List<DragonKind> ELEMENTAL = java.util.List.of(GLACIUS, VORGRATH, MYTHRAX);

	public final String id;
	/** Title colour (boss name, egg name). */
	public final int color;
	public final BossEvent.BossBarColor barColor;
	private final Supplier<ArenaLayout> layoutFactory;
	private ArenaLayout layout;

	/** Set by {@link Dragons} at registration. */
	EntityType<? extends DragonBoss> type;
	Item egg;
	Block gate;

	DragonKind(String id, int color, BossEvent.BossBarColor barColor, Supplier<ArenaLayout> layout) {
		this.id = id;
		this.color = color;
		this.barColor = barColor;
		this.layoutFactory = layout;
	}

	public ResourceKey<Level> arena() {
		return ResourceKey.create(Registries.DIMENSION, Dragons.id(id + "_arena"));
	}

	public ArenaLayout layout() {
		if (layout == null) layout = layoutFactory.get();
		return layout;
	}

	public EntityType<? extends DragonBoss> type() {
		return type;
	}

	public Item egg() {
		return egg;
	}

	/** {@code dragons:<id>_fog_gate}. */
	public Block gate() {
		return gate;
	}

	/** Found through a lair in the world (with a map); the Ender Dragon's gate is in the End instead. */
	public boolean hasLair() {
		return this != ENDER;
	}

	public Identifier defeatAdvancement() {
		return Dragons.id("defeated/" + id);
	}

	public Component bossName() {
		return Component.translatable("entity.dragons." + id);
	}

	public Component epithet() {
		return Component.translatable("boss.dragons." + id + ".epithet");
	}

	/** "Glacius, Dragon of Frost" (boss bar). */
	public Component fullName() {
		return Component.translatable("boss.dragons." + id + ".full");
	}

	public static DragonKind byArena(ResourceKey<Level> dim) {
		for (DragonKind k : values()) if (k.arena().equals(dim)) return k;
		return null;
	}

	public static boolean isArena(Level level) {
		return level != null && byArena(level.dimension()) != null;
	}

	@Override
	public String getSerializedName() {
		return id;
	}
}
