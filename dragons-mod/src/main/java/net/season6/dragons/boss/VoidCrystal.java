package net.season6.dragons.boss;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.season6.dragons.arena.Trial;

/**
 * An end crystal on one of the Ascendant arena's pillars (1.19.0), drawn like the vanilla one (its model, its healing
 * beam) tinted in its trial's colour, with the trial's name over it. While it stands it heals the dragon
 * ({@link EnderTrials}); hitting it (up close: arrows and other shots glance off) starts its trial. It belongs to the
 * dragon that spawned it and goes when that dragon goes (fights aren't saved).
 * <p>
 * Vanilla's {@code EndCrystal.hurtServer} is final (and explodes), so this is its own entity.
 */
public class VoidCrystal extends Entity {
	public static final EntityDataAccessor<Integer> TRIAL = SynchedEntityData.defineId(VoidCrystal.class, EntityDataSerializers.INT);
	/** {@link #HEALS} (beam to the dragon), {@link #CRACKED} (its trial runs away from the fight), {@link #SHATTERING}. */
	public static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(VoidCrystal.class, EntityDataSerializers.INT);
	/** Entity id of the dragon its beam feeds, -1 none. */
	public static final EntityDataAccessor<Integer> DRAGON = SynchedEntityData.defineId(VoidCrystal.class, EntityDataSerializers.INT);
	public static final int HEALS = 0, CRACKED = 1, SHATTERING = 2;
	/** Ticks from the start of its shattering to the burst. */
	public static final int SHATTER_TICKS = 20;

	/** Spin and bob (both sides), and the tick its state last changed (client). */
	public int time;
	public int stateAt;
	/** Server: the dragon it belongs to. */
	Ender owner;
	private int orphan;

	public VoidCrystal(EntityType<? extends VoidCrystal> type, Level level) {
		super(type, level);
		this.blocksBuilding = true;
		this.time = random.nextInt(100000);
		setNoGravity(true);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(TRIAL, 0);
		b.define(STATE, HEALS);
		b.define(DRAGON, -1);
	}

	public Trial trial() {
		Trial[] all = Trial.values();
		int i = entityData.get(TRIAL);
		return all[Math.floorMod(i, all.length)];
	}

	void setTrial(Trial t) {
		entityData.set(TRIAL, t.ordinal());
		setCustomName(t.title());
		setCustomNameVisible(true);
	}

	public int state() {
		return entityData.get(STATE);
	}

	void setState(int s) {
		entityData.set(STATE, s);
		stateAt = time;
	}

	public int dragonId() {
		return entityData.get(DRAGON);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (key == STATE) stateAt = time;
	}

	@Override
	public void tick() {
		time++;
		super.tick();
		if (!(level() instanceof ServerLevel)) return;
		if (owner == null || owner.isRemoved()) {
			if (++orphan > 40) discard(); // left over from a fight that is gone (or from before a restart)
			return;
		}
		orphan = 0;
		int want = state() == HEALS && owner.isAlive() ? owner.getId() : -1;
		if (want != dragonId()) entityData.set(DRAGON, want);
	}

	@Override
	public boolean isPickable() {
		return true;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource src, float amount) {
		if (owner == null || isRemoved() || owner.isRemoved()) return false;
		return owner.trials.hit(level, this, src);
	}

	/**
	 * A player's melee strike, whatever it would deal: vanilla skips a hit worth nothing (a bare hand under Weakness, the
	 * Archer's failure debuff) before it reaches {@link #hurtServer}, so the strike is taken here instead.
	 */
	@Override
	public boolean skipAttackInteraction(Entity attacker) {
		if (attacker instanceof net.minecraft.server.level.ServerPlayer p && level() instanceof ServerLevel level && owner != null && !isRemoved() && !owner.isRemoved())
			owner.trials.hit(level, this, level.damageSources().playerAttack(p));
		return true;
	}

	@Override
	public ItemStack getPickResult() {
		return null;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double d) {
		return d < 256.0 * 256.0;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.putInt("trial", entityData.get(TRIAL));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		entityData.set(TRIAL, in.getIntOr("trial", 0));
	}
}
