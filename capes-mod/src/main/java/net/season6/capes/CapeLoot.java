package net.season6.capes;

import java.util.Set;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;

/**
 * Loot capes in chests: every chest loot table ({@code chests/...}, any mod's) gets one extra pool with a
 * {@link Tier#chance} of a cape, its rarity weighted by how hard the structure is, then any cape of that rarity
 * equally likely. Not the spawn bonus chest, the jungle temple's arrow dispenser or the trial chamber vaults' sub
 * tables (the vault's own reward table rolls once).
 */
public final class CapeLoot {
	/** Chance of a cape per chest, and rarity weights (common, uncommon, rare, epic). */
	public enum Tier {
		LOW(0.025F, 70, 25, 5, 0),
		MID(0.05F, 45, 33, 18, 4),
		HIGH(0.08F, 20, 33, 32, 15);

		public final float chance;
		private final int[] weights;

		Tier(float chance, int... weights) {
			this.chance = chance;
			this.weights = weights;
		}

		public int weight(CapeRarity r) {
			return r.fromLoot() ? weights[r.ordinal()] : 0;
		}
	}

	private static final Set<String> HIGH = Set.of("chests/bastion_treasure", "chests/end_city_treasure", "chests/ancient_city",
			"chests/woodland_mansion", "chests/stronghold_library", "chests/trial_chambers/reward_ominous");
	private static final Set<String> MID = Set.of("chests/simple_dungeon", "chests/desert_pyramid", "chests/jungle_temple",
			"chests/nether_bridge", "chests/bastion_other", "chests/bastion_bridge", "chests/bastion_hoglin_stable", "chests/buried_treasure",
			"chests/shipwreck_treasure", "chests/stronghold_corridor", "chests/stronghold_crossing", "chests/pillager_outpost",
			"chests/trial_chambers/reward");
	private static final Set<String> NONE = Set.of("chests/spawn_bonus_chest", "chests/jungle_temple_dispenser",
			"chests/trial_chambers/reward_common", "chests/trial_chambers/reward_rare", "chests/trial_chambers/reward_unique",
			"chests/trial_chambers/reward_ominous_common", "chests/trial_chambers/reward_ominous_rare", "chests/trial_chambers/reward_ominous_unique");

	private CapeLoot() {
	}

	/** Which tier a loot table path is, or null for none. Unknown chests (villages, mineshafts, mods' chests) are low. */
	public static Tier tierOf(String path) {
		if (!path.startsWith("chests/") || NONE.contains(path)) return null;
		if (HIGH.contains(path)) return Tier.HIGH;
		if (MID.contains(path)) return Tier.MID;
		return Tier.LOW;
	}

	static void init() {
		LootTableEvents.MODIFY.register((key, builder, source, registries) -> {
			Tier tier = tierOf(key.identifier().getPath());
			if (tier == null) return;
			builder.withPool(pool(tier));
		});
	}

	static LootPool.Builder pool(Tier tier) {
		LootPool.Builder pool = LootPool.lootPool().setRolls(ConstantValue.exactly(1.0F)).when(LootItemRandomChanceCondition.randomChance(tier.chance));
		for (CapeType c : CapeType.LOOT) {
			// 60 splits evenly over 5 or 3 capes of a rarity
			int w = (int) (tier.weight(c.rarity) * 60 / CapeType.countOf(c.rarity));
			if (w > 0) pool.add(LootItem.lootTableItem(c.item).setWeight(w));
		}
		return pool;
	}
}
