package net.season6.dragons.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;
import net.season6.dragons.pet.DragonPet;
import net.season6.dragons.pet.PetKind;

/**
 * Draws a hatchling. A fire drake is the drake model ({@code geo/fire_drake.json}, moving with Vorgrath's
 * animations) in layers coloured by its genes: the grey body tinted with its body colour, its markings with the marking
 * colour, horns and claws with the horn colour, teeth / mouth / eye sockets as they are, eyes glowing in their colour
 * and, for the ember look, glowing cracks in the marking colour. A young legendary is its boss's model and textures.
 * Both at {@link #SCALE} with baby proportions ({@link PetModel}); the SCALE attribute (it grows with level) on top.
 */
public class PetRenderer extends MobRenderer<DragonPet, PetRenderState, PetModel> {
	/** Model units are 1/16 block; the boss skeleton drawn at this scale is ~1.3 blocks to the head. */
	public static final float SCALE = 0.4F;
	/** How long each pet move lasts (seconds): the boss animation is sped up to fit. */
	private static final float[] MOVE_SECONDS = { 0, 0.8F, 1.7F, 0.8F, 0.9F, 1.6F, 0.7F, 2.0F, 1.9F, 1.7F, 2.2F, 1.8F };

	private final PetKind kind;
	private final Map<String, Float> lengths = new HashMap<>();
	private final String[] animFor;
	private final Identifier texture, glow, detail, hornTex, eyes, ember;
	private final Identifier[] marks;

	public PetRenderer(EntityRendererProvider.Context ctx, PetKind kind) {
		this(ctx, kind, Geo.animations(ctx.getResourceManager(), Dragons.id("anim/" + (kind.legendary() ? kind.boss.id : "vorgrath") + ".json")));
	}

	private PetRenderer(EntityRendererProvider.Context ctx, PetKind kind, Map<String, AnimationDefinition> defs) {
		super(ctx, new PetModel(Geo.model(ctx.getResourceManager(), Dragons.id("geo/" + (kind.legendary() ? kind.boss.id : "fire_drake") + ".json")), defs), 0.7F);
		this.kind = kind;
		defs.forEach((name, def) -> lengths.put(name, def.lengthInSeconds()));
		// ACT_*: none, bite, breath, spit, sweep, roar, dash, hatch, nova, dive, slam, soar (breathing down in flight: strafing runs, breath from the air)
		animFor = switch (kind) {
			case GLACIUS -> new String[] { null, "bite", "breath", "bite", "tail", "roar", "leap", "wake", "nova", "dive", "stomp", "soar" };
			case MYTHRAX -> new String[] { null, "bite", "breath", "bite", "tail", "call", "dash", "wake", "discharge", "dive", "claw", "soar" };
			case ENDER -> new String[] { null, "bite", "breath", "comets", "tail", "call", "rift", "wake", "call", "dive", "stomp", "soar" };
			default -> new String[] { null, "bite", "breath", "bombs", "tail", "roar", "charge", "wake", "roar", "meteor", "eruption", "soar" };
		};
		if (kind.legendary()) {
			String base = "textures/entity/" + kind.boss.id + "/" + kind.boss.id;
			texture = Dragons.id(base + ".png");
			glow = Dragons.id(base + "_glow.png");
			detail = hornTex = eyes = ember = null;
			marks = null;
		} else {
			String base = "textures/entity/fire_drake/";
			texture = Dragons.id(base + "body.png");
			glow = null;
			detail = Dragons.id(base + "detail.png");
			hornTex = Dragons.id(base + "horn.png");
			eyes = Dragons.id(base + "eyes.png");
			ember = Dragons.id(base + "ember.png");
			String[] patterns = { "none", "stripes", "spots", "saddle", "belly", "tipped" };
			marks = new Identifier[patterns.length];
			for (int i = 0; i < patterns.length; i++) marks[i] = Dragons.id(base + "mark_" + patterns[i] + ".png");
		}
		addLayer(new Layers(this));
	}

	@Override
	public PetRenderState createRenderState() {
		return new PetRenderState();
	}

	@Override
	public void extractRenderState(DragonPet e, PetRenderState s, float partial) {
		super.extractRenderState(e, s, partial);
		s.kind = kind;
		s.sitting = e.isInSittingPose();
		s.flying = e.isFlying();
		s.bodyPitch = net.minecraft.util.Mth.lerp(partial, e.bodyPitchO, e.bodyPitch);
		s.bank = net.minecraft.util.Mth.lerp(partial, e.bankO, e.bank);
		s.flap = net.minecraft.util.Mth.lerp(partial, e.flapO, e.flap);
		s.beat = net.minecraft.util.Mth.lerp(partial, e.beatO, e.beat);
		s.action = null;
		int act = e.clientAction;
		if (act > 0 && act < animFor.length && e.actionAnim.isStarted()) {
			String anim = animFor[act];
			float len = lengths.getOrDefault(anim, 0.0F), want = MOVE_SECONDS[act];
			float speed = len > want ? len / want : 1.0F;
			long ms = (long) (e.actionAnim.getTimeInMillis(s.ageInTicks) * speed);
			if (len > 0.0F && ms <= (long) (len * 1000.0F)) {
				s.action = anim;
				s.actionMs = ms;
			}
		}
		s.primary = e.primaryColor();
		s.secondary = e.secondaryColor();
		s.horn = e.hornColor();
		s.eyes = e.eyeColor();
		s.look = e.look();
		s.bolts = kind == PetKind.MYTHRAX && StormFx.petOwner(e) ? Bolts.lines() : null;
		s.voidFrame = kind == PetKind.ENDER && VoidFx.petOwner(e) ? VoidRender.frame(partial) : null;
	}

