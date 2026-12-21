package net.season6.dragons.client;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;

/**
 * A hatchling: the dragon skeleton the bosses share (the drake's own model, or a legendary's boss model) with baby
 * proportions (a big head on a short neck, small wings, a shorter tail), the boss keyframe moves sped up to the pet's
 * moves, a looping flight, the rest pose while sitting, a quick scampering walk, and the drake's horn, back and tail
 * shapes picked by its genes.
 */
public class PetModel extends EntityModel<PetRenderState> {
	private static final String[] BONES = { "base", "body", "chest", "neck1", "neck2", "head", "jaw", "tail1", "tail2", "tail3", "tail4", "tail5",
			"tail6", "wing_l", "wing_r", "hand_l", "hand_r", "arm_l", "arm_r", "forearm_l", "forearm_r", "thigh_l", "thigh_r", "shin_l", "shin_r" };
	private static final String[] SPINE_AT = { "neck1", "neck2", "chest", "body", "tail1", "tail2", "tail3", "tail4" };

	private final Map<String, KeyframeAnimation> anims = new HashMap<>();
	private final Map<String, ModelPart> parts = new HashMap<>();
	/** Drake shapes: horns [style][parts], spines [style][parts], tail tips [style]; empty for legendaries. */
	private final ModelPart[][] horns = new ModelPart[4][], spines = new ModelPart[3][];
	private final ModelPart[] tips = new ModelPart[3];
	/** Length of the fly loop (ms): one wing beat. */
	private final long flyMs;

	public PetModel(ModelPart root, Map<String, AnimationDefinition> defs) {
		super(root, RenderTypes::entityCutout);
		var lookup = root.createPartLookup();
		for (String name : BONES) {
			ModelPart p = lookup.apply(name);
			if (p != null) parts.put(name, p);
		}
		horns[0] = find(lookup, "h0_l", "h0_r");
		horns[1] = find(lookup, "h1_l", "h1_r");
		horns[2] = find(lookup, "h2");
		horns[3] = find(lookup, "h3", "h3_l", "h3_r");
		for (int k = 0; k < 3; k++) {
			String[] names = new String[SPINE_AT.length];
			for (int i = 0; i < names.length; i++) names[i] = "s" + k + "_" + SPINE_AT[i];
			spines[k] = find(lookup, names);
			tips[k] = lookup.apply("t" + k);
		}
		defs.forEach((name, def) -> anims.put(name, def.bake(root)));
		AnimationDefinition fly = defs.get("fly");
		flyMs = fly == null ? 1000L : Math.max(1L, (long) (fly.lengthInSeconds() * 1000.0F));
	}

	private static ModelPart[] find(java.util.function.Function<String, ModelPart> lookup, String... names) {
		return java.util.Arrays.stream(names).map(lookup).filter(java.util.Objects::nonNull).toArray(ModelPart[]::new);
	}

	@Override
	public void setupAnim(PetRenderState s) {
		super.setupAnim(s);
		float age = s.ageInTicks;
		boolean acting = false;
		if (s.action != null && s.actionMs >= 0) {
			KeyframeAnimation a = anims.get(s.action);
			if (a != null) {
				a.apply(s.actionMs, 1.0F);
				acting = true;
			}
		}
		if (!acting) {
			if (s.sitting) play("sleep", (long) (age * 50.0F));
			else if (s.flying) fly(s);
			else walk(s);
		}
		if (!s.sitting && (!acting || s.flying)) look(s);
		breathe(age, s.sitting ? 0.6F : 1.0F);
		baby();
		shapes(s);
	}

	private void play(String name, long ms) {
		KeyframeAnimation a = anims.get(name);
		if (a != null) a.apply(ms, 1.0F);
	}

	/**
	 * Flight: beating wings blended with a glide on spread wings by how much it flaps. The glide is the fly loop held
	 * halfway between its up- and downstroke (wings spread with a slight lift); while it glides a slow ripple runs
	 * through the wings and tips. The beat clock comes from the dragon, so a burst of flaps starts and settles smoothly.
	 */
	private void fly(PetRenderState s) {
		KeyframeAnimation a = anims.get("fly");
		if (a == null) return;
		float f = Mth.clamp(s.flap, 0.0F, 1.0F), g = 1.0F - f, age = s.ageInTicks;
		float phase = s.beat - Mth.floor(s.beat);
		if (f > 0.001F) a.apply((long) (phase * flyMs), f);
		if (g > 0.001F) a.apply(flyMs / 4L, g);
		float w = Mth.sin(age * 0.19F) * 0.035F * g, tip = Mth.sin(age * 0.19F - 0.9F) * 0.06F * g;
		add("wing_l", p -> p.zRot += w);
		add("wing_r", p -> p.zRot -= w);
		add("hand_l", p -> p.zRot += tip);
		add("hand_r", p -> p.zRot -= tip);
	}

