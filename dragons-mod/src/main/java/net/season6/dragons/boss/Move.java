package net.season6.dragons.boss;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/**
 * One attack. Runs for {@link #length} ticks; {@link #tick} gets the tick number, so wind-ups, hits and recovery
 * line up with the client animation {@link #action} (same timings in the animation JSON). Moves keep per-use state
 * (aim, positions), so each boss has its own instances.
 */
public abstract class Move {
	public final String name;
	/** Client animation id ({@link DragonBoss#ACTION}). */
	public final int action;
	public final int length;
	/** Ticks into its animation the move starts (a move can play the later part of another's animation). */
	public int animOffset() {
		return 0;
	}

	/** Ticks before this move may be picked again. */
	public final int cooldown;
	int readyAt;

	protected Move(String name, int action, int length, int cooldown) {
		this.name = name;
		this.action = action;
		this.length = length;
		this.cooldown = cooldown;
	}

	/** Weight for the random pick (0 = not usable now). */
	public abstract int weight(DragonBoss boss, LivingEntity target, double dist);

	public void start(DragonBoss boss, ServerLevel level, LivingEntity target) {}

	public abstract void tick(DragonBoss boss, ServerLevel level, LivingEntity target, int t);

	public void end(DragonBoss boss, ServerLevel level) {}

	/** The dragon takes no damage during this move (phase changes). */
	public boolean invulnerable() {
		return false;
	}

	/** The dragon may turn toward its target while this move runs, at most this many degrees a tick. */
	public float turnRate(int t) {
		return 0.0F;
	}
}