	@Override
	public void submit(PetRenderState s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(s, pose, collector, camera);
		if (s.bolts != null && !s.bolts.isEmpty()) DragonRenderer.submitBolts(s.bolts, new Vec3(s.x, s.y, s.z), pose, collector, camera);
		if (s.voidFrame != null) VoidRender.submit(s.voidFrame, new Vec3(s.x, s.y, s.z), pose, collector, camera);
	}

	@Override
	public Identifier getTextureLocation(PetRenderState s) {
		return texture;
	}

	@Override
	protected int getModelTint(PetRenderState s) {
		return kind.legendary() ? -1 : 0xFF000000 | s.primary;
	}

	/** Height (blocks, before the model scale) its body pitches and banks round in flight: about the middle of its body. */
	private static final float PIVOT = 0.6F;

	@Override
	protected void setupRotations(PetRenderState s, PoseStack pose, float bodyRot, float scale) {
		super.setupRotations(s, pose, bodyRot, scale);
		if (s.bodyPitch != 0.0F || s.bank != 0.0F) {
			// as the bosses: the model faces -z here, nose down is a negative turn about x, a right bank a negative turn about z
			pose.translate(0.0F, PIVOT, 0.0F);
			pose.mulPose(Axis.XP.rotationDegrees(-s.bodyPitch));
			pose.mulPose(Axis.ZP.rotationDegrees(-s.bank));
			pose.translate(0.0F, -PIVOT, 0.0F);
		}
	}

	@Override
	protected void scale(PetRenderState s, PoseStack pose) {
		pose.scale(SCALE, SCALE, SCALE);
	}

	@Override
	protected AABB getBoundingBoxForCulling(DragonPet e) {
		// the young Mythrax that draws the bolts: they can be well away from it
		if (kind == PetKind.MYTHRAX && StormFx.petOwner(e)) return e.getBoundingBox().inflate(48.0);
		if (kind == PetKind.ENDER && VoidFx.petOwner(e)) return e.getBoundingBox().inflate(48.0);
		return e.getBoundingBox().inflate(1.5, 1.0, 1.5);
	}

	/** The gene-coloured layers of a drake, or a legendary's glow. */
	private class Layers extends RenderLayer<PetRenderState, PetModel> {
		Layers(RenderLayerParent<PetRenderState, PetModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack pose, SubmitNodeCollector collector, int light, PetRenderState s, float yRot, float xRot) {
			if (s.isInvisible) return;
			PetModel model = getParentModel();
			if (glow != null) {
				collector.order(1).submitModel(model, s, pose, RenderTypes.eyes(glow), light, OverlayTexture.NO_OVERLAY, s.outlineColor, null);
				return;
			}
			int overlay = LivingEntityRenderer.getOverlayCoords(s, 0.0F);
			Identifier mark = marks[Math.min(marks.length - 1, s.pattern())];
			collector.order(1).submitModel(model, s, pose, RenderTypes.entityCutout(mark), light, overlay, 0xFF000000 | s.secondary, null, s.outlineColor, null);
			collector.order(2).submitModel(model, s, pose, RenderTypes.entityCutout(hornTex), light, overlay, 0xFF000000 | s.horn, null, s.outlineColor, null);
			collector.order(3).submitModel(model, s, pose, RenderTypes.entityCutout(detail), light, overlay, -1, null, s.outlineColor, null);
			collector.order(4).submitModel(model, s, pose, RenderTypes.eyes(eyes), light, OverlayTexture.NO_OVERLAY, 0xFF000000 | s.eyes, null, s.outlineColor, null);
			if (s.ember()) {
				// ember cracks glow in the marking colour, pulsing slowly
				float pulse = 0.75F + 0.25F * net.minecraft.util.Mth.sin(s.ageInTicks * 0.12F);
				int c = net.minecraft.util.ARGB.scaleRGB(0xFF000000 | s.secondary, pulse);
				collector.order(5).submitModel(model, s, pose, RenderTypes.eyes(ember), light, OverlayTexture.NO_OVERLAY, c, null, s.outlineColor, null);
			}
		}
	}
}
