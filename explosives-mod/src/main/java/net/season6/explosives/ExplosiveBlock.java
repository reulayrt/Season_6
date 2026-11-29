package net.season6.explosives;

import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jspecify.annotations.Nullable;

/**
 * A TNT-like block of a given tier. Extending TntBlock keeps every vanilla way of lighting TNT:
 * flint and steel, fire charges, redstone, fire spreading onto it, flaming arrows/projectiles, and
 * being caught in another explosion. {@code TntBlockMixin} reroutes TntBlock's static prime() here
 * so the primed entity carries this block's state (for rendering and for {@code PrimedTntMixin},
 * which swaps in the tier's explosion) and this tier's fuse.
 */
public class ExplosiveBlock extends TntBlock {
	private final ExplosiveTier tier;

	public ExplosiveBlock(ExplosiveTier tier, Properties properties) {
		super(properties);
		this.tier = tier;
	}

	public ExplosiveTier tier() {
		return tier;
	}

	/** TntBlock.prime for our blocks: same checks, sound and game event, our state and fuse. */
	public boolean prime(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity igniter) {
		if (!(level instanceof ServerLevel serverLevel) || !serverLevel.getGameRules().get(GameRules.TNT_EXPLODES)) {
			return false;
		}
		PrimedTnt primed = createPrimed(level, pos, state, igniter, tier.fuse());
		level.addFreshEntity(primed);
		level.playSound(null, primed.getX(), primed.getY(), primed.getZ(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, tier == ExplosiveTier.BOMB ? 0.5F : 1.0F);
		level.gameEvent(igniter, GameEvent.PRIME_FUSE, pos);
		return true;
	}

	public static PrimedTnt createPrimed(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity owner, int fuse) {
		PrimedTnt primed = new PrimedTnt(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, owner);
		primed.setBlockState(state);
		primed.setFuse(fuse);
		return primed;
	}

	/**
	 * Caught in another explosion: like TNT, light with a short random fuse. Overridden here (rather
	 * than wasExploded) because the state, with its facing, is still known.
	 */
	@Override
	protected void onExplosionHit(BlockState state, ServerLevel level, BlockPos pos, Explosion explosion, BiConsumer<ItemStack, BlockPos> onHit) {
		if (explosion.getBlockInteraction() == Explosion.BlockInteraction.TRIGGER_BLOCK) {
			return;
		}
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		if (level.getGameRules().get(GameRules.TNT_EXPLODES)) {
			PrimedTnt primed = createPrimed(level, pos, state, explosion.getIndirectSourceEntity(), 0);
			primed.setFuse(PrimedTnt.getRandomShortFuse(tier.fuse(), level.getRandom()));
			level.addFreshEntity(primed);
		}
	}

	@Override
	public void wasExploded(ServerLevel level, BlockPos pos, Explosion explosion) {
		// Priming happens in onExplosionHit; don't also spawn a vanilla TNT.
	}
}
