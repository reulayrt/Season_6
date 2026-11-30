package net.season6.backpack;

import io.netty.buffer.ByteBuf;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

/**
 * Decides, per player, whether the backpack panel is part of their inventory screen.
 *
 * During login (configuration phase) the server checks whether the client registered the hello channel, i.e.
 * whether it has this mod. If so the server sends a hello so the client knows the server has it too, and both
 * sides then add the backpack slots to that player's InventoryMenu. Vanilla clients (or clients with a different
 * protocol version, which use a different channel name) are left with the vanilla menu and use /backpack.
 */
public final class BackpackNetworking {
	/** Bump the channel name whenever the slot layout changes, so mismatched versions fall back to vanilla. */
	public static final Identifier HELLO_ID = Identifier.fromNamespaceAndPath(BackpackMod.MOD_ID, "hello_v2");

	/** Players whose client has the mod (server side). */
	private static final Set<UUID> MODDED_CLIENTS = ConcurrentHashMap.newKeySet();

	/** Whether the server we're connected to has the mod (client side). */
	public static volatile boolean clientEnabled = false;

	private BackpackNetworking() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundConfiguration().register(Hello.TYPE, Hello.CODEC);

		ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
			UUID id = handler.getOwner().id();
			if (ServerConfigurationNetworking.canSend(handler, Hello.TYPE)) {
				MODDED_CLIENTS.add(id);
				ServerConfigurationNetworking.send(handler, new Hello(1));
			} else {
				MODDED_CLIENTS.remove(id);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> MODDED_CLIENTS.remove(handler.player.getUUID()));
	}

	/** Whether this player's InventoryMenu should contain the backpack slots. */
	public static boolean shouldAddSlots(final Player owner) {
		if (owner.level().isClientSide()) {
			return clientEnabled;
		}
		return MODDED_CLIENTS.contains(owner.getUUID());
	}

	public record Hello(int version) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Hello> TYPE = new CustomPacketPayload.Type<>(HELLO_ID);
		public static final StreamCodec<ByteBuf, Hello> CODEC = ByteBufCodecs.VAR_INT.map(Hello::new, Hello::version);

		@Override
		public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
