package net.season6.capes;

import net.minecraft.network.chat.TextColor;

/**
 * How rare a cape is. The four loot rarities come from chests ({@link CapeLoot}); legendary capes only from the dragon
 * bosses, the mythic one only from the Ender Dragon. Rarer capes give stronger buffs.
 */
public enum CapeRarity {
	COMMON("common", 0xFFFFFF),
	UNCOMMON("uncommon", 0x55FF55),
	RARE("rare", 0x55D7FF),
	EPIC("epic", 0xD070FF),
	LEGENDARY("legendary", 0xFFAA00),
	MYTHIC("mythic", 0xB45CFF);

	public final String id;
	public final TextColor color;

	CapeRarity(String id, int rgb) {
		this.id = id;
		this.color = TextColor.fromRgb(rgb);
	}

	public boolean fromLoot() {
		return ordinal() <= EPIC.ordinal();
	}

	public String key() {
		return "capes.rarity." + id;
	}
}
