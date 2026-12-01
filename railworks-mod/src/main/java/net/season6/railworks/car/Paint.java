package net.season6.railworks.car;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.BlockState;
import net.season6.railworks.Railworks;
import net.season6.railworks.block.PaintedBodyBlock;

/**
 * Livery of a train car: a body colour and a trim colour, each "none" (the car's own look) or one of
 * the 16 dyes. Right-click a car with a dye = body, sneak + right-click = trim, water bucket = clean.
 * Saved on the car and synced to clients (attachments); the body model block has matching parts.
 */
public enum Paint implements StringRepresentable {
	NONE("none"), WHITE("white"), ORANGE("orange"), MAGENTA("magenta"), LIGHT_BLUE("light_blue"), YELLOW("yellow"),
	LIME("lime"), PINK("pink"), GRAY("gray"), LIGHT_GRAY("light_gray"), CYAN("cyan"), PURPLE("purple"), BLUE("blue"),
	BROWN("brown"), GREEN("green"), RED("red"), BLACK("black");

	public static final AttachmentType<Byte> BODY = AttachmentRegistry.create(Railworks.id("paint_body"),
			b -> b.persistent(Codec.BYTE).syncWith(ByteBufCodecs.BYTE, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Byte> TRIM = AttachmentRegistry.create(Railworks.id("paint_trim"),
			b -> b.persistent(Codec.BYTE).syncWith(ByteBufCodecs.BYTE, AttachmentSyncPredicate.all()));

	private final String name;

	Paint(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	public static Paint of(DyeColor dye) {
		return values()[dye.getId() + 1];
	}

	public static Paint get(AbstractMinecart cart, AttachmentType<Byte> part) {
		Byte value = cart.getAttached(part);
		return value == null || value < 0 || value >= values().length ? NONE : values()[value];
	}

	public static void set(AbstractMinecart cart, AttachmentType<Byte> part, Paint paint) {
		if (paint == NONE) cart.removeAttached(part);
		else cart.setAttached(part, (byte) paint.ordinal());
	}

	/** The car's colours on its body model block. */
	public static BlockState apply(AbstractMinecart cart, BlockState state) {
		return state.setValue(PaintedBodyBlock.BODY, get(cart, BODY)).setValue(PaintedBodyBlock.TRIM, get(cart, TRIM));
	}

	/** Loads the class so the attachment types are registered at mod init. */
	public static void init() {}
}
