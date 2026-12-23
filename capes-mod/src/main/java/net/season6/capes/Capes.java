package net.season6.capes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Capes: a cape slot in the inventory and capes that give buffs while worn. Loot capes (common to epic) come from
 * chests, the dragon capes from the dragons mod's bosses (it gives {@code capes:<dragon>_cape} by id), the Dark Matter
 * Cape from the Ender Dragon Ascendant (the dragons mod gives it too).
 */
public final class Capes implements ModInitializer {
	public static final String MOD_ID = "capes";
	public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

	/** Client-only particles (the dragon capes' mist, flames, sparks, trails); never sent by the server. */
	public static final SimpleParticleType PUFF = particle("puff"), GLINT = particle("glint"), FLAME = particle("flame"), DOT = particle("dot"),
			ARC = particle("arc");

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	private static SimpleParticleType particle(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, id(name), FabricParticleTypes.simple(true));
	}

	@Override
	public void onInitialize() {
		for (CapeType c : CapeType.values()) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, c.itemId());
			Item.Properties props = new Item.Properties().setId(key).stacksTo(1);
			if (!c.rarity.fromLoot()) props = props.fireResistant();
			c.item = Registry.register(BuiltInRegistries.ITEM, key, new CapeItem(c, props));
		}
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("capes"), FabricCreativeModeTab.builder()
				.title(Component.translatable("itemGroup.capes"))
				.icon(() -> new ItemStack(CapeType.DARK_MATTER.item))
				.displayItems((params, out) -> {
					for (CapeType c : CapeType.values()) out.accept(c.item);
				}).build());
		CapeSlot.init();
		CapeBuffs.init();
		CapeLoot.init();
		CommandRegistrationCallback.EVENT.register((d, ctx, env) -> CapesCommand.register(d));
		LOG.info("Capes: {} capes ({} in chest loot)", CapeType.values().length, CapeType.LOOT.size());
	}
}
