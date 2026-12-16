package net.season6.dragons.mixin;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import net.fabricmc.loader.api.FabricLoader;

/** Patches for other mods ({@code mixin.<modid>}) only apply when that mod is loaded. */
public final class DragonsMixinPlugin implements IMixinConfigPlugin {
	private static final String PREFIX = "net.season6.dragons.mixin.";

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		String rest = mixinClassName.startsWith(PREFIX) ? mixinClassName.substring(PREFIX.length()) : mixinClassName;
		int dot = rest.indexOf('.');
		if (dot < 0 || rest.startsWith("client.")) return true;
		return FabricLoader.getInstance().isModLoaded(rest.substring(0, dot));
	}

	@Override
	public void onLoad(String mixinPackage) {}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
