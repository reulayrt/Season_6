package net.season6.dragons.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;

/**
 * A dragon box model with keyframe moves (from the boss's synced action), a looping sleep / flight, a procedural
 * walk and idle motion on top. Bone names are shared by all dragons: base, body, chest, neck1, neck2, head, jaw,
 * tail1-6, wing_l/r, hand_l/r, arm_l/r, forearm_l/r, thigh_l/r, shin_l/r. Missing bones are skipped.
 */
public class DragonModel extends EntityModel<DragonRenderState> {
	private final Map<String, KeyframeAnimation> anims = new HashMap<>();
	private final Map<String, ModelPart> parts = new HashMap<>();

	public DragonModel(ModelPart root, Map<String, AnimationDefinition> defs) {
		super(root, RenderTypes::entityCutout);
		var lookup = root.createPartLookup();
		for (String name : new String[] { "base", "body", "chest", "neck1", "neck2", "head", "jaw", "tail1", "tail2", "tail3", "tail4", "tail5", "tail6",
				"wing_l", "wing_r", "hand_l", "hand_r", "arm_l", "arm_r", "forearm_l", "forearm_r", "thigh_l", "thigh_r", "shin_l", "shin_r" }) {
			ModelPart p = lookup.apply(name);
			if (p != null) parts.put(name, p);
		}
		defs.forEach((name, def) -> anims.put(name, def.bake(root)));
	}

	@Override
	public void setupAnim(DragonRenderState s) {
		super.setupAnim(s);
		float age = s.ageInTicks;
		if (s.sleeping) {
			play("sleep", (long) (age * 50.0F));
			breathe(age, 0.6F);
			return;
		}
		boolean acting = false;
		if (s.action != null && s.actionMs >= 0) {
			KeyframeAnimation a = anims.get(s.action);
			if (a != null) {
				a.apply(s.actionMs, 1.0F);
				acting = true;
			}
		}
		if (s.dying) return;
		if (!acting) {
			if (s.flying) play("fly", (long) (age * 50.0F));
			else walk(s);
		}
		// flying, the head can turn away from the flight path (spitting at someone below while circling)
		if (!acting || s.flying) look(s);
		breathe(age, 1.0F);
	}

	private void play(String name, long ms) {
		KeyframeAnimation a = anims.get(name);
		if (a != null) a.apply(ms, 1.0F);
	}

	/** Slow breathing, a swaying tail, small neck and wing movements. */
	private void breathe(float age, float amount) {
		float b = Mth.sin(age * 0.09F);
		add("body", p -> p.y += b * 0.35F * amount);
		add("neck1", p -> p.xRot += b * 0.025F * amount);
		add("head", p -> p.xRot -= b * 0.02F * amount);
		add("jaw", p -> p.xRot += Math.max(0.0F, b) * 0.03F * amount);
		for (int i = 1; i <= 6; i++) {
			float k = i;
			add("tail" + i, p -> p.yRot += Mth.sin(age * 0.06F - k * 0.55F) * (0.025F + 0.012F * k) * amount);
		}
		add("wing_l", p -> p.zRot += b * 0.02F * amount);
		add("wing_r", p -> p.zRot -= b * 0.02F * amount);
	}

	/** Quadruped gait: diagonal legs together, the front legs lift their forearms, the body rolls a little. */
	private void walk(DragonRenderState s) {
		float speed = Math.min(1.0F, s.walkAnimationSpeed * 1.6F);
		if (speed < 0.01F) return;
		float t = s.walkAnimationPos * 0.42F;
		float amp = 0.55F * speed;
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
			p.zRot += Mth.sin(t) * 0.035F * speed;
			p.y += Math.abs(Mth.sin(t)) * 0.8F * speed;
		});
		add("neck1", p -> p.yRot += Mth.sin(t) * 0.05F * speed);
		for (int i = 1; i <= 6; i++) {
			float k = i;
			add("tail" + i, p -> p.yRot += Mth.sin(t - k * 0.5F) * 0.05F * speed);
		}
	}

	/** Turns the neck and head toward where the dragon looks (sideways only: its pitch tilts the whole body). */
	private void look(DragonRenderState s) {
		float yaw = Mth.clamp(s.yRot, -50.0F, 50.0F) * Mth.DEG_TO_RAD;
		add("neck1", p -> p.yRot += yaw * 0.35F);
		add("neck2", p -> p.yRot += yaw * 0.3F);
		add("head", p -> p.yRot += yaw * 0.35F);
	}

	private void add(String name, java.util.function.Consumer<ModelPart> f) {
		ModelPart p = parts.get(name);
		if (p != null) f.accept(p);
	}
}
