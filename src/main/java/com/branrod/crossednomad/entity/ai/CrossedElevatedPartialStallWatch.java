package com.branrod.crossednomad.entity.ai;

import java.util.UUID;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * A moving canopy player can keep yielding new vanilla partial paths below the same
 * foliage. Horizontal travel alone then makes the fresh path look useful forever,
 * even though the pursuer never gains the elevation needed to reach the player.
 *
 * This watch can retire that *partial-path preference* after a long, measured
 * vertical plateau. It cannot authorize a terrain edit, jump, or climb: those
 * still require the independent live FAILED-probe/escalation and physical safety
 * checks owned by {@link CrossedTraversalGoal}.
 */
final class CrossedElevatedPartialStallWatch {
	private static final long STAGNATION_TICKS = 80L;
	private static final long MAX_OBSERVATION_GAP_TICKS = 24L;
	private static final int MIN_FRESH_PARTIAL_PROBES = 4;
	static final int MAX_NEAR_PARTIAL_NODES = 12;
	private static final double MIN_TARGET_ABOVE = 4.0D;
	private static final double MIN_TERMINAL_BELOW_TARGET = 3.0D;
	// A seven-high moving target can stay 9-17 horizontal blocks away across
	// the entire plateau even while every fresh safe partial remains below it.
	// Distance is ONLY a gate to observe repeated 80-tick vertical stagnation:
	// independent fresh failures, planner admission, and live physics still
	// separately gate every terrain mutation.
	private static final double MAX_HORIZONTAL_DISTANCE_SQUARED = 18.0D * 18.0D;
	private static final double MAX_TARGET_STEP_SQUARED = 7.0D * 7.0D;
	private static final double MAX_TARGET_STEP_Y = 2.5D;
	private static final double GENUINE_ASCENT = 0.9D;
	private static final int RECENT_TERMINAL_SLOTS = 16;
	private static final int MIN_REPEATED_TERMINALS = 2;

	private UUID targetId;
	private double bestY;
	private long plateauSince;
	private long lastObservedAt;
	private int observedFreshPartials;
	private Vec3d previousTargetPos;
	private final BlockPos[] priorTerminals = new BlockPos[RECENT_TERMINAL_SLOTS];
	private final long[] priorTerminalTicks = new long[RECENT_TERMINAL_SLOTS];
	private int terminalCursor;
	private boolean stalled;
	/** The first veto must retire older obstruction evidence before any terrain authorization. */
	private boolean newlyStalled;

	boolean rejectLowerPartial(UUID liveTarget, Vec3d actor, Vec3d player,
			BlockPos partialTerminal, int remainingPathNodes, int maximumPathNodeY, long now) {
		this.newlyStalled = false;
		if (liveTarget == null || actor == null || player == null || partialTerminal == null
				|| player.y - actor.y < MIN_TARGET_ABOVE
				|| player.y - partialTerminal.getY() < MIN_TERMINAL_BELOW_TARGET
				|| player.y - maximumPathNodeY < MIN_TERMINAL_BELOW_TARGET
				// A high node many waypoints ahead is a *hypothetical* route, not
				// observed ascent. Keep the 80-tick, 4-fresh-probe, repeated
				// terminal and live-player safeguards; only actual actor Y gain
				// (below) resets the plateau. No terrain action is authorized here.
				|| remainingPathNodes > MAX_NEAR_PARTIAL_NODES || remainingPathNodes <= 0
				|| horizontalSeparationSquared(actor, player) > MAX_HORIZONTAL_DISTANCE_SQUARED) {
			clear();
			return false;
		}
		if (!liveTarget.equals(this.targetId) || now < this.plateauSince
				|| now - this.lastObservedAt > MAX_OBSERVATION_GAP_TICKS
				|| this.previousTargetPos == null
				|| Math.abs(player.y - this.previousTargetPos.y) > MAX_TARGET_STEP_Y
				|| horizontalSeparationSquared(player, this.previousTargetPos) > MAX_TARGET_STEP_SQUARED) {
			this.targetId = liveTarget;
			this.bestY = actor.y;
			this.plateauSince = now;
			this.lastObservedAt = now;
			this.observedFreshPartials = 1;
			this.previousTargetPos = player;
			resetTerminals();
			recordTerminal(partialTerminal, now);
			this.stalled = false;
			return false;
		}
		if (actor.y >= this.bestY + GENUINE_ASCENT) {
			this.bestY = actor.y;
			this.plateauSince = now;
			this.observedFreshPartials = 0;
			resetTerminals();
			this.stalled = false;
		}
		if (now > this.lastObservedAt) {
			this.observedFreshPartials++;
		}
		this.lastObservedAt = now;
		this.previousTargetPos = player;
		recordTerminal(partialTerminal, now);
		boolean priorStalled = this.stalled;
		this.stalled = this.observedFreshPartials >= MIN_FRESH_PARTIAL_PROBES
				&& recentRepeatedTerminals(now) >= MIN_REPEATED_TERMINALS
				&& now - this.plateauSince >= STAGNATION_TICKS;
		this.newlyStalled = this.stalled && !priorStalled;
		return this.stalled;
	}

