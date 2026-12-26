package com.branrod.crossednomad.entity.ai;

import net.minecraft.util.math.BlockPos;

/**
 * This actor's own, recently placed ascent supports for one pursuit objective.
 * It is pure bookkeeping: it never authorizes construction or movement. It only
 * lets {@link CrossedTraversalGoal} recognise that standing on such a support is
 * already-paid height, so a lower partial path is not mistaken for progress.
 */
final class CrossedPaidAscent {
	/** Without a new support, the hold expires and ordinary pursuit resumes. */
	static final long HOLD_TICKS = 100L;
	static final int MAX_SUPPORTS = 16;

	private final long[] supports = new long[MAX_SUPPORTS];
	private int count;
	private int cursor;
	private TraversalObjective objective;
	private long lastSupportAt = Long.MIN_VALUE;

	void recordSupport(BlockPos support, TraversalObjective objective, long now) {
		if (support == null || objective == null) {
			return;
		}
		if (this.objective == null || !CrossedTraversalGoal.sameRetainedPillarObjective(this.objective, objective)) {
			clear();
		}
		this.objective = objective;
		this.supports[this.cursor] = support.asLong();
		this.cursor = (this.cursor + 1) % MAX_SUPPORTS;
		this.count = Math.min(MAX_SUPPORTS, this.count + 1);
		this.lastSupportAt = now;
	}

	boolean holds(BlockPos support, TraversalObjective objective, long now) {
		if (this.count == 0 || support == null || objective == null || this.objective == null
				|| now < this.lastSupportAt || now - this.lastSupportAt > HOLD_TICKS
				|| !CrossedTraversalGoal.sameRetainedPillarObjective(this.objective, objective)) {
			return false;
		}
		long key = support.asLong();
		for (int i = 0; i < this.count; i++) {
			if (this.supports[i] == key) {
				return true;
			}
		}
		return false;
	}

	void clear() {
		this.count = 0;
		this.cursor = 0;
		this.objective = null;
		this.lastSupportAt = Long.MIN_VALUE;
	}
}
