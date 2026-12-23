package net.season6.dragons.world;

import com.mojang.serialization.Codec;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.minecraft.world.level.levelgen.Heightmap;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.block.FogGateBlock;

/**
 * The way to the Ender Dragon Ascendant (1.17.0): once the vanilla Ender Dragon has died in a world (the first kill),
 * an arch of obsidian and purpur with the golden mist stands on the End's main island, {@link #X} blocks east of the
 * exit portal and facing it. The vanilla fight itself is untouched: anyone can go to the End and beat the dragon as
 * always. Only a player who has beaten Glacius, Vorgrath and Mythrax can open the mist ({@code arena.Fights}); anyone
 * may follow them in while the fog gathers.
 * <p>
 * Placed by {@code mixin.EnderDragonFightMixin} when the dragon dies, and checked every 5 s for worlds whose dragon died
 * before 1.17.0 (only while that part of the island is loaded). Placed once per world ({@link #PLACED}, saved with the
 * End); broken or not, it isn't put back.
 */
public final class EnderGate {
	/** The arch's middle: on the main island east of the exit portal (0, 0). */
	public static final int X = 20, Z = 0;
	/** Saved on the End: the gate has been placed. */
	public static final AttachmentType<Boolean> PLACED = AttachmentRegistry.create(Dragons.id("ender_gate"), b -> b.persistent(Codec.BOOL));

	private EnderGate() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(EnderGate::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 100 != 17) return;
		ServerLevel end = server.getLevel(Level.END);
		if (end == null || Boolean.TRUE.equals(end.getAttached(PLACED))) return;
		EnderDragonFight fight = end.getDragonFight();
		if (fight == null || !fight.hasPreviouslyKilledDragon()) return;
		if (!end.hasChunk(X >> 4, Z >> 4)) return;
		place(end);
	}

	/** The vanilla dragon has just died. */
	public static void dragonKilled(ServerLevel end) {
		if (end.dimension() != Level.END || Boolean.TRUE.equals(end.getAttached(PLACED))) return;
		place(end);
	}

	/** Builds the arch with the mist in it (5 wide, 6 high), facing west to the exit portal. */
	public static void place(ServerLevel end) {
		end.setAttached(PLACED, true);
		// load (or generate) the island under the arch first: from the console or a far-off player it may not be loaded
		for (int cz = (Z - 4) >> 4; cz <= (Z + 4) >> 4; cz++)
			for (int cx = (X - 2) >> 4; cx <= (X + 2) >> 4; cx++) end.getChunk(cx, cz);
		int ground = Integer.MIN_VALUE;
		for (int dx = -1; dx <= 1; dx++)
			for (int dz = -4; dz <= 4; dz++)
				ground = Math.max(ground, end.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X + dx, Z + dz));
		if (ground <= end.getMinY() + 1) ground = 64; // no island here (a strange End): stand it in the air on its platform
		BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState(), crying = Blocks.CRYING_OBSIDIAN.defaultBlockState(),
				purpur = Blocks.PURPUR_BLOCK.defaultBlockState(), pillar = Blocks.PURPUR_PILLAR.defaultBlockState(),
				bricks = Blocks.END_STONE_BRICKS.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
		BlockState rod = Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int y0 = ground;
		// a paved footing, filled down to the ground so it doesn't float
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				boolean edge = Math.abs(dz) == 4 || Math.abs(dx) == 2;
				set(end, p.set(X + dx, y0 - 1, Z + dz), edge ? obsidian : bricks);
				for (int y = y0 - 2; y >= y0 - 8; y--) {
					p.set(X + dx, y, Z + dz);
					if (!end.getBlockState(p).isAir()) break;
					set(end, p, Blocks.END_STONE.defaultBlockState());
				}
				for (int y = y0; y <= y0 + 8; y++) set(end, p.set(X + dx, y, Z + dz), air);
			}
		}
		// the arch: obsidian posts banded with crying obsidian, a purpur lintel, a crying keystone, end rods on top
		for (int y = y0; y <= y0 + 6; y++) {
			BlockState post = y % 2 == 0 ? obsidian : crying;
			set(end, p.set(X, y, Z - 3), y == y0 + 6 ? purpur : post);
			set(end, p.set(X, y, Z + 3), y == y0 + 6 ? purpur : post);
		}
		for (int dz = -2; dz <= 2; dz++) set(end, p.set(X, y0 + 6, Z + dz), dz == 0 ? crying : pillar);
		set(end, p.set(X, y0 + 7, Z), purpur);
		set(end, p.set(X, y0 + 7, Z - 3), rod);
		set(end, p.set(X, y0 + 7, Z + 3), rod);
		// the mist
		BlockState mist = FogGateBlock.state(DragonKind.ENDER, Direction.WEST);
		for (int dz = -2; dz <= 2; dz++)
			for (int y = y0; y < y0 + 6; y++) set(end, p.set(X, y, Z + dz), mist);
		Dragons.LOG.info("Dragons: the Ender Dragon Ascendant's gate stands in the End at {} {} {}", X, y0, Z);
		for (net.minecraft.server.level.ServerPlayer pl : end.players())
			pl.sendSystemMessage(net.minecraft.network.chat.Component.translatable("dragons.ender.gate_rises").withStyle(net.minecraft.ChatFormatting.GOLD));
	}

	private static void set(ServerLevel level, BlockPos p, BlockState s) {
		level.setBlock(p, s, Block.UPDATE_ALL);
	}
}
