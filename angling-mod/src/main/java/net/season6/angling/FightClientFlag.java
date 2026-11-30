package net.season6.angling;

/** Set by the client when the server says a reel fight is running (common class so AnglingRodItem can read it). */
public final class FightClientFlag {
	public static volatile boolean active;

	private FightClientFlag() {}
}