	/** A hatchling's proportions: a big head on a short neck, small wings, a shorter tail. */
	private void baby() {
		scale("neck1", 0.85F);
		scale("head", 1.75F);
		scale("wing_l", 0.78F);
		scale("wing_r", 0.78F);
		scale("tail1", 0.85F);
	}

	private void scale(String name, float k) {
		add(name, p -> {
			p.xScale *= k;
			p.yScale *= k;
			p.zScale *= k;
		});
	}

	/** The drake's horns, back and tail tip from its genes (legendaries have none of these parts). */
	private void shapes(PetRenderState s) {
		for (int k = 0; k < horns.length; k++) for (ModelPart p : horns[k]) p.visible = k == s.horns();
		for (int k = 0; k < spines.length; k++) for (ModelPart p : spines[k]) p.visible = k == s.spines();
		for (int k = 0; k < tips.length; k++) if (tips[k] != null) tips[k].visible = k == s.tail();
	}

	/** Slow breathing, a swaying tail, small neck and wing movements; quicker than the big dragons'. */
	private void breathe(float age, float amount) {
		float b = Mth.sin(age * 0.14F);
		add("body", p -> p.y += b * 0.35F * amount);
		add("neck1", p -> p.xRot += b * 0.03F * amount);
		add("head", p -> p.xRot -= b * 0.025F * amount);
		add("jaw", p -> p.xRot += Math.max(0.0F, b) * 0.03F * amount);
		for (int i = 1; i <= 6; i++) {
			float k = i;
			add("tail" + i, p -> p.yRot += Mth.sin(age * 0.1F - k * 0.55F) * (0.03F + 0.014F * k) * amount);
		}
		add("wing_l", p -> p.zRot += b * 0.03F * amount);
		add("wing_r", p -> p.zRot -= b * 0.03F * amount);
	}

	/** A quick, bouncy quadruped gait (diagonal legs together), shorter strides than the bosses'. */
	private void walk(PetRenderState s) {
		float speed = Math.min(1.0F, s.walkAnimationSpeed * 1.4F);
		if (speed < 0.01F) return;
		float t = s.walkAnimationPos * 1.3F;
		float amp = 0.7F * speed;
		float a = Mth.cos(t), b = Mth.cos(t + Mth.PI);
		add("arm_l", p -> p.xRot += a * amp);
		add("arm_r", p -> p.xRot += b * amp);
		add("forearm_l", p -> p.xRot += Math.max(0.0F, Mth.sin(t)) * amp * 0.9F);
		add("forearm_r", p -> p.xRot += Math.max(0.0F, Mth.sin(t + Mth.PI)) * amp * 0.9F);
		add("thigh_l", p -> p.xRot += b * amp * 0.8F);
		add("thigh_r", p -> p.xRot += a * amp * 0.8F);
		add("shin_l", p -> p.xRot += Math.max(0.0F, Mth.sin(t + Mth.PI)) * amp * 0.6F);
		add("shin_r", p -> p.xRot += Math.max(0.0F, Mth.sin(t)) * amp * 0.6F);
		add("body", p -> {
			p.zRot += Mth.sin(t) * 0.05F * speed;
			p.y += Math.abs(Mth.sin(t)) * 1.4F * speed;
		});
		add("neck1", p -> p.yRot += Mth.sin(t) * 0.06F * speed);
		add("wing_l", p -> p.zRot += Mth.sin(t * 2.0F) * 0.05F * speed);
		add("wing_r", p -> p.zRot -= Mth.sin(t * 2.0F) * 0.05F * speed);
		for (int i = 1; i <= 6; i++) {
			float k = i;
			add("tail" + i, p -> p.yRot += Mth.sin(t - k * 0.5F) * 0.07F * speed);
		}
	}

	/** Turns the neck and head toward where it looks. */
	private void look(PetRenderState s) {
		float yaw = Mth.clamp(s.yRot, -60.0F, 60.0F) * Mth.DEG_TO_RAD, pitch = Mth.clamp(s.xRot, -40.0F, 40.0F) * Mth.DEG_TO_RAD;
		add("neck1", p -> p.yRot += yaw * 0.3F);
		add("neck2", p -> {
			p.yRot += yaw * 0.3F;
			p.xRot += pitch * 0.3F;
		});
		add("head", p -> {
			p.yRot += yaw * 0.4F;
			p.xRot += pitch * 0.5F;
		});
	}

	private void add(String name, Consumer<ModelPart> f) {
		ModelPart p = parts.get(name);
		if (p != null) f.accept(p);
	}
}
