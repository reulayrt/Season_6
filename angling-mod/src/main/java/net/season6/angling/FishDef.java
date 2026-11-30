package net.season6.angling;

import java.util.List;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

/**
 * One catchable fish for a special rod, loaded from data/<ns>/angling/fish/*.json (dynamic
 * registry angling:fish). Everything is referenced by id so a fish from a mod that isn't installed is
 * simply skipped (FishPicker checks the ids exist).
 *
 * Exactly one way to produce the catch:
 *   item         a plain item stack (Raw Catfish, Blobfish, a bucket of Terrapin, ...)
 *   loot_filter  roll a loot table until one of these items comes out (Fish of Thieves fish: keeps
 *                its own biome / weather / variant rules)
 *   entity       a live creature yanked out of the water (big catches); with "bucket" it is spawned
 *                from that bucket item instead (keeps size/variant data, e.g. Large Catfish)
 * boat_items are given instead of a live creature when the player is in a boat (and as Trophy
 * Hunter bonus on land).
 */
public record FishDef(Identifier rod, int weight, Optional<String> name, Optional<ItemReward> item,
		Optional<LootFilter> lootFilter, Optional<Identifier> entity, Optional<Identifier> bucket,
		List<ItemReward> boatItems, Difficulty difficulty, Conditions conditions) {

	public static final Codec<FishDef> CODEC = RecordCodecBuilder.create(i -> i.group(
			Identifier.CODEC.fieldOf("rod").forGetter(FishDef::rod),
			Codec.INT.optionalFieldOf("weight", 10).forGetter(FishDef::weight),
			Codec.STRING.optionalFieldOf("name").forGetter(FishDef::name),
			ItemReward.CODEC.optionalFieldOf("item").forGetter(FishDef::item),
			LootFilter.CODEC.optionalFieldOf("loot_filter").forGetter(FishDef::lootFilter),
			Identifier.CODEC.optionalFieldOf("entity").forGetter(FishDef::entity),
			Identifier.CODEC.optionalFieldOf("bucket").forGetter(FishDef::bucket),
			ItemReward.CODEC.listOf().optionalFieldOf("boat_items", List.of()).forGetter(FishDef::boatItems),
			Difficulty.CODEC.fieldOf("difficulty").forGetter(FishDef::difficulty),
			Conditions.CODEC.optionalFieldOf("conditions", Conditions.ANY).forGetter(FishDef::conditions)
	).apply(i, FishDef::new));

	/** A live creature comes out (big catch). */
	public boolean live() {
		return entity.isPresent();
	}

	public record ItemReward(Identifier id, int min, int max) {
		public static final Codec<ItemReward> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("id").forGetter(ItemReward::id),
				Codec.INT.optionalFieldOf("min", 1).forGetter(ItemReward::min),
				Codec.INT.optionalFieldOf("max", 1).forGetter(ItemReward::max)
		).apply(i, ItemReward::new));
	}

	public record LootFilter(Identifier table, List<Identifier> items) {
		public static final Codec<LootFilter> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("table").forGetter(LootFilter::table),
				Identifier.CODEC.listOf().fieldOf("items").forGetter(LootFilter::items)
		).apply(i, LootFilter::new));
	}

	/**
	 * Reel fight: fill the bar (each click adds 1/clicks, more with Strong Reel) while it drains by
	 * `drain` of the bar per second, before `seconds` run out. stars (1-6) is what the HUD shows.
	 */
	public record Difficulty(int stars, int clicks, float drain, float seconds) {
		public static final Codec<Difficulty> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("stars").forGetter(Difficulty::stars),
				Codec.INT.fieldOf("clicks").forGetter(Difficulty::clicks),
				Codec.FLOAT.fieldOf("drain").forGetter(Difficulty::drain),
				Codec.FLOAT.fieldOf("seconds").forGetter(Difficulty::seconds)
		).apply(i, Difficulty::new));
	}

	/**
	 * Where it bites. biomes / not_biomes: ids or #tags at the hook. weather: rain | thunder | clear.
	 * time: day | night. fluid: water (default) | lava.
	 */
	public record Conditions(List<String> biomes, List<String> notBiomes, Optional<String> weather,
			Optional<String> time, String fluid) {
		public static final Conditions ANY = new Conditions(List.of(), List.of(), Optional.empty(), Optional.empty(), "water");
		public static final Codec<Conditions> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.listOf().optionalFieldOf("biomes", List.of()).forGetter(Conditions::biomes),
				Codec.STRING.listOf().optionalFieldOf("not_biomes", List.of()).forGetter(Conditions::notBiomes),
				Codec.STRING.optionalFieldOf("weather").forGetter(Conditions::weather),
				Codec.STRING.optionalFieldOf("time").forGetter(Conditions::time),
				Codec.STRING.optionalFieldOf("fluid", "water").forGetter(Conditions::fluid)
		).apply(i, Conditions::new));
	}
}
