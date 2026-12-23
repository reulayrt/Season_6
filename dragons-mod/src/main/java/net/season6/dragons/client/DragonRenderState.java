package net.season6.dragons.client;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

public class DragonRenderState extends LivingEntityRenderState {
	/** Keyframe animation of the current move (null = none) and how far into it (ms). */
	public String action;
	public long actionMs;
	public boolean sleeping;
	public boolean flying;
	public boolean dying;
	public int phase;
	/** Whole-body pitch, nose down (clinging to a wall), and roll into turns while flying (degrees). */
	public float pitch, bank;
	/** Breath jet (fire dragons): mouth relative to the dragon, unit direction, drawn length (0 = none). */
	public float jetX, jetY, jetZ, jetDx, jetDy, jetDz, jetLen;
	/** Orb of fire gathered at the chest (Vorgrath's phase change): position relative to the dragon, radius (0 = none), white heat 0 - 1. */
	public float orbX, orbY, orbZ, orb, orbHot;
	/** How far the phase-2 glow has come on while still in phase 1 (the phase change's build-up), 0 - 1. */
	public float glowFade;
	/** Phase-change tendrils: sources relative to the dragon (xyz each), how many, the action tick. */
	public float[] streams = new float[0];
	public int streamCount;
	public float streamT;
	/** The burst: progress 0 - 1 of the nova of fire at the orb (-1 = none), and where. */
	public float nova = -1.0F, novaX, novaY, novaZ;
	/** Glacius' long winter: how far the ice cocoon has grown (0 = none, 1 = sealed), its shards flying (-1 = whole, 0 - 1), the action tick. */
	public float cocoon, shatter = -1.0F, winterT;
	/** The aurora over her arena from phase 2 on: strength 0 - 1 (0 = none) and the arena floor centre relative to the dragon. */
	public float aurora, skyX, skyY, skyZ;
	/** Mythrax's spokes: the first spoke's angle (radians) and the action tick (-1 = none). */
	public float spokeA0, spokeT = -1.0F;
	/** Bolts to draw (only on the Mythrax that draws them all), and the balls of lightning (x, y, z each). */
	public java.util.List<Bolts.Line> bolts;
	public float[][] orbs = { new float[0] };
	public int orbCount;
	/** The Ascendant: the void effects it draws (only the one that draws them all), and how much of its size is left while it dies. */
	public VoidRender.Frame voidFrame;
	public float voidScale = 1.0F;
}
