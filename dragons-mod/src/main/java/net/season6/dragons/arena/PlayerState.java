package net.season6.dragons.arena;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;

/** Per-player arena state, as Fabric attachments. */
public final class PlayerState {
	/** Where a player entering a gate is sent back to (in front of the gate). Saved, so a player who logs out in an arena comes back out. */
	public record Return(ResourceKey<Level> dim, Vec3 pos, float yaw) {
		public static final Codec<Return> CODEC = RecordCodecBuilder.create(i -> i.group(
				Level.RESOURCE_KEY_CODEC.fieldOf("dim").forGetter(Return::dim),
				Vec3.CODEC.fieldOf("pos").forGetter(Return::pos),
				Codec.FLOAT.fieldOf("yaw").forGetter(Return::yaw)
		).apply(i, Return::new));
	}

	public static final AttachmentType<Return> RETURN = AttachmentRegistry.create(Dragons.id("return"),
			b -> b.persistent(Return.CODEC));

	/** Downed in a fight: crawls, can't fight, can't be hurt, waits for a teammate. Synced so every client draws the crawl pose. */
	public static final AttachmentType<Boolean> DOWNED = AttachmentRegistry.create(Dragons.id("downed"),
			b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	public static boolean isDowned(Player p) {
		return Boolean.TRUE.equals(p.getAttached(DOWNED));
	}

	public static void init() {}

	private PlayerState() {}
}
