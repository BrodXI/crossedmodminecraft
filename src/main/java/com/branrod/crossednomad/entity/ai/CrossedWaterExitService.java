package com.branrod.crossednomad.entity.ai;

import java.util.Set;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;

/**
 * Unregistered reversible WATER_EXIT executor. Traversal remains the sole scheduled
 * MOVE owner while this wrapper reuses the legacy multi-waypoint water executor.
 */
final class CrossedWaterExitService {
	private final CrossedTerrainActionExecutor executor;

	CrossedWaterExitService(AbstractCrossedEntity mob) {
		this.executor = CrossedTerrainActionExecutor.waterExit(mob);
	}

	boolean isAtWaterSource() { return this.executor.isAtWaterSource(); }
	boolean start(TraversalObjective objective, TerrainPlan route) {
		return this.executor.beginWaterExitRoute(objective, route);
	}
	boolean isActive() { return this.executor.isActive(); }
	boolean isValid(long now) { return this.executor.isValid(now); }
	void tick() { this.executor.tick(); }
	void cancel() { this.executor.cancel(); }
	long nextAttemptAt() { return this.executor.nextAttemptAt(); }
	Set<TerrainActionKey> failedActions(long now) { return this.executor.failedActions(now); }
	void resetFailures() { this.executor.resetFailures(); }
	String debug() { return this.executor.debug(); }
}
