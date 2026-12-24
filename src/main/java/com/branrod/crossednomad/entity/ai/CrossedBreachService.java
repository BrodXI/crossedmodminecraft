package com.branrod.crossednomad.entity.ai;

import java.util.function.BooleanSupplier;
import java.util.Set;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;

/** Exact obstruction executor reusing proven break, recovery, claim and gravity behavior. */
final class CrossedBreachService implements CrossedExactTerrainService {
	private final CrossedTerrainActionExecutor executor;

	CrossedBreachService(Crossed mob) {
		this.executor = CrossedTerrainActionExecutor.breach(mob);
	}

	public boolean start(TraversalObjective objective, TerrainAction action, BooleanSupplier permit) {
		return this.executor.beginTask(objective, action, permit);
	}

	/** Whether this member decides to dig now; asked before anything is claimed or begun. */
	boolean decidesToBreak(TraversalObjective objective, boolean waiting) {
		return this.executor.decidesToBreak(objective, waiting);
	}

	boolean startDecided(TraversalObjective objective, TerrainAction action, BooleanSupplier permit) {
		return this.executor.beginDecidedBreak(objective, action, permit);
	}

	public boolean atSource(TerrainAction action) { return this.executor.atSource(action); }
	public boolean isActive() { return this.executor.isActive(); }
	public boolean completedExactly() { return this.executor.completedExactly(); }
	public boolean isValid(long now) { return this.executor.isValid(now); }
	boolean isSettling() { return this.executor.isBreachSettling(); }
	int activeBreakWindupTicks() { return this.executor.activeBreakWindupTicks(); }
	public void tick() { this.executor.tick(); }
	public void cancel() { this.executor.cancel(); }
	public long nextAttemptAt() { return this.executor.nextAttemptAt(); }
	public Set<TerrainActionKey> failedActions(long now) { return this.executor.failedActions(now); }
	public void resetFailures() { this.executor.resetFailures(); }
	public String debug() { return this.executor.debug(); }
}