	/** Called only after an admitted fresh, qualified incomplete probe was first vetoed. */
	boolean consumeNewStall() {
		boolean first = this.newlyStalled;
		this.newlyStalled = false;
		return first;
	}

	boolean isTracking() {
		return this.targetId != null;
	}

	/** Only overrides *horizontal* progress while the same elevated chase is stalled. */
	boolean suppressesHorizontalProgress(UUID liveTarget, Vec3d actor, Vec3d player,
			boolean onGround, long now) {
		if (!this.stalled || liveTarget == null || actor == null || player == null
				|| !liveTarget.equals(this.targetId)) {
			return false;
		}
		if (onGround && actor.y >= this.bestY + GENUINE_ASCENT
				|| now < this.lastObservedAt || now - this.lastObservedAt > MAX_OBSERVATION_GAP_TICKS
				// A midair jump apex is not a settled ascent; compare against the
				// last genuinely grounded height to detect a player descending.
				|| player.y - this.bestY < MIN_TARGET_ABOVE
				|| this.previousTargetPos == null
				|| Math.abs(player.y - this.previousTargetPos.y) > MAX_TARGET_STEP_Y
					|| horizontalSeparationSquared(player, this.previousTargetPos) > MAX_TARGET_STEP_SQUARED
				|| horizontalSeparationSquared(actor, player) > MAX_HORIZONTAL_DISTANCE_SQUARED) {
			clear();
			return false;
		}
		return true;
	}

	/**
	 * A certified exact task is not another partial-path observation. Preserve
	 * the prior witness through short same-target PLACE_STEP attempts that may
	 * be canceled by player drift, without running its clock during the task
	 * or granting terrain authority while that task owns movement.
	 */
	void pauseForExactTask(long now) {
		if (this.targetId == null || now < this.lastObservedAt) {
			clear();
			return;
		}
		this.plateauSince += now - this.lastObservedAt;
		this.lastObservedAt = now;
		// An exact task interrupts the physical partial-route sequence. Keep the
		// pre-task height history but require NEW post-task repeated lower paths
		// before ever downgrading another safe vanilla partial to FAILED.
		this.observedFreshPartials = 0;
		resetTerminals();
		this.stalled = false;
		this.newlyStalled = false;
	}

	private static double horizontalSeparationSquared(Vec3d actor, Vec3d player) {
		double dx = actor.x - player.x;
		double dz = actor.z - player.z;
		return dx * dx + dz * dz;
	}

	private void recordTerminal(BlockPos terminal, long now) {
		this.priorTerminals[this.terminalCursor] = terminal.toImmutable();
		this.priorTerminalTicks[this.terminalCursor] = now;
		this.terminalCursor = (this.terminalCursor + 1) % RECENT_TERMINAL_SLOTS;
	}

	/** Derive repeats from the current bounded, unexpired evidence, never a historical counter. */
	private int recentRepeatedTerminals(long now) {
		int repeated = 0;
		for (int i = 0; i < RECENT_TERMINAL_SLOTS; i++) {
			if (!recentTerminal(i, now)) { continue; }
			for (int j = 0; j < i; j++) {
				if (recentTerminal(j, now) && sameShortLowerFrontier(
						this.priorTerminals[i], this.priorTerminals[j])) {
					repeated++;
					break;
				}
			}
		}
		return repeated;
	}

	/** A moving player can shift the *same* obstructed lower frontier by one
	 * horizontal cell between genuine admitted probes. Keep the comparison
	 * conservative: same Y and at most one cardinal cell; unrelated turns,
	 * vertical progress and longer safe detours never count as repetitions. */
	static boolean sameShortLowerFrontier(BlockPos left, BlockPos right) {
		if (left == null || right == null || left.getY() != right.getY()) { return false; }
		return Math.abs((long) left.getX() - right.getX())
				+ Math.abs((long) left.getZ() - right.getZ()) <= 1L;
	}

	private boolean recentTerminal(int index, long now) {
		return this.priorTerminals[index] != null
				&& now >= this.priorTerminalTicks[index]
				&& now - this.priorTerminalTicks[index] <= STAGNATION_TICKS;
	}

	private void resetTerminals() {
		java.util.Arrays.fill(this.priorTerminals, null);
		this.terminalCursor = 0;
	}

	void clear() {
		this.targetId = null;
		this.bestY = 0.0D;
		this.plateauSince = 0L;
		this.lastObservedAt = 0L;
		this.observedFreshPartials = 0;
		this.previousTargetPos = null;
		resetTerminals();
		this.stalled = false;
		this.newlyStalled = false;
	}
}
