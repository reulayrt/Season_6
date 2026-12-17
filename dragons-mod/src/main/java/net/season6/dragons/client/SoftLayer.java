package net.season6.dragons.client;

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
import net.season6.dragons.Dragons;

/**
 * Render layer for the dragons' fire and frost particles: vanilla's translucent particle pipeline, but without
 * writing depth. Vanilla's writes depth for every pixel at least 10% opaque, so a big, nearly faded puff passing the
 * camera hid everything drawn after it behind it (the rest of a breath stream vanished when you stood beside it).
 * With an Iris shader pack on it falls back to vanilla's layer (Iris replaces vanilla's pipelines), like the
 * explosives mod's {@code FxLayers}.
 */
public final class SoftLayer {
	private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
			.withLocation(Dragons.id("pipeline/soft_particle"))
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
			.build());
	private static final SingleQuadParticle.Layer LAYER = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, PIPELINE);

	private static final Method IRIS_SHADERS_IN_USE = findIris();
	private static boolean irisActive;
	private static long irisCheckedAt; // not Long.MIN_VALUE: now - MIN_VALUE overflowed, so up to 1.6.0 shader packs never got vanilla's layer

	private SoftLayer() {}

	/** Class load registers the pipeline before shaders are compiled. */
	public static void init() {}

	public static SingleQuadParticle.Layer get() {
		return shaderPack() ? SingleQuadParticle.Layer.TRANSLUCENT : LAYER;
	}

	private static boolean shaderPack() {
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
