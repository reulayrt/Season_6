package net.season6.angling;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.season6.angling.well.LiveWellEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * Hands out a landed catch. Item catches fly to the player like vanilla fishing. Live catches are
 * yanked out of the water toward the player; in a boat they give their boat_items instead.
 * Trophy Hunter: chance of an extra fish, or the trophy items on top of a live catch.
 */
public final class Rewards {
	public static void deliver(ServerLevel level, ServerPlayer player, FishingHook hook, ItemStack rod, FishPicker.Pick pick, RodType rodType) {
		RandomSource random = level.getRandom();
		FishDef def = pick.def();
		int trophy = AnglingEnchants.level(level, rod, AnglingEnchants.TROPHY_HUNTER);
		boolean bonus = random.nextFloat() < 0.15F * trophy;
		boolean inBoat = player.getVehicle() instanceof AbstractBoat;

		if (def.live() && !(inBoat && !def.boatItems().isEmpty())) {
			Entity caught = spawnLive(level, player, hook, def);
			// Standing on a boat with a Live Well: the catch goes in the tank instead of drying out on deck.
			LiveWellEntity well = caught != null ? LiveWellEntity.standingOn(player) : null;
			if (well != null && well.full()) {
				player.sendSystemMessage(Component.translatable("angling.well.full").withStyle(ChatFormatting.RED));
				yank(caught, player);
			} else if (well != null && well.store(level, caught)) {
				player.sendSystemMessage(Component.translatable("angling.well.stored", pick.name(), well.count(), LiveWellEntity.CAPACITY).withStyle(ChatFormatting.AQUA));
			} else if (caught != null) {
				yank(caught, player);
			}
			if (bonus) giveItems(level, player, hook, def.boatItems(), rodType);
		} else if (def.live()) {
			giveItems(level, player, hook, def.boatItems(), rodType);
			if (bonus) giveItems(level, player, hook, def.boatItems(), rodType);
		} else {
			ItemStack stack = pick.stack().copy();
			if (bonus) stack.grow(1);
			fling(level, player, hook, stack, rodType);
			player.awardStat(Stats.FISH_CAUGHT, 1);
		}
		int stars = def.difficulty().stars();
		level.addFreshEntity(new ExperienceOrb(level, player.getX(), player.getY() + 0.5, player.getZ() + 0.5, 2 * stars + random.nextInt(5)));
	}

	private static void giveItems(ServerLevel level, ServerPlayer player, FishingHook hook, List<FishDef.ItemReward> items, RodType rodType) {
		for (FishDef.ItemReward reward : items) {
			Item item = BuiltInRegistries.ITEM.getValue(reward.id());
			int count = FishPicker.count(reward, level.getRandom());
			if (count > 0 && BuiltInRegistries.ITEM.containsKey(reward.id())) fling(level, player, hook, new ItemStack(item, count), rodType);
		}
	}

	/** Like vanilla: the stack flies from the bobber to the player. Lava catches can't burn on the way. */
	static void fling(ServerLevel level, ServerPlayer player, FishingHook hook, ItemStack stack, RodType rodType) {
		if (stack.isEmpty()) return;
		double y = hook.getY() + (rodType.lava ? 0.6 : 0.0);
		ItemEntity item = new ItemEntity(level, hook.getX(), y, hook.getZ(), stack);
		double dx = player.getX() - hook.getX(), dy = player.getY() - y, dz = player.getZ() - hook.getZ();
		item.setDeltaMovement(dx * 0.1, dy * 0.1 + Math.sqrt(Math.sqrt(dx * dx + dy * dy + dz * dz)) * 0.08, dz * 0.1);
		if (rodType.lava) fireproof(item);
		level.addFreshEntity(item);
	}

	public static void fireproof(ItemEntity item) {
		item.setInvulnerable(true);
		item.clearFire();
	}

	/** Spawn the creature at the bobber (from its bucket when given, to keep its size/variant). */
	private static Entity spawnLive(ServerLevel level, ServerPlayer player, FishingHook hook, FishDef def) {
		EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(def.entity().get());
		BlockPos pos = hook.blockPosition();
		Entity entity = null;
		if (def.bucket().isPresent() && BuiltInRegistries.ITEM.getValue(def.bucket().get()) instanceof BucketItem bucket) {
			bucket.checkExtraContent(player, level, new ItemStack(bucket), pos);
			List<? extends Entity> found = level.getEntities(type, new AABB(pos).inflate(3), e -> e.tickCount == 0);
			if (!found.isEmpty()) entity = found.getFirst();
		}
		if (entity == null) entity = type.spawn(level, pos, EntitySpawnReason.TRIGGERED);
		return entity;
	}

	/** Pull the creature out of the water toward the player. */
	private static void yank(Entity entity, ServerPlayer player) {
		double dx = player.getX() - entity.getX(), dy = player.getY() - entity.getY(), dz = player.getZ() - entity.getZ();
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		entity.setDeltaMovement(dx * 0.12, dy * 0.12 + Math.sqrt(dist) * 0.12, dz * 0.12);
		entity.hurtMarked = true;
	}

	private Rewards() {}
}
