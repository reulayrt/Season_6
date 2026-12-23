package net.season6.dragons.client;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.season6.dragons.pet.PetKind;

public class PetRenderState extends LivingEntityRenderState {
	public PetKind kind = PetKind.DRAKE;
	/** Keyframe animation of the current move (null = none) and how far into it (ms, already sped up to the pet's move). */
	public String action;
	public long actionMs;
	public boolean sitting;
	public boolean flying;
	/** Flight: body pitch (+ nose down) and bank (degrees), how much it flaps (0 glide .. 1 beating), the wing-beat clock (beats). */
	public float bodyPitch, bank, flap, beat;
	/** Genes (drakes): body, markings, horn and eye colours, the look bits (pattern, horns, spines, tail, ember). */
	public int primary, secondary, horn, eyes, look;
	/** Bolts to draw (only on the young Mythrax that draws them when no boss is near). */
	public java.util.List<Bolts.Line> bolts;
	/** The void effects (a young Ender Dragon drawing them with no Ascendant near). */
	public VoidRender.Frame voidFrame;

	public int pattern() {
		return look & 0xF;
	}

	public int horns() {
		return look >> 4 & 0xF;
	}

	public int spines() {
		return look >> 8 & 0xF;
	}

	public int tail() {
		return look >> 12 & 0xF;
	}

	public boolean ember() {
		return (look >> 16 & 1) != 0;
	}
}
