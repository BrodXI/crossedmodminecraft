package com.branrod.crossednomad.entity.ai;

import java.util.function.BooleanSupplier;
import java.util.Set;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;

/**
 * Bounded, single-action placement service. Never registered as a goal and never selects
 * destinations, plans routes, or approaches work. The executor preserves the proven
 * placement/pillar timing, centering, claims, budget and policy implementation.
 */
final class CrossedConstructionService implements CrossedExactTerrainService {
	private final CrossedTerrainActionExecutor executor;

	CrossedConstructionService(Crossed mob) {
		this.executor = CrossedTerrainActionExecutor.construction(mob);
	}

	static boolean isConstruction(ActionType type) {
		return type == ActionType.PLACE_BRIDGE || type == ActionType.PLACE_STEP || type == ActionType.PILLAR_UP;
	}

	public boolean start(TraversalObjective objective, TerrainAction action, BooleanSupplier permit) {
		return this.executor.beginTask(objective, action, permit);
	}

	public boolean atSource(TerrainAction action) { return this.executor.atSource(action); }
	public boolean isActive() { return this.executor.isActive(); }
	public boolean completedExactly() { return this.executor.completedExactly(); }
	public boolean isValid(long now) { return this.executor.isValid(now); }
	boolean isCommittedJumping() { return this.executor.isConstructionCommittedJumping(); }
	boolean isActiveExactPillar() { return this.executor.isActiveExactPillar(); }
	boolean isActiveExactStep() { return this.executor.isActiveExactStep(); }
	boolean isLanding() { return this.executor.isConstructionLanding(); }
	void refreshPillarObstructionWait(long now, long waitTicks) {
		this.executor.refreshPillarObstructionWait(now, waitTicks);
	}
	public void tick() { this.executor.tick(); }
	public void cancel() { this.executor.cancel(); }
	public long nextAttemptAt() { return this.executor.nextAttemptAt(); }
	public Set<TerrainActionKey> failedActions(long now) { return this.executor.failedActions(now); }
	public void resetFailures() { this.executor.resetFailures(); }
	public String debug() { return this.executor.debug(); }
}
