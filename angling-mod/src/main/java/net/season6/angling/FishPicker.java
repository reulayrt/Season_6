package net.season6.angling;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/** Chooses which of a rod's fish took the bait, from the angling:fish registry. */
public final class FishPicker {
	/** What bit: the definition plus the exact stack (item / loot-filter catches) and the name to show. */
	public record Pick(FishDef def, ItemStack stack, Component name) {}

	public static Pick pick(ServerLevel level, FishingHook hook, ItemStack rod, RodType rodType, int hookLuck) {
		RandomSource random = level.getRandom();
		int lure = AnglingEnchants.level(level, rod, AnglingEnchants.LURE_OF_THE_DEEP);
		List<FishDef> candidates = new ArrayList<>();
		for (FishDef def : level.registryAccess().lookupOrThrow(Angling.FISH)) {
			if (def.rod().equals(rodType.itemId()) && installed(def) && matches(level, hook, def.conditions())) candidates.add(def);
		}
		for (int attempt = 0; attempt < 6 && !candidates.isEmpty(); attempt++) {
			FishDef def = weighted(candidates, lure, random);
			Pick pick = resolve(level, hook, rod, hookLuck, def);
			if (pick != null) return pick;
			candidates.remove(def); // e.g. a Fish of Thieves fish that doesn't bite here / in this weather
		}
		return null;
	}

	/** Items that only special rods catch (every loot_filter item): kept off the vanilla rod. */
	public static Set<Identifier> reserved(ServerLevel level) {
		Set<Identifier> out = new HashSet<>();
		for (FishDef def : level.registryAccess().lookupOrThrow(Angling.FISH)) def.lootFilter().ifPresent(f -> out.addAll(f.items()));
		return out;
	}

	private static FishDef weighted(List<FishDef> candidates, int lure, RandomSource random) {
		double total = 0;
		double[] w = new double[candidates.size()];
		for (int i = 0; i < w.length; i++) {
			FishDef def = candidates.get(i);
			w[i] = def.weight() * (def.weight() < 10 ? 1.0 + 0.3 * lure : 1.0); // Lure of the Deep favours rare fish
			total += w[i];
		}
		double r = random.nextDouble() * total;
		for (int i = 0; i < w.length; i++) {
			r -= w[i];
			if (r <= 0) return candidates.get(i);
		}
		return candidates.getLast();
	}

	private static Pick resolve(ServerLevel level, FishingHook hook, ItemStack rod, int hookLuck, FishDef def) {
		Component name = def.name().map(n -> (Component) Component.translatable(n)).orElse(null);
		if (def.lootFilter().isPresent()) {
			FishDef.LootFilter filter = def.lootFilter().get();
			ItemStack stack = rollFiltered(level, hook, rod, hookLuck, filter);
			return stack == null ? null : new Pick(def, stack, name != null ? name : stack.getHoverName());
		}
		if (def.item().isPresent()) {
			FishDef.ItemReward reward = def.item().get();
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(reward.id()), count(reward, level.getRandom()));
			return new Pick(def, stack, name != null ? name : stack.getHoverName());
		}
		if (def.entity().isPresent()) {
			Component entityName = BuiltInRegistries.ENTITY_TYPE.getValue(def.entity().get()).getDescription();
			return new Pick(def, ItemStack.EMPTY, name != null ? name : entityName);
		}
		return null;
	}

	/** Roll the table like vanilla fishing does until one of the filter's items comes out. */
	private static ItemStack rollFiltered(ServerLevel level, FishingHook hook, ItemStack rod, int hookLuck, FishDef.LootFilter filter) {
		ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE, filter.table());
		LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
		LootParams params = new LootParams.Builder(level)
				.withParameter(LootContextParams.ORIGIN, hook.position())
				.withParameter(LootContextParams.TOOL, rod)
				.withParameter(LootContextParams.THIS_ENTITY, hook)
				.withLuck(hookLuck + (hook.getPlayerOwner() != null ? hook.getPlayerOwner().getLuck() : 0))
				.create(LootContextParamSets.FISHING);
		for (int i = 0; i < 40; i++) {
			for (ItemStack stack : table.getRandomItems(params)) {
				if (filter.items().contains(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return stack;
			}
		}
		return null;
	}

	static int count(FishDef.ItemReward reward, RandomSource random) {
		return reward.max() <= reward.min() ? reward.min() : reward.min() + random.nextInt(reward.max() - reward.min() + 1);
	}

	private static boolean installed(FishDef def) {
		if (def.item().isPresent() && !BuiltInRegistries.ITEM.containsKey(def.item().get().id())) return false;
		if (def.entity().isPresent() && !BuiltInRegistries.ENTITY_TYPE.containsKey(def.entity().get())) return false;
		if (def.bucket().isPresent() && !BuiltInRegistries.ITEM.containsKey(def.bucket().get())) return false;
		if (def.lootFilter().isPresent() && def.lootFilter().get().items().stream().noneMatch(BuiltInRegistries.ITEM::containsKey)) return false;
		return def.item().isPresent() || def.entity().isPresent() || def.lootFilter().isPresent();
	}

	private static boolean matches(ServerLevel level, FishingHook hook, FishDef.Conditions c) {
		BlockPos pos = hook.blockPosition();
		boolean lava = level.getFluidState(pos).is(FluidTags.LAVA) || level.getFluidState(pos.below()).is(FluidTags.LAVA);
		if (c.fluid().equals("lava") != lava) return false;
		Holder<Biome> biome = level.getBiome(pos);
		if (!c.biomes().isEmpty() && c.biomes().stream().noneMatch(b -> biomeIs(biome, b))) return false;
		if (c.notBiomes().stream().anyMatch(b -> biomeIs(biome, b))) return false;
		if (c.weather().isPresent()) {
			boolean ok = switch (c.weather().get()) {
				case "thunder" -> level.isThundering();
				case "rain" -> level.isRaining();
				case "clear" -> !level.isRaining();
				default -> true;
			};
			if (!ok) return false;
		}
		if (c.time().isPresent()) {
			boolean day = level.isBrightOutside();
			if (c.time().get().equals("day") != day) return false;
		}
		return true;
	}

	private static boolean biomeIs(Holder<Biome> biome, String spec) {
		if (spec.startsWith("#")) return biome.is(TagKey.create(Registries.BIOME, Identifier.parse(spec.substring(1))));
		return biome.is(ResourceKey.create(Registries.BIOME, Identifier.parse(spec)));
	}

	private FishPicker() {}
}
