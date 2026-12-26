package com.branrod.crossednomad.population;

import java.util.UUID;

import net.minecraft.nbt.NbtCompound;

/**
 * A leader has decided to attack a base, and lets the survivor know first. The group camps out of sight, sends a few of
 * its own to mark the base on each of the next nights, and attacks on the night after the last visit.
 */
public final class PopulationWarning {
	private static final long NEVER = Long.MIN_VALUE;

	private final PopulationMemory target;
	private final int nights;
	private final long startedAt;
	int visits;
	/** The night something was last done, so that it happens once a night. */
	long lastNight = NEVER;
	long lastActAt;
	/** Those out marking right now, or on their way back. */
	UUID detail;

	PopulationWarning(PopulationMemory target, int nights, long startedAt) {
		this.target = target;
		this.nights = nights;
		this.startedAt = startedAt;
		this.lastActAt = startedAt;
	}

	public PopulationMemory target() { return this.target; }
	public int nights() { return this.nights; }
	public int visits() { return this.visits; }
	public long startedAt() { return this.startedAt; }

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.put("Target", this.target.writeNbt());
		nbt.putInt("Nights", this.nights);
		nbt.putLong("Started", this.startedAt);
		nbt.putInt("Visits", this.visits);
		nbt.putLong("LastNight", this.lastNight);
		nbt.putLong("LastAct", this.lastActAt);
		PopulationGroup.putUuid(nbt, "Detail", this.detail);
		return nbt;
	}

	static PopulationWarning fromNbt(NbtCompound nbt) {
		PopulationMemory target = PopulationMemory.fromNbt(nbt.getCompound("Target"));
		if (target == null) { return null; }
		PopulationWarning warning = new PopulationWarning(target, nbt.getInt("Nights"), nbt.getLong("Started"));
		warning.visits = nbt.getInt("Visits");
		warning.lastNight = nbt.getLong("LastNight");
		warning.lastActAt = nbt.getLong("LastAct");
		warning.detail = PopulationGroup.getUuid(nbt, "Detail");
		return warning;
	}
}
