package net.season6.angling.mixin;

import java.util.Set;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.season6.angling.AnglingRodItem;
import net.season6.angling.FishPicker;
import net.season6.angling.Fights;
import net.season6.angling.RodType;
import net.season6.angling.Rewards;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Special rods on the vanilla fishing hook. WrapOperation/Inject (not Redirect) so it chains with
 * Fish of Thieves, which patches the same methods (bait, shoals).
 */
@Mixin(FishingHook.class)
public abstract class FishingHookMixin {
	@Shadow private int nibble;
	@Shadow private int luck;
	@Shadow private Entity hookedIn;

	@Shadow public abstract Player getPlayerOwner();

	/** Vanilla only keeps the line out for minecraft:fishing_rod (26.2: ItemStack.is(Object)). */
	@WrapOperation(method = "shouldStopFishing", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;is(Ljava/lang/Object;)Z"))
	private boolean angling$specialRodsKeepTheLine(ItemStack stack, Object item, Operation<Boolean> original) {
		return original.call(stack, item) || stack.getItem() instanceof AnglingRodItem;
	}

	/** Magma rod: lava counts as water for the bobber (floats, bobs, bites, open-water checks). */
	@WrapOperation(method = {"tick", "getOpenWaterTypeForBlock"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/material/FluidState;is(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean angling$lavaIsWater(FluidState fluid, TagKey<Fluid> tag, Operation<Boolean> original) {
		if (original.call(fluid, tag)) return true;
		return tag == FluidTags.WATER && fluid.is(FluidTags.LAVA) && angling$lavaRod();
	}

	/** While a reel fight runs the bite is held (vanilla would let the fish swim off when the nibble ends). */
	@Inject(method = "catchingFish", at = @At("HEAD"), cancellable = true)
	private void angling$holdTheBite(BlockPos pos, CallbackInfo ci) {
		if (Fights.isFighting((FishingHook) (Object) this)) ci.cancel();
	}

	/** Reeling in on a bite with a special rod: one of its fish → reel fight (hook stays out); else vanilla extras. */
	@Inject(method = "retrieve", at = @At("HEAD"), cancellable = true)
	private void angling$reelFight(ItemStack rod, CallbackInfoReturnable<Integer> cir) {
		FishingHook self = (FishingHook) (Object) this;
		if (self.level().isClientSide() || !(rod.getItem() instanceof AnglingRodItem item) || !(getPlayerOwner() instanceof ServerPlayer player)) return;
		if (Fights.isFighting(self)) {
			cir.setReturnValue(0);
			return;
		}
		if (hookedIn != null || nibble <= 0) return;
		if (Fights.tryStart(player, self, rod, item.type(), luck)) cir.setReturnValue(0);
	}

	/** Special rods roll their own extras table (junk + treasure + books, no vanilla fish). */
	@WrapOperation(method = "retrieve", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/ReloadableServerRegistries$Holder;getLootTable(Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/world/level/storage/loot/LootTable;"))
	private LootTable angling$extrasTable(ReloadableServerRegistries.Holder holder, ResourceKey<LootTable> key, Operation<LootTable> original,
			@Local(argsOnly = true) ItemStack rod) {
		RodType type = AnglingRodItem.typeOf(rod);
		return original.call(holder, type != null && key == BuiltInLootTables.FISHING ? type.extras : key);
	}

	/** Other rods (the vanilla rod) never land fish reserved for special rods (Fish of Thieves): re-roll. */
	@WrapOperation(method = "retrieve", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
	private ObjectArrayList<ItemStack> angling$vanillaRodVanillaFish(LootTable table, LootParams params, Operation<ObjectArrayList<ItemStack>> original,
			@Local(argsOnly = true) ItemStack rod) {
		ObjectArrayList<ItemStack> out = original.call(table, params);
		if (AnglingRodItem.typeOf(rod) != null || !(((FishingHook) (Object) this).level() instanceof ServerLevel level)) return out;
		Set<Identifier> reserved = FishPicker.reserved(level);
		if (reserved.isEmpty()) return out;
		for (int i = 0; i < 12 && angling$hasReserved(out, reserved); i++) out = original.call(table, params);
		out.removeIf(stack -> reserved.contains(BuiltInRegistries.ITEM.getKey(stack.getItem())));
		return out;
	}

	/** Magma rod extras come out of lava: don't let them burn on the way to the player. */
	@WrapOperation(method = "retrieve", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private boolean angling$fireproofCatch(Level level, Entity entity, Operation<Boolean> original, @Local(argsOnly = true) ItemStack rod) {
		RodType type = AnglingRodItem.typeOf(rod);
		if (type != null && type.lava && entity instanceof ItemEntity item) {
			item.setPos(item.getX(), item.getY() + 0.6, item.getZ());
			Rewards.fireproof(item);
		}
		return original.call(level, entity);
	}

	private boolean angling$lavaRod() {
		Player owner = getPlayerOwner();
		if (owner == null) return false;
		RodType main = AnglingRodItem.typeOf(owner.getMainHandItem());
		RodType off = AnglingRodItem.typeOf(owner.getOffhandItem());
		return (main != null && main.lava) || (main == null && off != null && off.lava);
	}

	private static boolean angling$hasReserved(ObjectArrayList<ItemStack> stacks, Set<Identifier> reserved) {
		for (ItemStack stack : stacks) if (reserved.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return true;
		return false;
	}
}
