package net.season6.capes.client;

import java.lang.reflect.Method;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.season6.capes.Capes;

/**
 * Render layer for the cape particles (copied from the dragons mod): vanilla's translucent particle pipeline without
 * writing depth, so a faded puff near the camera doesn't hide the trail behind it. Vanilla's layer while an Iris shader
 * pack is on (Iris has no program for our pipeline).
 */
public final class SoftLayer {
	private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
			.withLocation(Capes.id("pipeline/soft_particle"))
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
			.build());
	private static final SingleQuadParticle.Layer LAYER = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, PIPELINE);

	private static final Method IRIS_SHADERS_IN_USE = findIris();
	private static boolean irisActive;
	private static long irisCheckedAt; // starts at 0: from Long.MIN_VALUE, now - irisCheckedAt overflows and the check never runs

	private SoftLayer() {}

	/** Class load registers the pipeline before shaders are compiled. */
	public static void init() {}

	public static SingleQuadParticle.Layer get() {
		return shaderPack() ? SingleQuadParticle.Layer.TRANSLUCENT : LAYER;
	}

	static boolean shaderPack() {
		if (IRIS_SHADERS_IN_USE == null) return false;
		long now = System.currentTimeMillis();
		if (now - irisCheckedAt > 1000) {
			irisCheckedAt = now;
			try {
				Object api = IRIS_SHADERS_IN_USE.getDeclaringClass().getMethod("getInstance").invoke(null);
				irisActive = (boolean) IRIS_SHADERS_IN_USE.invoke(api);
			} catch (ReflectiveOperationException | RuntimeException e) {
				irisActive = false;
			}
		}
		return irisActive;
	}

	private static Method findIris() {
		if (!FabricLoader.getInstance().isModLoaded("iris")) return null;
		try {
			return Class.forName("net.irisshaders.iris.api.v0.IrisApi").getMethod("isShaderPackInUse");
		} catch (ReflectiveOperationException e) {
			return null;
		}
	}
}
