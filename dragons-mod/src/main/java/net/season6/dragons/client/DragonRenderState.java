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
	/** Breath jet (fire dragons): mouth relative to the dragon, unit direction, drawn length (0 = none). */
	public float jetX, jetY, jetZ, jetDx, jetDy, jetDz, jetLen;
}
