package net.season6.explosives.client;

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
import net.season6.explosives.Explosives;

/**
 * Render layers for explosion particles. Vanilla particles fade into fog at the render distance,
 * which would hide a 512-block mushroom cloud for anyone below ~32 chunks. These pipelines use
 * shaders/core/far_particle.fsh (fog as if 4x closer) and don't write depth, so soft puffs blend.
 * With an Iris shader pack active they fall back to vanilla layers (Iris replaces vanilla shaders).
 */
public final class FxLayers {
	private static final DepthStencilState TEST_NO_WRITE = new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false);

	public static final RenderPipeline SMOKE_PIPELINE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
			.withLocation(Explosives.id("pipeline/far_smoke"))
			.withFragmentShader(Explosives.id("core/far_particle"))
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withDepthStencilState(TEST_NO_WRITE)
			.build());
	public static final RenderPipeline GLOW_PIPELINE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
			.withLocation(Explosives.id("pipeline/far_glow"))
			.withFragmentShader(Explosives.id("core/far_particle"))
			.withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
			.withDepthStencilState(TEST_NO_WRITE)
			.build());

	private static final SingleQuadParticle.Layer SMOKE = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, SMOKE_PIPELINE);
	private static final SingleQuadParticle.Layer GLOW = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, GLOW_PIPELINE);

	private static final Method IRIS_SHADERS_IN_USE = findIris();
	private static boolean irisActive;
	// 0, not Long.MIN_VALUE: now - MIN_VALUE overflows negative and the shader-pack check never runs.
	private static long irisCheckedAt;

	/** Translucent smoke that stays visible far away. */
	public static SingleQuadParticle.Layer smoke() {
		return useVanilla() ? SingleQuadParticle.Layer.TRANSLUCENT : SMOKE;
	}

	/** Additive glow (fireballs, flashes). */
	public static SingleQuadParticle.Layer glow() {
		return useVanilla() ? SingleQuadParticle.Layer.TRANSLUCENT : GLOW;
	}

	public static void init() {
		// Class load registers the pipelines before shaders are compiled.
	}

	private static boolean useVanilla() {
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

	private FxLayers() {}
}
