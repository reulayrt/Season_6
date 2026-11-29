package net.season6.mixin;

import java.util.List;
import java.util.Set;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Only applies a mod-compat mixin when the mod it patches is installed. */
public class Season6MixinPlugin implements IMixinConfigPlugin {
	private static final String PKG = "net.season6.mixin.";

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		if (mixinClassName.startsWith(PKG + "seaworthy.")) {
			return FabricLoader.getInstance().isModLoaded("seaworthyboats");
		}
		if (mixinClassName.startsWith(PKG + "client.iris.")) {
			return FabricLoader.getInstance().isModLoaded("iris");
		}
		if (mixinClassName.startsWith(PKG + "disasterpiece.")) {
			return FabricLoader.getInstance().isModLoaded("disasterpiece");
		}
		return true;
	}

	@Override public void onLoad(String mixinPackage) {}
	@Override public String getRefMapperConfig() { return null; }
	@Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
	@Override public List<String> getMixins() { return null; }
	@Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
	@Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
