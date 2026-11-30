package net.season6.angling;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.LootTable;

/** The special rods. Each has its own extras table (junk + treasure, no fish): data/angling/loot_table/gameplay/<id>_extras.json. */
public enum RodType {
	FRESHWATER("freshwater_rod", 128, false),
	REEF("reef_rod", 192, false),
	DEEP_SEA("deep_sea_rod", 320, false),
	MAGMA("magma_rod", 512, true);

	public final String id;
	public final int durability;
	/** Fishes in lava (the bobber floats on lava instead of sinking). */
	public final boolean lava;
	public final ResourceKey<LootTable> extras;

	RodType(String id, int durability, boolean lava) {
		this.id = id;
		this.durability = durability;
		this.lava = lava;
		this.extras = ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, Angling.id("gameplay/" + id + "_extras"));
	}

	public Identifier itemId() {
		return Angling.id(id);
	}
}
